package com.example.data.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

data class ZipEntryInfo(
    val name: String,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val isDirectory: Boolean
)

class FileSystemRepository(private val context: Context) {

    fun getQuickAccessRoots(): List<Pair<String, File>> {
        val primary = Environment.getExternalStorageDirectory()
        return listOf(
            "Internal Storage" to primary,
            "Downloads" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Documents" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "Pictures" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "DCIM" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            "Movies" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "Music" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        )
    }

    suspend fun listLocalDirectory(dirPath: String): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        try {
            val dir = File(dirPath)
            if (!dir.exists()) return@withContext Result.failure(IllegalStateException("Folder does not exist or has not been created yet"))
            if (!dir.canRead()) return@withContext Result.failure(SecurityException("Directory is restricted or inaccessible without Android permission"))
            val children = dir.listFiles() ?: return@withContext Result.failure(SecurityException("Directory listing is restricted by Android scoped storage"))
            val items = children.map { file -> fileToItem(file) }
            Result.success(items)
        } catch (e: SecurityException) {
            Result.failure(SecurityException("Directory is restricted or inaccessible: ${e.message ?: "Access denied"}"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listSafDirectory(documentUri: Uri, isTreeRoot: Boolean = false): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        try {
            val doc = if (isTreeRoot) {
                DocumentFile.fromTreeUri(context, documentUri)
            } else {
                DocumentFile.fromTreeUri(context, documentUri) ?: DocumentFile.fromSingleUri(context, documentUri)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to access selected folder"))

            if (!doc.canRead()) {
                return@withContext Result.failure(SecurityException("SAF permission was revoked or expired"))
            }
            val items = doc.listFiles().map { child ->
                val name = child.name ?: "unnamed"
                val mime = FileFormatUtils.resolveMimeType(name, child.type)
                val isDir = child.isDirectory
                FileItem(
                    id = child.uri.toString(),
                    name = name,
                    uri = child.uri,
                    path = null,
                    sizeBytes = if (isDir) 0L else child.length().coerceAtLeast(0L),
                    lastModifiedMillis = child.lastModified(),
                    mimeType = mime,
                    extension = if (isDir) "" else FileFormatUtils.extractExtension(name),
                    category = FileFormatUtils.categorize(name, mime, isDir),
                    source = FileSource.SAF_DOCUMENT,
                    isDirectory = isDir
                )
            }
            Result.success(items)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun fileToItem(file: File): FileItem {
        val isDir = file.isDirectory
        val name = file.name.ifEmpty { file.path }
        val mime = if (isDir) "resource/folder" else FileFormatUtils.resolveMimeType(name)
        return FileItem(
            id = file.absolutePath,
            name = name,
            uri = getShareableUri(file),
            path = file.absolutePath,
            sizeBytes = if (isDir) 0L else file.length().coerceAtLeast(0L),
            lastModifiedMillis = file.lastModified(),
            mimeType = mime,
            extension = if (isDir) "" else FileFormatUtils.extractExtension(name),
            category = FileFormatUtils.categorize(name, mime, isDir),
            source = FileSource.LOCAL_FILE,
            isDirectory = isDir
        )
    }

    fun getShareableUri(file: File): Uri {
        return try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (_: Exception) {
            Uri.fromFile(file)
        }
    }

    fun getShareableUriForItem(item: FileItem): Uri {
        return if (item.source == FileSource.LOCAL_FILE && item.path != null) {
            getShareableUri(File(item.path))
        } else {
            item.uri
        }
    }

    suspend fun createFolder(parentPath: String, folderName: String): Result<File> = withContext(Dispatchers.IO) {
        val trimmed = folderName.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == ".." || trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')) {
            return@withContext Result.failure(IllegalArgumentException("Invalid folder name"))
        }
        try {
            val target = File(parentPath, trimmed)
            if (target.exists()) return@withContext Result.failure(IllegalStateException("Folder already exists"))
            if (target.mkdirs()) Result.success(target)
            else Result.failure(SecurityException("Unable to create folder in this location"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createSafFolder(parentTreeUri: Uri, folderName: String): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val parent = DocumentFile.fromTreeUri(context, parentTreeUri)
                ?: return@withContext Result.failure(IllegalStateException("Invalid SAF folder"))
            val created = parent.createDirectory(folderName.trim())
                ?: return@withContext Result.failure(SecurityException("Failed to create folder"))
            Result.success(created.uri)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun renameItem(item: FileItem, newName: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isEmpty() || clean == "." || clean == ".." || clean.contains('/') || clean.contains('\\') || clean.contains('\u0000')) {
            return@withContext Result.failure(IllegalArgumentException("Invalid file name"))
        }
        try {
            when (item.source) {
                FileSource.LOCAL_FILE -> {
                    val path = item.path ?: return@withContext Result.failure(IllegalStateException("Missing file path"))
                    val src = File(path)
                    val dst = File(src.parentFile, clean)
                    if (dst.exists()) return@withContext Result.failure(IllegalStateException("A file with that name already exists"))
                    if (src.renameTo(dst)) Result.success(clean)
                    else Result.failure(SecurityException("Rename denied. Grant All Files Access or use SAF."))
                }
                FileSource.SAF_DOCUMENT -> {
                    val renamed = DocumentsContract.renameDocument(context.contentResolver, item.uri, clean)
                    if (renamed != null) Result.success(clean)
                    else Result.failure(SecurityException("Document provider refused rename"))
                }
                else -> {
                    // Try MediaStore update first
                    val values = ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, clean)
                    }
                    val updated = context.contentResolver.update(item.uri, values, null, null)
                    if (updated > 0) Result.success(clean)
                    else {
                        val path = item.path
                        if (path != null) {
                            val src = File(path)
                            val dst = File(src.parentFile, clean)
                            if (src.exists() && !dst.exists() && src.renameTo(dst)) {
                                Result.success(clean)
                            } else {
                                Result.failure(SecurityException("Android scoped storage requires approval or ownership to rename this media file"))
                            }
                        } else {
                            Result.failure(SecurityException("Unable to rename this media item"))
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun copyOrMoveFile(item: FileItem, targetDirPath: String, move: Boolean): Result<File> = withContext(Dispatchers.IO) {
        try {
            val destDir = File(targetDirPath)
            if (!destDir.exists() || !destDir.isDirectory || !destDir.canWrite()) {
                return@withContext Result.failure(SecurityException("Destination folder is not writable. Check storage permissions."))
            }
            val srcPath = item.path
            if (srcPath != null) {
                val srcEntry = File(srcPath)
                if (move && srcEntry.parentFile?.canonicalPath == destDir.canonicalPath) {
                    return@withContext Result.failure(IllegalArgumentException("Item is already in this folder"))
                }
                if (srcEntry.exists() && srcEntry.isDirectory) {
                    val srcCanonical = srcEntry.canonicalPath
                    val destCanonical = destDir.canonicalPath
                    val prefix = if (srcCanonical.endsWith(File.separator)) srcCanonical else "$srcCanonical${File.separator}"
                    if (destCanonical == srcCanonical || destCanonical.startsWith(prefix)) {
                        return@withContext Result.failure(
                            IllegalArgumentException("Cannot ${if (move) "move" else "copy"} a folder into itself")
                        )
                    }
                    val destFile = resolveUniqueFile(destDir, item.name)
                    if (move && srcEntry.renameTo(destFile)) {
                        return@withContext Result.success(destFile)
                    }
                    val copied = srcEntry.copyRecursively(destFile, overwrite = false)
                    if (!copied) {
                        destFile.deleteRecursively()
                        return@withContext Result.failure(IllegalStateException("Failed to copy folder contents completely"))
                    }
                    if (move && !srcEntry.deleteRecursively()) {
                        return@withContext Result.failure(SecurityException("Copied folder, but could not remove all original files"))
                    }
                    return@withContext Result.success(destFile)
                }
            }
            val destFile = resolveUniqueFile(destDir, item.name)

            if (srcPath != null && File(srcPath).exists() && File(srcPath).canRead()) {
                val srcFile = File(srcPath)
                if (move && srcFile.renameTo(destFile)) {
                    return@withContext Result.success(destFile)
                }
                FileInputStream(srcFile).use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                if (move && destFile.exists() && destFile.length() == srcFile.length()) {
                    if (!srcFile.delete()) {
                        return@withContext Result.failure(SecurityException("Copied successfully, but original file could not be removed"))
                    }
                }
                return@withContext Result.success(destFile)
            }

            // Fallback via ContentResolver input stream
            context.contentResolver.openInputStream(item.uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Could not open source file"))

            if (move) {
                val deleted = if (item.source == FileSource.SAF_DOCUMENT) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, item.uri) }.getOrDefault(false)
                } else {
                    runCatching { context.contentResolver.delete(item.uri, null, null) > 0 }.getOrDefault(false)
                }
                if (!deleted) {
                    return@withContext Result.failure(SecurityException("Copied to destination, but Android prevented removing the original"))
                }
            }
            Result.success(destFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun resolveUniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dotIdx = desiredName.lastIndexOf('.')
        val base = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    suspend fun readTextPreview(uri: Uri, maxBytes: Int = 256 * 1024): Result<Pair<String, Boolean>> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(maxBytes + 1)
                var totalRead = 0
                while (totalRead < buffer.size) {
                    val read = input.read(buffer, totalRead, buffer.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                val truncated = totalRead > maxBytes
                val actualLength = minOf(totalRead, maxBytes)
                val text = String(buffer, 0, actualLength, Charsets.UTF_8)
                Result.success(text to truncated)
            } ?: Result.failure(IllegalStateException("Unable to read file stream"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inspectZipArchive(uri: Uri, maxEntries: Int = 500): Result<List<ZipEntryInfo>> = withContext(Dispatchers.IO) {
        try {
            val entries = mutableListOf<ZipEntryInfo>()
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null && entries.size < maxEntries) {
                        entries.add(
                            ZipEntryInfo(
                                name = entry.name,
                                sizeBytes = entry.size.coerceAtLeast(0L),
                                compressedBytes = entry.compressedSize.coerceAtLeast(0L),
                                isDirectory = entry.isDirectory
                            )
                        )
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Cannot open archive"))
            Result.success(entries.sortedWith(compareByDescending<ZipEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase() }))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openExternally(item: FileItem): Boolean {
        if (item.path?.contains("/sylde_vault") == true) return false
        return try {
            val shareUri = getShareableUriForItem(item)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(shareUri, item.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(Intent.createChooser(intent, "Open with").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun shareItems(items: List<FileItem>): Boolean {
        if (items.isEmpty()) return false
        if (items.any { it.path?.contains("/sylde_vault") == true }) return false
        return try {
            val uris = ArrayList(items.map { getShareableUriForItem(it) })
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = items.first().mimeType
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                val distinctTypes = items.map { it.mimeType.substringBefore("/") }.distinct()
                val mime = if (distinctTypes.size == 1) "${distinctTypes.first()}/*" else "*/*"
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = mime
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, "Share ${items.size} file(s)").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareItemsAsDocument(items: List<FileItem>): Boolean {
        if (items.isEmpty()) return false
        if (items.any { it.path?.contains("/sylde_vault") == true }) return false
        return try {
            val uris = ArrayList(items.map { getShareableUriForItem(it) })
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "application/octet-stream"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, "Share ${items.size} file(s) as Document").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (_: Exception) {
            false
        }
    }

    fun copyFiles(items: List<FileItem>): Boolean {
        if (items.isEmpty()) return false
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            val clip = android.content.ClipData.newUri(context.contentResolver, "SYLDE File", getShareableUriForItem(items.first()))
            clipboard?.setPrimaryClip(clip)
            true
        } catch (_: Exception) {
            false
        }
    }
}
