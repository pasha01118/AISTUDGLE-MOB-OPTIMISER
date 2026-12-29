package com.example.scanner

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.util.Locale

enum class DeepScanItemType {
    RESIDUAL_CACHE,
    EMPTY_FOLDER
}

enum class DeepScanScope {
    APP_STORAGE,
    USER_SELECTED_FOLDER
}

data class DeepScanItem(
    val id: String,
    val name: String,
    val displayPath: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val type: DeepScanItemType,
    val scope: DeepScanScope,
    val filePath: String? = null,
    val documentUri: String? = null,
    val depth: Int = 0,
    val isSelected: Boolean = true
)

data class DeepScanProgress(
    val isScanning: Boolean = false,
    val scannedDirectories: Int = 0,
    val scannedFiles: Int = 0,
    val currentPathLabel: String = "",
    val progressFraction: Float = 0f
)

data class DeepScanReport(
    val items: List<DeepScanItem> = emptyList(),
    val scannedDirectories: Int = 0,
    val scannedFiles: Int = 0,
    val residualCacheCount: Int = 0,
    val residualCacheBytes: Long = 0L,
    val emptyFolderCount: Int = 0,
    val scannedScopeLabel: String = "App Cache & Sandbox",
    val completedAtMs: Long = 0L,
    val durationMs: Long = 0L
)

data class DeepScanCleanupResult(
    val deletedFilesCount: Int,
    val deletedFoldersCount: Int,
    val reclaimedBytes: Long,
    val skippedCount: Int
)

/**
 * Play-Policy-compliant storage deep scanner that inspects:
 * 1. App-owned cache & sandbox directories (zero permissions required), and
 * 2. An optional user-selected external folder via Android's Storage Access Framework
 *    (`OpenDocumentTree`, zero broad storage permissions required).
 *
 * Strictly avoids symlinks/path traversal, protects SQLite databases, preferences, and
 * downloaded LiteRT-LM models, and verifies every file/folder before deletion.
 */
object DeepScanEngine {

    private val RESIDUAL_EXTENSIONS = setOf(
        "tmp", "temp", "cache", "bak", "old", "log", "dmp", "crdownload", "part", "chk"
    )

    private val CACHE_DIRECTORY_NAMES = setOf(
        "cache", "caches", "temp", "tmp", "thumbnails", ".thumbnails", "code_cache",
        "image_cache", "http_cache", "webview", "logs", "crash_logs", "residual"
    )

    private val PROTECTED_DIRECTORY_NAMES = setOf(
        "databases", "shared_prefs", "no_backup", "models", "litertlm", "datastore", "exports"
    )

    private val PROTECTED_EXTENSIONS = setOf(
        "db", "db-wal", "db-shm", "db-journal", "litertlm", "tflite", "task", "keystore", "jks"
    )

    private const val MAX_SCAN_DEPTH = 12
    private const val MAX_VISITED_NODES = 15_000

