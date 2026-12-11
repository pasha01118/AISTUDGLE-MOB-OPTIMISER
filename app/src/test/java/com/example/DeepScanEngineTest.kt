package com.example

import com.example.scanner.DeepScanEngine
import com.example.scanner.DeepScanItem
import com.example.scanner.DeepScanItemType
import com.example.scanner.DeepScanScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Pure JVM unit tests for [DeepScanEngine] verifying residual cache detection,
 * nested empty-folder traversal, protected directory/model safeguards, and verified deletion.
 */
class DeepScanEngineTest {

    @Test
    fun `deep scan detects residual cache files and nested empty folders while protecting databases and models`() {
        val sandbox = Files.createTempDirectory("deep_scan_test_").toFile()
        try {
            val cacheRoot = File(sandbox, "cache").apply { mkdirs() }
            val filesRoot = File(sandbox, "files").apply { mkdirs() }

            // Residual cache inside cache root
            val cachedBlob = File(cacheRoot, "image_thumb_01.bin").apply { writeBytes(ByteArray(2048)) }
            val cacheSubEmpty = File(cacheRoot, "empty_cache_sub").apply { mkdirs() }

            // Residual temp/log files inside files root + legitimate user file
            val tempFile = File(filesRoot, "download_chunk.tmp").apply { writeBytes(ByteArray(512)) }
            val userDoc = File(filesRoot, "important_notes.txt").apply { writeText("keep me") }

            // Nested empty folder chain
            val emptyParent = File(filesRoot, "orphaned_dir").apply { mkdirs() }
            val emptyChild = File(emptyParent, "nested_empty").apply { mkdirs() }

            // Protected directories & extensions that must NEVER be flagged
            val dbDir = File(filesRoot, "databases").apply { mkdirs() }
            val dbFile = File(dbDir, "mobile_optimiser.db").apply { writeBytes(ByteArray(1024)) }
            val modelsDir = File(filesRoot, "models").apply { mkdirs() }
            val mlModel = File(modelsDir, "qwen3.litertlm").apply { writeBytes(ByteArray(4096)) }

            val report = DeepScanEngine.scanDirectories(
                roots = listOf(cacheRoot to true, filesRoot to false),
                scopeLabel = "Test Sandbox"
            )

            assertEquals(2, report.residualCacheCount)
            assertEquals(2048L + 512L, report.residualCacheBytes)
            assertEquals(3, report.emptyFolderCount) // empty_cache_sub, orphaned_dir, nested_empty

            val flaggedPaths = report.items.mapNotNull { it.filePath }.toSet()
            assertTrue(flaggedPaths.contains(cachedBlob.canonicalPath))
            assertTrue(flaggedPaths.contains(tempFile.canonicalPath))
            assertTrue(flaggedPaths.contains(cacheSubEmpty.canonicalPath))
            assertTrue(flaggedPaths.contains(emptyChild.canonicalPath))
            assertTrue(flaggedPaths.contains(emptyParent.canonicalPath))

            // Protected & normal files must never appear
            assertFalse(flaggedPaths.contains(userDoc.canonicalPath))
            assertFalse(flaggedPaths.contains(dbFile.canonicalPath))
            assertFalse(flaggedPaths.contains(mlModel.canonicalPath))
            assertFalse(flaggedPaths.contains(cacheRoot.canonicalPath))
            assertFalse(flaggedPaths.contains(filesRoot.canonicalPath))
        } finally {
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `cleanSelectedFiles deletes checked residual files and nested empty folders leaf-first and blocks outside paths`() {
        val sandbox = Files.createTempDirectory("deep_clean_test_").toFile()
        val outsideDir = Files.createTempDirectory("deep_clean_outside_").toFile()
        try {
            val cacheRoot = File(sandbox, "cache").apply { mkdirs() }
            val filesRoot = File(sandbox, "files").apply { mkdirs() }

            val residual1 = File(cacheRoot, "stale.cache").apply { writeBytes(ByteArray(1500)) }
            val residualUnselected = File(cacheRoot, "keep_unchecked.tmp").apply { writeBytes(ByteArray(300)) }
            val emptyParent = File(filesRoot, "empty_a").apply { mkdirs() }
            val emptyChild = File(emptyParent, "empty_b").apply { mkdirs() }
            val outsideSecret = File(outsideDir, "outside.tmp").apply { writeBytes(ByteArray(999)) }

            val report = DeepScanEngine.scanDirectories(
                roots = listOf(cacheRoot to true, filesRoot to false)
            )

            // Deselect one residual file and inject a forged outside-root item
            val modifiedItems = report.items.map { item ->
                if (item.filePath == residualUnselected.canonicalPath) item.copy(isSelected = false) else item
            } + DeepScanItem(
                id = "forged",
                name = "outside.tmp",
                displayPath = "../outside.tmp",
                sizeBytes = 999L,
                lastModifiedMs = 0L,
                type = DeepScanItemType.RESIDUAL_CACHE,
                scope = DeepScanScope.APP_STORAGE,
                filePath = outsideSecret.canonicalPath,
                depth = 1,
                isSelected = true
            )

            val result = DeepScanEngine.cleanSelectedFiles(
                selectedItems = modifiedItems,
                allowedRoots = listOf(cacheRoot, filesRoot)
            )

            assertEquals(1, result.deletedFilesCount)
            assertEquals(2, result.deletedFoldersCount)
            assertEquals(1500L, result.reclaimedBytes)
            assertEquals(1, result.skippedCount) // forged outside path must be skipped

            assertFalse(residual1.exists())
            assertTrue("Unselected item must remain intact", residualUnselected.exists())
            assertFalse(emptyChild.exists())
            assertFalse(emptyParent.exists())
            assertTrue("Outside-root file must never be deleted", outsideSecret.exists())
        } finally {
            sandbox.deleteRecursively()
            outsideDir.deleteRecursively()
        }
    }

    @Test
    fun `formatBytesReadable formats byte, kilobyte, megabyte, and gigabyte values`() {
        assertEquals("512 B", DeepScanEngine.formatBytesReadable(512L))
        assertEquals("2.0 KB", DeepScanEngine.formatBytesReadable(2048L))
        assertEquals("1.50 MB", DeepScanEngine.formatBytesReadable(1536L * 1024L))
        assertEquals("1.00 GB", DeepScanEngine.formatBytesReadable(1024L * 1024L * 1024L))
    }
}
