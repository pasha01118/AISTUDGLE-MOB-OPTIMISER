package com.example.scanner

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.Settings
import java.io.File
import java.util.Locale

enum class JunkCategory(
    val displayTitle: String,
    val shortLabel: String,
    val description: String
) {
    APP_CACHE(
        displayTitle = "Application Cache",
        shortLabel = "App Cache",
        description = "WebView, HTTP, image, and compiled code cache files safe to regenerate."
    ),
    TEMP_FILES(
        displayTitle = "Temporary & Partial Files",
        shortLabel = "Temp Files",
        description = "Leftover .tmp, .temp, .bak, .part, and interrupted download fragments."
    ),
    STALE_LOGS(
        displayTitle = "Logs & Crash Dumps",
        shortLabel = "Logs",
        description = "Residual diagnostic .log, .dmp, .trace, and crash dump artifacts."
    ),
    THUMBNAIL_CACHE(
        displayTitle = "Thumbnails & Previews",
        shortLabel = "Thumbnails",
        description = "Cached media thumbnails and preview index files."
    )
}

enum class JunkScanScope {
    APP_STORAGE,
    USER_SELECTED_FOLDER
}

enum class JunkAgeFilter(val label: String, val minAgeMs: Long) {
    ALL("All Ages", 0L),
    OLDER_THAN_24H("> 24h", 24L * 60L * 60L * 1000L),
    OLDER_THAN_7D("> 7 days", 7L * 24L * 60L * 60L * 1000L)
}

data class JunkFileItem(
    val id: String,
    val name: String,
    val displayPath: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val category: JunkCategory,
    val scope: JunkScanScope,
    val filePath: String? = null,
    val documentUri: String? = null,
    val isSelected: Boolean = true
)

data class JunkCategorySummary(
    val category: JunkCategory,
    val fileCount: Int,
    val totalBytes: Long,
    val selectedCount: Int,
    val selectedBytes: Long
)

data class JunkScanProgress(
    val isScanning: Boolean = false,
    val scannedDirectories: Int = 0,
    val scannedFiles: Int = 0,
    val detectedJunkFiles: Int = 0,
    val detectedJunkBytes: Long = 0L,
    val currentPathLabel: String = "",
    val progressFraction: Float = 0f
)