    /**
     * Returns the safe app-owned roots eligible for local sandbox deep scanning.
     * Pair of (Directory, isCacheRoot) where cache roots treat all files inside as residual cache.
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
     * Scans the provided filesystem roots for residual cache files and empty folders.
     * Exposed directly so pure JVM unit tests can verify scanning against temporary directories.
     */
    fun scanDirectories(
        roots: List<Pair<File, Boolean>>,
        scopeLabel: String = "App Cache & Sandbox",
        onProgress: (DeepScanProgress) -> Unit = {}
    ): DeepScanReport {
        val startMs = System.currentTimeMillis()
        val foundItems = mutableListOf<DeepScanItem>()
        var scannedDirs = 0
        var scannedFiles = 0
        var visitedNodes = 0

        val totalRoots = roots.size.coerceAtLeast(1)

        roots.forEachIndexed { rootIndex, (rootDir, isCacheRoot) ->
            if (!rootDir.exists() || !rootDir.isDirectory) return@forEachIndexed
            val rootCanonical = runCatching { rootDir.canonicalPath }.getOrNull() ?: return@forEachIndexed
            val rootLabel = rootDir.name.ifBlank { "storage" }

            fun traverse(dir: File, depth: Int, insideCacheDir: Boolean): Boolean {
                if (depth > MAX_SCAN_DEPTH || visitedNodes >= MAX_VISITED_NODES) return false
                val dirCanonical = runCatching { dir.canonicalPath }.getOrNull() ?: return false

                // Reject symlinks escaping outside the scan root
                if (dirCanonical != rootCanonical && !dirCanonical.startsWith(rootCanonical + File.separator)) {
                    return false
                }

                // Skip protected directories (databases, prefs, on-device ML models, etc.)
                if (depth > 0 && dir.name.lowercase(Locale.ROOT) in PROTECTED_DIRECTORY_NAMES) {
                    return false
                }

                visitedNodes++
                scannedDirs++

                val relPath = buildRelativeDisplayPath(rootLabel, rootCanonical, dirCanonical)
                if (scannedDirs % 5 == 0 || depth <= 1) {
                    val baseFrac = rootIndex.toFloat() / totalRoots.toFloat()
                    val subFrac = ((scannedDirs.coerceAtMost(200) / 200f) / totalRoots.toFloat()) * 0.9f
                    onProgress(
                        DeepScanProgress(
                            isScanning = true,
                            scannedDirectories = scannedDirs,
                            scannedFiles = scannedFiles,
                            currentPathLabel = relPath,
                            progressFraction = (baseFrac + subFrac).coerceIn(0.05f, 0.95f)
                        )
                    )
                }

                val children = dir.listFiles() ?: return false
                val currentInCache = insideCacheDir ||
                    (depth > 0 && dir.name.lowercase(Locale.ROOT) in CACHE_DIRECTORY_NAMES)

                var hasRemainingNonEmptyContent = false

                for (child in children) {
                    if (visitedNodes >= MAX_VISITED_NODES) {
                        hasRemainingNonEmptyContent = true
                        break
                    }
                    val childCanonical = runCatching { child.canonicalPath }.getOrNull()
                    if (childCanonical == null || !childCanonical.startsWith(rootCanonical + File.separator)) {
                        hasRemainingNonEmptyContent = true
                        continue
                    }

                    if (child.isDirectory) {
                        val childIsEffectivelyEmpty = traverse(child, depth + 1, currentInCache)
                        if (!childIsEffectivelyEmpty) {
                            hasRemainingNonEmptyContent = true
                        }
                    } else if (child.isFile) {
                        visitedNodes++
                        scannedFiles++
                        if (isResidualCacheFile(child, currentInCache)) {
                            val size = child.length().coerceAtLeast(0L)
                            foundItems.add(
                                DeepScanItem(
                                    id = "file:${childCanonical}",
                                    name = child.name,
                                    displayPath = buildRelativeDisplayPath(rootLabel, rootCanonical, childCanonical),
                                    sizeBytes = size,
                                    lastModifiedMs = child.lastModified(),
                                    type = DeepScanItemType.RESIDUAL_CACHE,
                                    scope = DeepScanScope.APP_STORAGE,
                                    filePath = childCanonical,
                                    depth = depth + 1,
                                    isSelected = true
                                )
                            )
                        } else {
                            hasRemainingNonEmptyContent = true
                        }
                    }
                }

                // A directory (never the root itself) is empty if it currently has no children
                // OR only contained empty subdirectories (nested empty folder chains).
                val isCurrentlyEmptyOnDisk = children.isEmpty()
                val containsOnlyEmptySubdirs = children.isNotEmpty() &&
                    children.all { it.isDirectory } &&
                    !hasRemainingNonEmptyContent

                if (depth > 0 && (isCurrentlyEmptyOnDisk || containsOnlyEmptySubdirs)) {
                    foundItems.add(
                        DeepScanItem(
                            id = "dir:${dirCanonical}",
                            name = dir.name,
                            displayPath = relPath,
                            sizeBytes = 0L,
                            lastModifiedMs = dir.lastModified(),
                            type = DeepScanItemType.EMPTY_FOLDER,
                            scope = DeepScanScope.APP_STORAGE,
                            filePath = dirCanonical,
                            depth = depth,
                            isSelected = true
                        )
                    )
                    return true
                }

                return false
            }

            traverse(rootDir, depth = 0, insideCacheDir = isCacheRoot)
        }

        val sortedItems = foundItems.sortedWith(
            compareBy<DeepScanItem> { it.type.ordinal }
                .thenByDescending { it.sizeBytes }
                .thenByDescending { it.depth }
                .thenBy { it.displayPath }
        )

        val cacheItems = sortedItems.filter { it.type == DeepScanItemType.RESIDUAL_CACHE }
        val emptyFolders = sortedItems.filter { it.type == DeepScanItemType.EMPTY_FOLDER }
        val now = System.currentTimeMillis()

        onProgress(
            DeepScanProgress(
                isScanning = false,
                scannedDirectories = scannedDirs,
                scannedFiles = scannedFiles,
                currentPathLabel = "Scan complete",
                progressFraction = 1f
            )
        )

        return DeepScanReport(
            items = sortedItems,
            scannedDirectories = scannedDirs,
            scannedFiles = scannedFiles,
            residualCacheCount = cacheItems.size,
            residualCacheBytes = cacheItems.sumOf { it.sizeBytes },
            emptyFolderCount = emptyFolders.size,
            scannedScopeLabel = scopeLabel,
            completedAtMs = now,
            durationMs = (now - startMs).coerceAtLeast(1L)
        )
    }

