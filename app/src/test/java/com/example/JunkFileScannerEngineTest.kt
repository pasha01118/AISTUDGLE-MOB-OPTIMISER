package com.example

import com.example.scanner.JunkAgeFilter
import com.example.scanner.JunkCategory
import com.example.scanner.JunkFileItem
import com.example.scanner.JunkFileScannerEngine
import com.example.scanner.JunkScanScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JunkFileScannerEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun scanDirectories_classifiesAllCategoriesAndProtectsCriticalFiles() {
        val cacheRoot = tempFolder.newFolder("cache")
        val filesRoot = tempFolder.newFolder("files")

        // App Cache inside cacheRoot
        val httpCacheDir = File(cacheRoot, "http_cache").apply { mkdirs() }
        File(httpCacheDir, "entry_01.bin").writeBytes(ByteArray(1200) { 1 })

        // Thumbnails inside cacheRoot/thumbnails
        val thumbDir = File(cacheRoot, "thumbnails").apply { mkdirs() }
        File(thumbDir, "thumb_99.jpg").writeBytes(ByteArray(800) { 2 })

        // Temp file & log file inside filesRoot
        File(filesRoot, "download_unfinished.part").writeBytes(ByteArray(2048) { 3 })
        File(filesRoot, "session_error.log").writeBytes(ByteArray(512) { 4 })

        // Normal user file in filesRoot (should NOT be flagged)
        File(filesRoot, "user_document.txt").writeText("important user note")

        // Protected directories & extensions (must NEVER be flagged)
        val dbDir = File(filesRoot, "databases").apply { mkdirs() }
        File(dbDir, "app.db").writeBytes(ByteArray(4096) { 5 })
        val modelsDir = File(filesRoot, "models").apply { mkdirs() }
        File(modelsDir, "qwen3.litertlm").writeBytes(ByteArray(4096) { 6 })
        File(cacheRoot, "protected.db").writeBytes(ByteArray(1024) { 7 })

        val report = JunkFileScannerEngine.scanDirectories(
            roots = listOf(cacheRoot to true, filesRoot to false)
        )

        assertEquals(4, report.items.size)
        val byCat = report.items.groupBy { it.category }
        assertEquals(1, byCat[JunkCategory.APP_CACHE]?.size)
        assertEquals(1, byCat[JunkCategory.THUMBNAIL_CACHE]?.size)
        assertEquals(1, byCat[JunkCategory.TEMP_FILES]?.size)
        assertEquals(1, byCat[JunkCategory.STALE_LOGS]?.size)
        assertEquals(1200L + 800L + 2048L + 512L, report.totalJunkBytes)

        val names = report.items.map { it.name }.toSet()
        assertFalse(names.contains("user_document.txt"))
        assertFalse(names.contains("app.db"))
        assertFalse(names.contains("qwen3.litertlm"))
        assertFalse(names.contains("protected.db"))
    }

    @Test
    fun scanDirectories_respectsAgeFilterThresholds() {
        val cacheRoot = tempFolder.newFolder("age_cache")
        val nowMs = 1_750_000_000_000L

        val recentFile = File(cacheRoot, "fresh.tmp").apply {
            writeBytes(ByteArray(300))
            setLastModified(nowMs - 2L * 60L * 60L * 1000L) // 2h ago
        }
        val twoDaysOld = File(cacheRoot, "two_days.tmp").apply {
            writeBytes(ByteArray(400))
            setLastModified(nowMs - 2L * 24L * 60L * 60L * 1000L) // 2d ago
        }
        val tenDaysOld = File(cacheRoot, "ten_days.tmp").apply {
            writeBytes(ByteArray(500))
            setLastModified(nowMs - 10L * 24L * 60L * 60L * 1000L) // 10d ago
        }

        val allReport = JunkFileScannerEngine.scanDirectories(
            roots = listOf(cacheRoot to true),
            ageFilter = JunkAgeFilter.ALL,
            nowMs = nowMs
        )
        assertEquals(3, allReport.items.size)

        val older24hReport = JunkFileScannerEngine.scanDirectories(
            roots = listOf(cacheRoot to true),
            ageFilter = JunkAgeFilter.OLDER_THAN_24H,
            nowMs = nowMs
        )
        assertEquals(setOf(twoDaysOld.name, tenDaysOld.name), older24hReport.items.map { it.name }.toSet())

        val older7dReport = JunkFileScannerEngine.scanDirectories(
            roots = listOf(cacheRoot to true),
            ageFilter = JunkAgeFilter.OLDER_THAN_7D,
            nowMs = nowMs
        )
        assertEquals(setOf(tenDaysOld.name), older7dReport.items.map { it.name }.toSet())
        assertTrue(recentFile.exists())
    }

    @Test
    fun cleanSelectedFiles_deletesOnlySelectedMeasuresBytesAndPrunesEmptySubdirs() {
        val cacheRoot = tempFolder.newFolder("clean_cache")
        val nestedDir = File(cacheRoot, "webview/sub").apply { mkdirs() }
        val fileToDelete = File(nestedDir, "cached_page.cache").apply { writeBytes(ByteArray(1500) { 9 }) }
        val fileToKeep = File(cacheRoot, "keep_me.tmp").apply { writeBytes(ByteArray(900) { 8 }) }

        val report = JunkFileScannerEngine.scanDirectories(roots = listOf(cacheRoot to true))
        assertEquals(2, report.items.size)

        val selection = report.items.map { item ->
            item.copy(isSelected = item.name == fileToDelete.name)
        }

        val result = JunkFileScannerEngine.cleanSelectedFiles(
            selectedItems = selection,
            allowedRoots = listOf(cacheRoot)
        )

        assertEquals(1, result.deletedFilesCount)
        assertEquals(1500L, result.reclaimedBytes)
        assertEquals(2, result.prunedEmptyDirsCount) // sub and webview pruned
        assertEquals(0, result.skippedCount)
        assertFalse(fileToDelete.exists())
        assertFalse(nestedDir.exists())
        assertTrue(fileToKeep.exists())
        assertTrue(cacheRoot.exists())
    }

    @Test
    fun cleanSelectedFiles_rejectsFilesOutsideAllowedRoots() {
        val allowedRoot = tempFolder.newFolder("allowed_root")
        val outsideRoot = tempFolder.newFolder("outside_root")
        val outsideFile = File(outsideRoot, "escape.tmp").apply { writeBytes(ByteArray(600)) }

        val maliciousItem = JunkFileItem(
            id = "outside",
            name = outsideFile.name,
            displayPath = "outside/escape.tmp",
            sizeBytes = 600L,
            lastModifiedMs = outsideFile.lastModified(),
            category = JunkCategory.TEMP_FILES,
            scope = JunkScanScope.APP_STORAGE,
            filePath = outsideFile.canonicalPath,
            isSelected = true
        )

        val result = JunkFileScannerEngine.cleanSelectedFiles(
            selectedItems = listOf(maliciousItem),
            allowedRoots = listOf(allowedRoot)
        )

        assertEquals(0, result.deletedFilesCount)
        assertEquals(0L, result.reclaimedBytes)
        assertEquals(1, result.skippedCount)
        assertTrue(outsideFile.exists())
    }

    @Test
    fun formatHelpers_returnHumanReadableBytesAndAges() {
        assertEquals("512 B", JunkFileScannerEngine.formatBytesReadable(512L))
        assertEquals("2.0 KB", JunkFileScannerEngine.formatBytesReadable(2048L))
        assertEquals("1.50 MB", JunkFileScannerEngine.formatBytesReadable(1536L * 1024L))

        val now = 2_000_000_000_000L
        assertEquals("Just now", JunkFileScannerEngine.formatFileAgeLabel(now - 10_000L, now))
        assertEquals("15m ago", JunkFileScannerEngine.formatFileAgeLabel(now - 15L * 60_000L, now))
        assertEquals("3h ago", JunkFileScannerEngine.formatFileAgeLabel(now - 3L * 3_600_000L, now))
        assertEquals("5d ago", JunkFileScannerEngine.formatFileAgeLabel(now - 5L * 86_400_000L, now))
    }
}