data class StorageSpaceSnapshot(
    val totalBytes: Long = 0L,
    val availableBytes: Long = 0L
) {
    val usedBytes: Long get() = (totalBytes - availableBytes).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class JunkScanReport(
    val items: List<JunkFileItem> = emptyList(),
    val scannedDirectories: Int = 0,
    val scannedFiles: Int = 0,
    val scannedScopeLabel: String = "App Cache & Temp Sandbox",
    val ageFilter: JunkAgeFilter = JunkAgeFilter.ALL,
    val storageSnapshot: StorageSpaceSnapshot = StorageSpaceSnapshot(),
    val completedAtMs: Long = 0L,
    val durationMs: Long = 0L
) {
    val totalJunkBytes: Long get() = items.sumOf { it.sizeBytes }
    val selectedJunkBytes: Long get() = items.filter { it.isSelected }.sumOf { it.sizeBytes }
    val selectedCount: Int get() = items.count { it.isSelected }

    fun categorySummaries(): List<JunkCategorySummary> {
        return JunkCategory.entries.map { cat ->
            val catItems = items.filter { it.category == cat }
            val selectedItems = catItems.filter { it.isSelected }
            JunkCategorySummary(
                category = cat,
                fileCount = catItems.size,
                totalBytes = catItems.sumOf { it.sizeBytes },
                selectedCount = selectedItems.size,
                selectedBytes = selectedItems.sumOf { it.sizeBytes }
            )
        }
    }
}

data class JunkCleanupResult(
    val deletedFilesCount: Int,
    val prunedEmptyDirsCount: Int,
    val reclaimedBytes: Long,
    val skippedCount: Int,
    val reclaimedByCategory: Map<JunkCategory, Long> = emptyMap()
)

/**
 * Play-Policy-compliant Junk File Scanner Engine.
 *
 * Identifies and safely cleans residual application cache, temporary files, diagnostic logs,
 * and thumbnail caches inside:
 * 1. App-owned cache & sandbox directories (zero permissions required), and
 * 2. Optional user-selected external folders via Android's Storage Access Framework
 *    (`OpenDocumentTree`, zero broad storage permissions required).
 *
 * All deletion operations verify canonical containment inside allowed roots and protect
 * databases, preferences, exports, and on-device AI model files.
 */
object JunkFileScannerEngine {

    private val TEMP_EXTENSIONS = setOf(
        "tmp", "temp", "bak", "old", "part", "crdownload", "download", "swp", "chk", "partial"
    )

    private val LOG_EXTENSIONS = setOf(
        "log", "dmp", "tombstone", "trace", "hprof", "anr", "crash"
    )

    private val THUMBNAIL_EXTENSIONS = setOf(
        "thumb", "thumbs", "thm"
    )

    private val CACHE_DIRECTORY_NAMES = setOf(
        "cache", "caches", "code_cache", "image_cache", "http_cache", "webview",
        "okhttp", "coil_cache", "glide_cache", "exo_cache", "residual"
    )

    private val TEMP_DIRECTORY_NAMES = setOf(
        "temp", "tmp", "staging", "partials"
    )

    private val LOG_DIRECTORY_NAMES = setOf(
        "logs", "log", "crash_logs", "crashes", "diagnostics"
    )

    private val THUMBNAIL_DIRECTORY_NAMES = setOf(
        "thumbnails", ".thumbnails", "thumbs", "previews"
    )

    private val PROTECTED_DIRECTORY_NAMES = setOf(
        "databases", "shared_prefs", "no_backup", "models", "litertlm", "datastore", "exports"
    )

    private val PROTECTED_EXTENSIONS = setOf(
        "db", "db-wal", "db-shm", "db-journal", "litertlm", "tflite", "task", "keystore", "jks", "p12"
    )

    private const val MAX_SCAN_DEPTH = 12
    private const val MAX_VISITED_NODES = 15_000

    /**
     * App-owned scan roots paired with whether every non-protected file inside the root
     * qualifies as application cache.
     */
    fun getAppOwnedScanRoots(context: Context): List<Pair<File, Boolean>> {
        val candidates = mutableListOf<Pair<File, Boolean>>()
        context.cacheDir?.let { candidates.add(it to true) }
        context.externalCacheDir?.let { candidates.add(it to true) }
        context.codeCacheDir?.let { candidates.add(it to true) }
        context.filesDir?.let { candidates.add(it to false) }
        context.getExternalFilesDir(null)?.let { candidates.add(it to false) }

        val seenCanonical = mutableSetOf<String>()
        return candidates.filter { (dir, _) ->
            dir.exists() && dir.isDirectory && runCatching {
                seenCanonical.add(dir.canonicalPath)
            }.getOrDefault(false)
        }
    }

    /**
     * Reads authentic internal storage total/available bytes via [StatFs].
     */
    fun readStorageSpaceSnapshot(): StorageSpaceSnapshot {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            StorageSpaceSnapshot(
                totalBytes = stat.totalBytes.coerceAtLeast(0L),
                availableBytes = stat.availableBytes.coerceAtLeast(0L)
            )
        }.getOrDefault(StorageSpaceSnapshot())
    }

    /**
     * Creates a standard Android Settings intent so the user can inspect and clear
     * other apps' OS-sandboxed caches directly in Android System Storage Settings.
     */
    fun createSystemStorageSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            Intent(StorageManager.ACTION_MANAGE_STORAGE)
        } else {
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createFallbackStorageSettingsIntent(): Intent {
        return Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Scans local filesystem roots and classifies every detected junk file into a [JunkCategory].
     * Exposed directly for deterministic pure JVM unit testing with temporary folders.
     */
    fun scanDirectories(
        roots: List<Pair<File, Boolean>>,
        scopeLabel: String = "App Cache & Temp Sandbox",
        ageFilter: JunkAgeFilter = JunkAgeFilter.ALL,
        nowMs: Long = System.currentTimeMillis(),
        storageSnapshot: StorageSpaceSnapshot = StorageSpaceSnapshot(),
        onProgress: (JunkScanProgress) -> Unit = {}
    ): JunkScanReport {
        val startMs = System.currentTimeMillis()
        val foundItems = mutableListOf<JunkFileItem>()
        var scannedDirs = 0
        var scannedFiles = 0
        var visitedNodes = 0
        var detectedBytes = 0L

        val totalRoots = roots.size.coerceAtLeast(1)

        roots.forEachIndexed { rootIndex, (rootDir, isCacheRoot) ->
            if (!rootDir.exists() || !rootDir.isDirectory) return@forEachIndexed
            val rootCanonical = runCatching { rootDir.canonicalPath }.getOrNull() ?: return@forEachIndexed
            val rootLabel = rootDir.name.ifBlank { "storage" }

            fun traverse(dir: File, depth: Int, inheritedHint: JunkCategory?) {
                if (depth > MAX_SCAN_DEPTH || visitedNodes >= MAX_VISITED_NODES) return
                val dirCanonical = runCatching { dir.canonicalPath }.getOrNull() ?: return

                // Prevent symlink escapes outside root
                if (dirCanonical != rootCanonical && !dirCanonical.startsWith(rootCanonical + File.separator)) {
                    return
                }

                val dirLower = dir.name.lowercase(Locale.ROOT)
                if (depth > 0 && dirLower in PROTECTED_DIRECTORY_NAMES) {
                    return
                }

                visitedNodes++
                scannedDirs++

                val relPath = buildRelativeDisplayPath(rootLabel, rootCanonical, dirCanonical)
                if (scannedDirs % 5 == 0 || depth <= 1) {
                    val baseFrac = rootIndex.toFloat() / totalRoots.toFloat()
                    val subFrac = ((scannedDirs.coerceAtMost(200) / 200f) / totalRoots.toFloat()) * 0.9f
                    onProgress(
                        JunkScanProgress(
                            isScanning = true,
                            scannedDirectories = scannedDirs,
                            scannedFiles = scannedFiles,
                            detectedJunkFiles = foundItems.size,
                            detectedJunkBytes = detectedBytes,
                            currentPathLabel = relPath,
                            progressFraction = (baseFrac + subFrac).coerceIn(0.05f, 0.95f)
                        )
                    )
                }

                val currentDirHint = resolveDirectoryCategoryHint(dirLower, inheritedHint, depth > 0)
                val children = dir.listFiles() ?: return

                for (child in children) {
                    if (visitedNodes >= MAX_VISITED_NODES) break
                    val childCanonical = runCatching { child.canonicalPath }.getOrNull() ?: continue
                    if (!childCanonical.startsWith(rootCanonical + File.separator)) continue

                    if (child.isDirectory) {
                        traverse(child, depth + 1, currentDirHint)
                    } else if (child.isFile) {
                        visitedNodes++
                        scannedFiles++

                        val category = classifyFileName(child.name, currentDirHint) ?: continue
                        val modified = child.lastModified()
                        if (!matchesAgeFilter(modified, nowMs, ageFilter)) continue

                        val size = child.length().coerceAtLeast(0L)
                        detectedBytes += size
                        foundItems.add(
                            JunkFileItem(
                                id = "file:$childCanonical",
                                name = child.name,
                                displayPath = buildRelativeDisplayPath(rootLabel, rootCanonical, childCanonical),
                                sizeBytes = size,
                                lastModifiedMs = modified,
                                category = category,
                                scope = JunkScanScope.APP_STORAGE,
                                filePath = childCanonical,
                                isSelected = true
                            )
                        )
                    }
                }
            }

            val rootHint = if (isCacheRoot) JunkCategory.APP_CACHE else null
            traverse(rootDir, depth = 0, inheritedHint = rootHint)
        }

        val sortedItems = foundItems.sortedWith(
            compareBy<JunkFileItem> { it.category.ordinal }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.displayPath }
        )

        val endMs = System.currentTimeMillis()
        onProgress(
            JunkScanProgress(
                isScanning = false,
                scannedDirectories = scannedDirs,
                scannedFiles = scannedFiles,
                detectedJunkFiles = sortedItems.size,
                detectedJunkBytes = sortedItems.sumOf { it.sizeBytes },
                currentPathLabel = "Scan complete",
                progressFraction = 1f
            )
        )

        return JunkScanReport(
            items = sortedItems,
            scannedDirectories = scannedDirs,
            scannedFiles = scannedFiles,
            scannedScopeLabel = scopeLabel,
            ageFilter = ageFilter,
            storageSnapshot = storageSnapshot,
            completedAtMs = endMs,
            durationMs = (endMs - startMs).coerceAtLeast(1L)
        )
    }

    /**
     * Scans a user-picked folder via Android's zero-permission Storage Access Framework (SAF).
     */
    fun scanDocumentTree(
        context: Context,
        treeUri: Uri,
        ageFilter: JunkAgeFilter = JunkAgeFilter.ALL,
        onProgress: (JunkScanProgress) -> Unit = {}
    ): JunkScanReport {
        val startMs = System.currentTimeMillis()
        val nowMs = startMs
        val resolver = context.contentResolver
        val storageSnapshot = readStorageSpaceSnapshot()

        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return JunkScanReport(
                scannedScopeLabel = "Selected Folder (Unavailable)",
                ageFilter = ageFilter,
                storageSnapshot = storageSnapshot,
                completedAtMs = System.currentTimeMillis(),
                durationMs = 1L
            )

        val rootLabel = rootDocId.substringAfterLast(':').ifBlank { "Selected Folder" }
        val foundItems = mutableListOf<JunkFileItem>()
        var scannedDirs = 0
        var scannedFiles = 0
        var visitedNodes = 0
        var detectedBytes = 0L

        fun traverseDoc(docId: String, pathPrefix: String, depth: Int, inheritedHint: JunkCategory?) {
            if (depth > MAX_SCAN_DEPTH || visitedNodes >= MAX_VISITED_NODES) return
            visitedNodes++
            scannedDirs++

            if (scannedDirs % 5 == 0 || depth <= 1) {
                onProgress(
                    JunkScanProgress(
                        isScanning = true,
                        scannedDirectories = scannedDirs,
                        scannedFiles = scannedFiles,
                        detectedJunkFiles = foundItems.size,
                        detectedJunkBytes = detectedBytes,
                        currentPathLabel = pathPrefix,
                        progressFraction = ((scannedDirs.coerceAtMost(250) / 250f) * 0.9f).coerceIn(0.05f, 0.95f)
                    )
                )
            }

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )

            data class DocNode(
                val id: String,
                val name: String,
                val isDir: Boolean,
                val size: Long,
                val lastModified: Long
            )

            val children = mutableListOf<DocNode>()
            var cursor: Cursor? = null
            try {
                cursor = resolver.query(childrenUri, projection, null, null, null)
                if (cursor != null) {
                    val idxId = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val idxName = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val idxMime = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val idxSize = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val idxMod = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val cId = if (idxId >= 0) cursor.getString(idxId) else continue
                        val cName = if (idxName >= 0) cursor.getString(idxName) ?: "unnamed" else "unnamed"
                        val cMime = if (idxMime >= 0) cursor.getString(idxMime) ?: "" else ""
                        val cSize = if (idxSize >= 0 && !cursor.isNull(idxSize)) cursor.getLong(idxSize) else 0L
                        val cMod = if (idxMod >= 0 && !cursor.isNull(idxMod)) cursor.getLong(idxMod) else 0L
                        children.add(
                            DocNode(
                                id = cId,
                                name = cName,
                                isDir = cMime == DocumentsContract.Document.MIME_TYPE_DIR,
                                size = cSize.coerceAtLeast(0L),
                                lastModified = cMod
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                return
            } finally {
                cursor?.close()
            }

            for (child in children) {
                if (visitedNodes >= MAX_VISITED_NODES) break
                val childPath = "$pathPrefix/${child.name}"
                if (child.isDir) {
                    val lowerName = child.name.lowercase(Locale.ROOT)
                    if (lowerName in PROTECTED_DIRECTORY_NAMES) continue
                    val nextHint = resolveDirectoryCategoryHint(lowerName, inheritedHint, isSubdir = true)
                    traverseDoc(child.id, childPath, depth + 1, nextHint)
                } else {
                    visitedNodes++
                    scannedFiles++
                    val category = classifyFileName(child.name, inheritedHint) ?: continue
                    if (!matchesAgeFilter(child.lastModified, nowMs, ageFilter)) continue
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, child.id)
                    detectedBytes += child.size
                    foundItems.add(
                        JunkFileItem(
                            id = "uri:$docUri",
                            name = child.name,
                            displayPath = childPath,
                            sizeBytes = child.size,
                            lastModifiedMs = child.lastModified,
                            category = category,
                            scope = JunkScanScope.USER_SELECTED_FOLDER,
                            documentUri = docUri.toString(),
                            isSelected = true
                        )
                    )
                }
            }
        }

        traverseDoc(rootDocId, rootLabel, depth = 0, inheritedHint = null)

        val sortedItems = foundItems.sortedWith(
            compareBy<JunkFileItem> { it.category.ordinal }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.displayPath }
        )
        val endMs = System.currentTimeMillis()
        onProgress(
            JunkScanProgress(
                isScanning = false,
                scannedDirectories = scannedDirs,
                scannedFiles = scannedFiles,
                detectedJunkFiles = sortedItems.size,
                detectedJunkBytes = sortedItems.sumOf { it.sizeBytes },
                currentPathLabel = "Scan complete",
                progressFraction = 1f
            )
        )

        return JunkScanReport(
            items = sortedItems,
            scannedDirectories = scannedDirs,
            scannedFiles = scannedFiles,
            scannedScopeLabel = "Folder: $rootLabel",
            ageFilter = ageFilter,
            storageSnapshot = storageSnapshot,
            completedAtMs = endMs,
            durationMs = (endMs - startMs).coerceAtLeast(1L)
        )
    }

    /**
     * Deletes user-selected app-storage junk files safely after verifying canonical containment
     * inside [allowedRoots] and checking protected extensions. Also prunes newly empty cache/temp
     * parent subdirectories inside [allowedRoots].
     */
    fun cleanSelectedFiles(
        selectedItems: List<JunkFileItem>,
        allowedRoots: List<File>
    ): JunkCleanupResult {
        val canonicalRoots = allowedRoots.mapNotNull { runCatching { it.canonicalPath }.getOrNull() }
        var deletedFiles = 0
        var prunedDirs = 0
        var reclaimedBytes = 0L
        var skipped = 0
        val byCategory = mutableMapOf<JunkCategory, Long>()
        val candidateParentDirs = linkedSetOf<File>()

        val targets = selectedItems.filter {
            it.isSelected && it.scope == JunkScanScope.APP_STORAGE
        }

        for (item in targets) {
            val path = item.filePath ?: run { skipped++; continue }
            val file = File(path)
            if (!isPathSafelyInsideRoots(file, canonicalRoots) || !file.isFile) {
                skipped++
                continue
            }
            if (isProtectedFileName(file.name)) {
                skipped++
                continue
            }
            val sizeBefore = file.length().coerceAtLeast(0L)
            val parent = file.parentFile
            if (file.delete()) {
                deletedFiles++
                reclaimedBytes += sizeBefore
                byCategory[item.category] = (byCategory[item.category] ?: 0L) + sizeBefore
                if (parent != null) candidateParentDirs.add(parent)
            } else {
                skipped++
            }
        }

        // Safely prune empty nested cache/temp subdirectories that were emptied by deletion
        val sortedParents = candidateParentDirs.sortedByDescending {
            runCatching { it.canonicalPath.length }.getOrDefault(0)
        }
        for (dir in sortedParents) {
            var current: File? = dir
            while (current != null && isPathSafelyInsideRoots(current, canonicalRoots)) {
                val lower = current.name.lowercase(Locale.ROOT)
                if (lower in PROTECTED_DIRECTORY_NAMES) break
                val remaining = current.listFiles()
                if (remaining != null && remaining.isEmpty() && current.delete()) {
                    prunedDirs++
                    current = current.parentFile
                } else {
                    break
                }
            }
        }

        return JunkCleanupResult(
            deletedFilesCount = deletedFiles,
            prunedEmptyDirsCount = prunedDirs,
            reclaimedBytes = reclaimedBytes,
            skippedCount = skipped,
            reclaimedByCategory = byCategory
        )
    }

    /**
     * Deletes user-selected junk files across both app-owned storage and SAF document URIs.
     */
    fun cleanSelectedItems(
        context: Context,
        selectedItems: List<JunkFileItem>
    ): JunkCleanupResult {
        val allowedRoots = getAppOwnedScanRoots(context).map { it.first }
        val appResult = cleanSelectedFiles(selectedItems, allowedRoots)

        val resolver: ContentResolver = context.contentResolver
        var safDeleted = 0
        var safReclaimed = 0L
        var safSkipped = 0
        val combinedByCategory = appResult.reclaimedByCategory.toMutableMap()

        val safTargets = selectedItems.filter {
            it.isSelected && it.scope == JunkScanScope.USER_SELECTED_FOLDER
        }

        for (item in safTargets) {
            val uriStr = item.documentUri ?: run { safSkipped++; continue }
            if (isProtectedFileName(item.name)) {
                safSkipped++
                continue
            }
            val deleted = runCatching {
                DocumentsContract.deleteDocument(resolver, Uri.parse(uriStr))
            }.getOrDefault(false)
            if (deleted) {
                safDeleted++
                val size = item.sizeBytes.coerceAtLeast(0L)
                safReclaimed += size
                combinedByCategory[item.category] = (combinedByCategory[item.category] ?: 0L) + size
            } else {
                safSkipped++
            }
        }

        return JunkCleanupResult(
            deletedFilesCount = appResult.deletedFilesCount + safDeleted,
            prunedEmptyDirsCount = appResult.prunedEmptyDirsCount,
            reclaimedBytes = appResult.reclaimedBytes + safReclaimed,
            skippedCount = appResult.skippedCount + safSkipped,
            reclaimedByCategory = combinedByCategory
        )
    }

    internal fun resolveDirectoryCategoryHint(
        dirNameLower: String,
        inheritedHint: JunkCategory?,
        isSubdir: Boolean
    ): JunkCategory? {
        if (!isSubdir) return inheritedHint
        return when {
            dirNameLower in THUMBNAIL_DIRECTORY_NAMES -> JunkCategory.THUMBNAIL_CACHE
            dirNameLower in LOG_DIRECTORY_NAMES -> JunkCategory.STALE_LOGS
            dirNameLower in TEMP_DIRECTORY_NAMES -> JunkCategory.TEMP_FILES
            dirNameLower in CACHE_DIRECTORY_NAMES -> JunkCategory.APP_CACHE
            else -> inheritedHint
        }
    }

    /**
     * Classifies a file into its [JunkCategory], or returns `null` if the file is protected
     * or not recognized as residual cache / temporary junk.
     */
    internal fun classifyFileName(fileName: String, directoryHint: JunkCategory?): JunkCategory? {
        val lower = fileName.lowercase(Locale.ROOT)
        if (isProtectedFileName(lower)) return null

        val ext = lower.substringAfterLast('.', "")

        // Specific filename/extension matches override broad directory hints for higher precision
        if (lower.startsWith(".thumbdata") || lower.startsWith("thumb_") || ext in THUMBNAIL_EXTENSIONS) {
            return JunkCategory.THUMBNAIL_CACHE
        }
        if (ext in LOG_EXTENSIONS || lower.startsWith("crash_") || lower.startsWith("log_")) {
            return JunkCategory.STALE_LOGS
        }
        if (ext in TEMP_EXTENSIONS || lower.endsWith("~") || lower.startsWith("tmp_") || lower.startsWith("temp_")) {
            return JunkCategory.TEMP_FILES
        }
        if (ext == "cache" || lower.startsWith("cache_")) {
            return JunkCategory.APP_CACHE
        }

        // Fall back to enclosing cache/temp/log/thumbnail directory classification
        return directoryHint
    }

    internal fun matchesAgeFilter(
        lastModifiedMs: Long,
        nowMs: Long,
        ageFilter: JunkAgeFilter
    ): Boolean {
        if (ageFilter == JunkAgeFilter.ALL || lastModifiedMs <= 0L) return true
        val ageMs = (nowMs - lastModifiedMs).coerceAtLeast(0L)
        return ageMs >= ageFilter.minAgeMs
    }

    internal fun isProtectedFileName(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        val ext = lower.substringAfterLast('.', "")
        return ext in PROTECTED_EXTENSIONS
    }

    private fun isPathSafelyInsideRoots(target: File, canonicalRoots: List<String>): Boolean {
        val canonicalTarget = runCatching { target.canonicalPath }.getOrNull() ?: return false
        return canonicalRoots.any { root ->
            canonicalTarget.startsWith(root + File.separator) && canonicalTarget != root
        }
    }

    private fun buildRelativeDisplayPath(rootLabel: String, rootCanonical: String, targetCanonical: String): String {
        if (targetCanonical == rootCanonical) return rootLabel
        val suffix = targetCanonical.removePrefix(rootCanonical).trimStart(File.separatorChar)
        return "$rootLabel/$suffix"
    }

    fun formatBytesReadable(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            else -> "$safe B"
        }
    }

    fun formatFileAgeLabel(lastModifiedMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (lastModifiedMs <= 0L) return "Unknown age"
        val diffMs = (nowMs - lastModifiedMs).coerceAtLeast(0L)
        val minutes = diffMs / (60L * 1000L)
        val hours = diffMs / (60L * 60L * 1000L)
        val days = diffMs / (24L * 60L * 60L * 1000L)
        return when {
            days >= 1L -> "${days}d ago"
            hours >= 1L -> "${hours}h ago"
            minutes >= 1L -> "${minutes}m ago"
            else -> "Just now"
        }
    }
}