    /**
     * Scans a user-selected folder via Android's zero-permission Storage Access Framework (SAF).
     */
    fun scanDocumentTree(
        context: Context,
        treeUri: Uri,
        onProgress: (DeepScanProgress) -> Unit = {}
    ): DeepScanReport {
        val startMs = System.currentTimeMillis()
        val resolver = context.contentResolver
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return DeepScanReport(
                scannedScopeLabel = "Selected Folder (Unavailable)",
                completedAtMs = System.currentTimeMillis(),
                durationMs = 1L
            )

        val rootLabel = rootDocId.substringAfterLast(':').ifBlank { "Selected Folder" }
        val foundItems = mutableListOf<DeepScanItem>()
        var scannedDirs = 0
        var scannedFiles = 0
        var visitedNodes = 0

        fun traverseDoc(docId: String, pathPrefix: String, depth: Int, insideCacheDir: Boolean): Boolean {
            if (depth > MAX_SCAN_DEPTH || visitedNodes >= MAX_VISITED_NODES) return false
            visitedNodes++
            scannedDirs++

            if (scannedDirs % 5 == 0 || depth <= 1) {
                onProgress(
                    DeepScanProgress(
                        isScanning = true,
                        scannedDirectories = scannedDirs,
                        scannedFiles = scannedFiles,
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

            data class ChildNode(
                val id: String,
                val name: String,
                val isDir: Boolean,
                val size: Long,
                val lastModified: Long
            )

            val children = mutableListOf<ChildNode>()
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
                            ChildNode(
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
                return false
            } finally {
                cursor?.close()
            }

            var hasRemainingNonEmptyContent = false
            for (child in children) {
                if (visitedNodes >= MAX_VISITED_NODES) {
                    hasRemainingNonEmptyContent = true
                    break
                }
                val childPath = "$pathPrefix/${child.name}"
                if (child.isDir) {
                    val lowerName = child.name.lowercase(Locale.ROOT)
                    if (lowerName in PROTECTED_DIRECTORY_NAMES) {
                        hasRemainingNonEmptyContent = true
                        continue
                    }
                    val childInCache = insideCacheDir || (lowerName in CACHE_DIRECTORY_NAMES)
                    val childEmpty = traverseDoc(child.id, childPath, depth + 1, childInCache)
                    if (!childEmpty) {
                        hasRemainingNonEmptyContent = true
                    }
                } else {
                    visitedNodes++
                    scannedFiles++
                    if (isResidualCacheName(child.name, insideCacheDir)) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, child.id)
                        foundItems.add(
                            DeepScanItem(
                                id = "uri:$docUri",
                                name = child.name,
                                displayPath = childPath,
                                sizeBytes = child.size,
                                lastModifiedMs = child.lastModified,
                                type = DeepScanItemType.RESIDUAL_CACHE,
                                scope = DeepScanScope.USER_SELECTED_FOLDER,
                                documentUri = docUri.toString(),
                                depth = depth + 1,
                                isSelected = true
                            )
                        )
                    } else {
                        hasRemainingNonEmptyContent = true
                    }
                }
            }

            val isCurrentlyEmpty = children.isEmpty()
            val containsOnlyEmptyDirs = children.isNotEmpty() &&
                children.all { it.isDir } &&
                !hasRemainingNonEmptyContent

            if (depth > 0 && (isCurrentlyEmpty || containsOnlyEmptyDirs)) {
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val folderName = pathPrefix.substringAfterLast('/')
                foundItems.add(
                    DeepScanItem(
                        id = "uri:$docUri",
                        name = folderName,
                        displayPath = pathPrefix,
                        sizeBytes = 0L,
                        lastModifiedMs = 0L,
                        type = DeepScanItemType.EMPTY_FOLDER,
                        scope = DeepScanScope.USER_SELECTED_FOLDER,
                        documentUri = docUri.toString(),
                        depth = depth,
                        isSelected = true
                    )
                )
                return true
            }

            return false
        }

        traverseDoc(rootDocId, rootLabel, depth = 0, insideCacheDir = false)

        val sortedItems = foundItems.sortedWith(
            compareBy<DeepScanItem> { it.type.ordinal }
                .thenByDescending { it.sizeBytes }
                .thenByDescending { it.depth }
                .thenBy { it.displayPath }
        )

        val cacheItems = sortedItems.filter { it.type == DeepScanItemType.RESIDUAL_CACHE }
        val emptyFolders = sortedItems.filter { it.type == DeepScanItemType.EMPTY_FOLDER }
        val now = System.currentTimeMillis()

        onProgress(
            DeepScanProgress(
                isScanning = false,
                scannedDirectories = scannedDirs,
                scannedFiles = scannedFiles,
                currentPathLabel = "Scan complete",
                progressFraction = 1f
            )
        )

        return DeepScanReport(
            items = sortedItems,
            scannedDirectories = scannedDirs,
            scannedFiles = scannedFiles,
            residualCacheCount = cacheItems.size,
            residualCacheBytes = cacheItems.sumOf { it.sizeBytes },
            emptyFolderCount = emptyFolders.size,
            scannedScopeLabel = "Folder: $rootLabel",
            completedAtMs = now,
            durationMs = (now - startMs).coerceAtLeast(1L)
        )
    }

    /**
     * Deletes user-selected app-storage filesystem items safely after verifying each target
     * resides inside [allowedRoots], is not a root itself, and (for folders) is truly empty.
     */
    fun cleanSelectedFiles(
        selectedItems: List<DeepScanItem>,
        allowedRoots: List<File>
    ): DeepScanCleanupResult {
        val canonicalRoots = allowedRoots.mapNotNull { runCatching { it.canonicalPath }.getOrNull() }
        var deletedFiles = 0
        var deletedFolders = 0
        var reclaimedBytes = 0L
        var skipped = 0

        val cacheFiles = selectedItems.filter {
            it.isSelected && it.scope == DeepScanScope.APP_STORAGE && it.type == DeepScanItemType.RESIDUAL_CACHE
        }
        val emptyFolders = selectedItems.filter {
            it.isSelected && it.scope == DeepScanScope.APP_STORAGE && it.type == DeepScanItemType.EMPTY_FOLDER
        }.sortedByDescending { it.depth }

        for (item in cacheFiles) {
            val path = item.filePath ?: run { skipped++; continue }
            val file = File(path)
            if (!isPathSafelyInsideRoots(file, canonicalRoots) || !file.isFile) {
                skipped++
                continue
            }
            if (isProtectedFile(file)) {
                skipped++
                continue
            }
            val sizeBefore = file.length().coerceAtLeast(0L)
            if (file.delete()) {
                deletedFiles++
                reclaimedBytes += sizeBefore
            } else {
                skipped++
            }
        }

        for (item in emptyFolders) {
            val path = item.filePath ?: run { skipped++; continue }
            val dir = File(path)
            if (!isPathSafelyInsideRoots(dir, canonicalRoots) || !dir.isDirectory) {
                skipped++
                continue
            }
            if (dir.name.lowercase(Locale.ROOT) in PROTECTED_DIRECTORY_NAMES) {
                skipped++
                continue
            }
            val remaining = dir.listFiles()
            if (remaining != null && remaining.isEmpty() && dir.delete()) {
                deletedFolders++
            } else {
                skipped++
            }
        }

        return DeepScanCleanupResult(
            deletedFilesCount = deletedFiles,
            deletedFoldersCount = deletedFolders,
            reclaimedBytes = reclaimedBytes,
            skippedCount = skipped
        )
    }

    /**
     * Deletes user-selected items across both app-owned storage and SAF document URIs.
     */
    fun cleanSelectedItems(
        context: Context,
        selectedItems: List<DeepScanItem>
    ): DeepScanCleanupResult {
        val allowedRoots = getAppOwnedScanRoots(context).map { it.first }
        val appResult = cleanSelectedFiles(selectedItems, allowedRoots)

        val resolver: ContentResolver = context.contentResolver
        var safDeletedFiles = 0
        var safDeletedFolders = 0
        var safReclaimedBytes = 0L
        var safSkipped = 0

        val safCacheFiles = selectedItems.filter {
            it.isSelected && it.scope == DeepScanScope.USER_SELECTED_FOLDER && it.type == DeepScanItemType.RESIDUAL_CACHE
        }
        val safEmptyFolders = selectedItems.filter {
            it.isSelected && it.scope == DeepScanScope.USER_SELECTED_FOLDER && it.type == DeepScanItemType.EMPTY_FOLDER
        }.sortedByDescending { it.depth }

        for (item in safCacheFiles) {
            val uriStr = item.documentUri ?: run { safSkipped++; continue }
            val deleted = runCatching {
                DocumentsContract.deleteDocument(resolver, Uri.parse(uriStr))
            }.getOrDefault(false)
            if (deleted) {
                safDeletedFiles++
                safReclaimedBytes += item.sizeBytes.coerceAtLeast(0L)
            } else {
                safSkipped++
            }
        }

        for (item in safEmptyFolders) {
            val uriStr = item.documentUri ?: run { safSkipped++; continue }
            val deleted = runCatching {
                DocumentsContract.deleteDocument(resolver, Uri.parse(uriStr))
            }.getOrDefault(false)
            if (deleted) {
                safDeletedFolders++
            } else {
                safSkipped++
            }
        }

        return DeepScanCleanupResult(
            deletedFilesCount = appResult.deletedFilesCount + safDeletedFiles,
            deletedFoldersCount = appResult.deletedFoldersCount + safDeletedFolders,
            reclaimedBytes = appResult.reclaimedBytes + safReclaimedBytes,
            skippedCount = appResult.skippedCount + safSkipped
        )
    }

    private fun isResidualCacheFile(file: File, insideCacheDir: Boolean): Boolean {
        if (isProtectedFile(file)) return false
        return isResidualCacheName(file.name, insideCacheDir)
    }

    internal fun isResidualCacheName(fileName: String, insideCacheDir: Boolean): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        val ext = lower.substringAfterLast('.', "")
        if (ext in PROTECTED_EXTENSIONS) return false
        if (insideCacheDir) return true
        if (ext in RESIDUAL_EXTENSIONS) return true
        if (lower.endsWith("~") || lower.startsWith("tmp_") || lower.startsWith("cache_")) return true
        return false
    }

    private fun isProtectedFile(file: File): Boolean {
        val ext = file.name.lowercase(Locale.ROOT).substringAfterLast('.', "")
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
}
