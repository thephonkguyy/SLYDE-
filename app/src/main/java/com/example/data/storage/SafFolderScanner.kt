package com.example.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SafFolderScanResult(
    val uriString: String,
    val displayName: String,
    val displayPath: String,
    val hasPermission: Boolean,
    val permissionRevoked: Boolean,
    val accessibleFiles: List<FileItem>,
    val totalIndexedBytes: Long,
    val hiddenSkippedCount: Int = 0,
    val inaccessibleSkippedCount: Int = 0,
    val scannedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Official Android Storage Access Framework (SAF) folder scanner.
 *
 * Scans only explicitly user-selected SAF tree URIs, enforces StoragePrivacyPolicy,
 * gracefully reports revoked permissions, and builds standard initial location hints.
 */
class SafFolderScanner(private val context: Context) {

    fun hasPersistedReadPermission(treeUri: Uri): Boolean {
        val target = treeUri.toString()
        val persistedMatch = runCatching {
            context.contentResolver.persistedUriPermissions.any {
                it.uri.toString() == target && it.isReadPermission
            }
        }.getOrDefault(false)
        if (persistedMatch) return true
        return runCatching {
            DocumentFile.fromTreeUri(context, treeUri)?.canRead() == true
        }.getOrDefault(false)
    }

    fun resolveDisplayNameAndPath(treeUri: Uri): Pair<String, String> {
        val docName = runCatching { DocumentFile.fromTreeUri(context, treeUri)?.name }.getOrNull()
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: Uri.decode(treeUri.lastPathSegment ?: "")
        val cleanDocId = docId.trim()
        val path = when {
            cleanDocId.startsWith("primary:", ignoreCase = true) -> {
                val rel = cleanDocId.substringAfter(':').trim('/')
                if (rel.isEmpty()) "Internal Storage" else "Internal Storage/$rel"
            }
            cleanDocId.contains(':') -> {
                val volume = cleanDocId.substringBefore(':')
                val rel = cleanDocId.substringAfter(':').trim('/')
                if (rel.isEmpty()) volume else "$volume/$rel"
            }
            else -> docName ?: "Selected Folder"
        }
        val name = docName?.takeIf { it.isNotBlank() }
            ?: path.substringAfterLast('/').ifBlank { path }
        return name to path
    }

    suspend fun scanFolder(
        treeUri: Uri,
        visibilitySettings: StorageVisibilitySettings,
        maxDepth: Int = 6,
        maxFiles: Int = 6000
    ): SafFolderScanResult = withContext(Dispatchers.IO) {
        val uriString = treeUri.toString()
        val (displayName, displayPath) = resolveDisplayNameAndPath(treeUri)

        val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
        val readable = hasPersistedReadPermission(treeUri) && rootDoc != null && runCatching { rootDoc.canRead() }.getOrDefault(false)

        if (!readable) {
            return@withContext SafFolderScanResult(
                uriString = uriString,
                displayName = displayName,
                displayPath = displayPath,
                hasPermission = false,
                permissionRevoked = true,
                accessibleFiles = emptyList(),
                totalIndexedBytes = 0L
            )
        }

        // Block scanning protected root trees directly
        if (StoragePrivacyPolicy.isProtectedLocation(displayName, displayPath, uriString)) {
            return@withContext SafFolderScanResult(
                uriString = uriString,
                displayName = displayName,
                displayPath = displayPath,
                hasPermission = true,
                permissionRevoked = false,
                accessibleFiles = emptyList(),
                totalIndexedBytes = 0L,
                inaccessibleSkippedCount = 1
            )
        }

        val collected = ArrayList<FileItem>()
        var hiddenSkipped = 0
        var inaccessibleSkipped = 0
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rootDocId != null) {
            val visitedDocIds = HashSet<String>()
            val queue = ArrayDeque<Triple<String, String, Int>>()
            queue.add(Triple(rootDocId, displayName, 0))
            visitedDocIds.add(rootDocId)

            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_FLAGS
            )

            while (queue.isNotEmpty() && collected.size < maxFiles) {
                val (currentDocId, parentName, depth) = queue.removeFirst()
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
                val queried = runCatching {
                    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                        val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                        while (cursor.moveToNext() && collected.size < maxFiles) {
                            val childId = if (idCol >= 0) cursor.getString(idCol) else continue
                            val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: "unnamed"
                            val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                            val isDir = rawMime == DocumentsContract.Document.MIME_TYPE_DIR
                            val childDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val relativeHint = childId.substringAfter(':', childId)

                            if (StoragePrivacyPolicy.isProtectedLocation(name, relativeHint, childDocUri.toString())) {
                                inaccessibleSkipped++
                                continue
                            }
                            if (StoragePrivacyPolicy.isHiddenDotEntry(name, relativeHint, childDocUri.toString()) && visibilitySettings.hideHiddenFiles) {
                                hiddenSkipped++
                                continue
                            }
                            if (StoragePrivacyPolicy.isCacheDirectory(name, relativeHint, childDocUri.toString()) && visibilitySettings.hideCacheDirs) {
                                hiddenSkipped++
                                continue
                            }

                            if (isDir) {
                                if (depth < maxDepth && visitedDocIds.add(childId)) {
                                    queue.add(Triple(childId, name, depth + 1))
                                }
                            } else {
                                val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                                val modified = if (modCol >= 0) cursor.getLong(modCol).coerceAtLeast(0L) else 0L
                                val mime = FileFormatUtils.resolveMimeType(name, rawMime)
                                collected.add(
                                    FileItem(
                                        id = childDocUri.toString(),
                                        name = name,
                                        uri = childDocUri,
                                        path = null,
                                        sizeBytes = size,
                                        lastModifiedMillis = modified,
                                        mimeType = mime,
                                        extension = FileFormatUtils.extractExtension(name),
                                        category = FileFormatUtils.categorize(name, mime, false),
                                        source = FileSource.SAF_DOCUMENT,
                                        isDirectory = false,
                                        bucketName = parentName
                                    )
                                )
                            }
                        }
                    }
                }
                if (queried.isFailure) {
                    inaccessibleSkipped++
                }
            }
        } else if (rootDoc != null) {
            // Fallback using DocumentFile traversal when tree document ID is unavailable (e.g. test providers)
            fun traverse(dir: DocumentFile, parentName: String, depth: Int) {
                if (collected.size >= maxFiles || depth > maxDepth) return
                val children = runCatching { dir.listFiles() }.getOrElse {
                    inaccessibleSkipped++
                    return
                }
                for (child in children) {
                    if (collected.size >= maxFiles) break
                    val name = child.name ?: "unnamed"
                    val uriStr = child.uri.toString()
                    if (StoragePrivacyPolicy.isProtectedLocation(name, null, uriStr)) {
                        inaccessibleSkipped++
                        continue
                    }
                    if (!child.canRead()) {
                        inaccessibleSkipped++
                        continue
                    }
                    if (StoragePrivacyPolicy.isHiddenDotEntry(name, null, uriStr) && visibilitySettings.hideHiddenFiles) {
                        hiddenSkipped++
                        continue
                    }
                    if (StoragePrivacyPolicy.isCacheDirectory(name, null, uriStr) && visibilitySettings.hideCacheDirs) {
                        hiddenSkipped++
                        continue
                    }
                    if (child.isDirectory) {
                        traverse(child, name, depth + 1)
                    } else {
                        val mime = FileFormatUtils.resolveMimeType(name, child.type)
                        collected.add(
                            FileItem(
                                id = uriStr,
                                name = name,
                                uri = child.uri,
                                path = null,
                                sizeBytes = child.length().coerceAtLeast(0L),
                                lastModifiedMillis = child.lastModified().coerceAtLeast(0L),
                                mimeType = mime,
                                extension = FileFormatUtils.extractExtension(name),
                                category = FileFormatUtils.categorize(name, mime, false),
                                source = FileSource.SAF_DOCUMENT,
                                isDirectory = false,
                                bucketName = parentName
                            )
                        )
                    }
                }
            }
            traverse(rootDoc, displayName, 0)
        }

        val totalBytes = collected.sumOf { it.sizeBytes }
        SafFolderScanResult(
            uriString = uriString,
            displayName = displayName,
            displayPath = displayPath,
            hasPermission = true,
            permissionRevoked = false,
            accessibleFiles = collected,
            totalIndexedBytes = totalBytes,
            hiddenSkippedCount = hiddenSkipped,
            inaccessibleSkippedCount = inaccessibleSkipped
        )
    }

    companion object {
        val STANDARD_FOLDER_PRESETS: List<Pair<String, String>> = listOf(
            "DCIM" to "DCIM",
            "Pictures" to "Pictures",
            "Screenshots" to "Pictures/Screenshots",
            "Movies" to "Movies",
            "Download" to "Download",
            "Documents" to "Documents",
            "Music" to "Music"
        )

        fun buildInitialUriForFolder(relativePath: String?): Uri? {
            if (relativePath.isNullOrBlank()) return null
            return runCatching {
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:${relativePath.trim('/')}"
                )
            }.getOrNull()
        }
    }
}
