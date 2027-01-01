package com.example.data.installer

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

private const val TAG = "ApkFileSaver"
private const val PREFS_NAME = "slyde_apk_save_prefs"
private const val KEY_DEST_URI = "last_dest_uri"
private const val KEY_DEST_NAME = "last_dest_name"
private const val KEY_DEST_KIND = "last_dest_kind"
private const val KEY_DEST_SOURCE = "last_dest_source"
private const val KEY_REMEMBER = "remember_destination"
private const val STREAM_BUFFER_SIZE = 32 * 1024

enum class ApkDestinationKind {
    MEDIASTORE_DOWNLOADS,
    MEDIASTORE_DOCUMENTS,
    LOCAL_DIR,
    SAF_TREE
}

data class ApkSaveDestination(
    val uriString: String,
    val displayName: String,
    val kind: ApkDestinationKind,
    val sourceLabel: String
)

data class ApkDestinationStatus(
    val destination: ApkSaveDestination,
    val isAvailable: Boolean,
    val reason: String? = null
)

sealed class ApkSavePayload {
    data class ArchiveEntry(
        val sourceFile: File,
        val entryName: String,
        val textOverride: String? = null,
        val binaryOverride: ByteArray? = null
    ) : ApkSavePayload()

    data class LocalFile(val file: File) : ApkSavePayload()

    data class InMemoryText(
        val text: String,
        val charset: Charset = Charsets.UTF_8
    ) : ApkSavePayload()
}

data class ApkSaveRequest(
    val fileName: String,
    val payload: ApkSavePayload,
    val expectedSizeBytes: Long = -1L,
    val overwriteExisting: Boolean = false,
    val autoRenameOnConflict: Boolean = false
)

data class ApkSaveProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val currentFileName: String,
    val bytesWritten: Long,
    val totalBytes: Long,
    val fraction: Float
)

data class ApkSaveSummary(
    val savedCount: Int,
    val savedNames: List<String>,
    val failedItems: List<Pair<String, String>>,
    val destination: ApkSaveDestination,
    val cancelled: Boolean = false
) {
    val hasFailures: Boolean get() = failedItems.isNotEmpty()
}

object ApkSaveDestinationStore {

    fun isRememberEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_REMEMBER, true)
    }

    fun setRememberEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_REMEMBER, enabled).apply()
        if (!enabled) {
            clearRememberedDestination(context)
        }
    }

    fun loadRememberedDestination(context: Context): ApkSaveDestination? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_REMEMBER, true)) return null
        val uri = prefs.getString(KEY_DEST_URI, null)?.takeIf { it.isNotBlank() } ?: return null
        val name = prefs.getString(KEY_DEST_NAME, null)?.takeIf { it.isNotBlank() } ?: return null
        val kindName = prefs.getString(KEY_DEST_KIND, null) ?: return null
        val kind = runCatching { ApkDestinationKind.valueOf(kindName) }.getOrNull() ?: return null
        val source = prefs.getString(KEY_DEST_SOURCE, null).orEmpty().ifBlank { kindLabel(kind) }
        return ApkSaveDestination(
            uriString = uri,
            displayName = name,
            kind = kind,
            sourceLabel = source
        )
    }

    fun saveDestination(context: Context, destination: ApkSaveDestination) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_REMEMBER, true)) return
        prefs.edit()
            .putString(KEY_DEST_URI, destination.uriString)
            .putString(KEY_DEST_NAME, destination.displayName)
            .putString(KEY_DEST_KIND, destination.kind.name)
            .putString(KEY_DEST_SOURCE, destination.sourceLabel)
            .apply()
    }

    fun clearRememberedDestination(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DEST_URI)
            .remove(KEY_DEST_NAME)
            .remove(KEY_DEST_KIND)
            .remove(KEY_DEST_SOURCE)
            .apply()
    }

    fun kindLabel(kind: ApkDestinationKind): String = when (kind) {
        ApkDestinationKind.MEDIASTORE_DOWNLOADS -> "Downloads"
        ApkDestinationKind.MEDIASTORE_DOCUMENTS -> "Documents"
        ApkDestinationKind.LOCAL_DIR -> "Internal Storage"
        ApkDestinationKind.SAF_TREE -> "Selected Folder"
    }
}

object ApkFileSaver {

    private val activeSaveLock = AtomicBoolean(false)

    /**
     * Quick, zero-extra-permission destinations available across Android versions.
     * USB OTG and custom user folders are selected via Android SAF OpenDocumentTree.
     */
    fun getQuickDestinations(context: Context): List<ApkSaveDestination> {
        val list = mutableListOf<ApkSaveDestination>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            list += ApkSaveDestination(
                uriString = "mediastore://downloads/SYLDE",
                displayName = "Downloads/SYLDE",
                kind = ApkDestinationKind.MEDIASTORE_DOWNLOADS,
                sourceLabel = "Downloads"
            )
            list += ApkSaveDestination(
                uriString = "mediastore://documents/SYLDE",
                displayName = "Documents/SYLDE",
                kind = ApkDestinationKind.MEDIASTORE_DOCUMENTS,
                sourceLabel = "Documents"
            )
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "SYLDE"
            )
            @Suppress("DEPRECATION")
            val docsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                "SYLDE"
            )
            list += ApkSaveDestination(
                uriString = Uri.fromFile(downloadsDir).toString(),
                displayName = "Downloads/SYLDE",
                kind = ApkDestinationKind.LOCAL_DIR,
                sourceLabel = "Downloads"
            )
            list += ApkSaveDestination(
                uriString = Uri.fromFile(docsDir).toString(),
                displayName = "Documents/SYLDE",
                kind = ApkDestinationKind.LOCAL_DIR,
                sourceLabel = "Documents"
            )
        }

        val appBase = context.getExternalFilesDir(null) ?: context.filesDir
        val internalExportDir = File(appBase, "ExtractedApkEntries")
        list += ApkSaveDestination(
            uriString = Uri.fromFile(internalExportDir).toString(),
            displayName = "Internal / ExtractedApkEntries",
            kind = ApkDestinationKind.LOCAL_DIR,
            sourceLabel = "Internal Storage"
        )
        return list
    }

    fun fromSafTreeUri(context: Context, treeUri: Uri): ApkSaveDestination {
        val doc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
        val authority = treeUri.authority.orEmpty()
        val isUsbOrExternal = treeUri.toString().contains("primary", ignoreCase = true).not() &&
            authority.contains("externalstorage", ignoreCase = true)
        val rawName = doc?.name?.takeIf { it.isNotBlank() }
            ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?: "Selected Folder"
        val sourceLabel = when {
            isUsbOrExternal -> "USB / External Storage"
            rawName.equals("Download", ignoreCase = true) || rawName.equals("Downloads", ignoreCase = true) -> "Downloads"
            rawName.equals("Documents", ignoreCase = true) -> "Documents"
            else -> "Selected Folder"
        }
        return ApkSaveDestination(
            uriString = treeUri.toString(),
            displayName = rawName,
            kind = ApkDestinationKind.SAF_TREE,
            sourceLabel = sourceLabel
        )
    }

    fun takePersistableSafPermissions(context: Context, treeUri: Uri): Boolean {
        return runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            true
        }.getOrElse { err ->
            Log.w(TAG, "Could not persist SAF permission for $treeUri: ${err.message}")
            false
        }
    }

    fun checkDestinationStatus(
        context: Context,
        destination: ApkSaveDestination
    ): ApkDestinationStatus {
        return when (destination.kind) {
            ApkDestinationKind.MEDIASTORE_DOWNLOADS,
            ApkDestinationKind.MEDIASTORE_DOCUMENTS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val mounted = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED
                    ApkDestinationStatus(
                        destination = destination,
                        isAvailable = mounted,
                        reason = if (mounted) null else "Shared storage is currently unavailable."
                    )
                } else {
                    ApkDestinationStatus(destination, false, "Unavailable on this Android version.")
                }
            }
            ApkDestinationKind.LOCAL_DIR -> {
                val path = runCatching { Uri.parse(destination.uriString).path }.getOrNull()
                if (path.isNullOrBlank()) {
                    ApkDestinationStatus(destination, false, "Invalid local folder path.")
                } else {
                    val dir = File(path)
                    val ok = runCatching {
                        if (!dir.exists()) dir.mkdirs()
                        dir.isDirectory && dir.canWrite()
                    }.getOrDefault(false)
                    ApkDestinationStatus(
                        destination = destination,
                        isAvailable = ok,
                        reason = if (ok) null else "Folder is not writable or storage is unavailable."
                    )
                }
            }
            ApkDestinationKind.SAF_TREE -> {
                val uri = runCatching { Uri.parse(destination.uriString) }.getOrNull()
                    ?: return ApkDestinationStatus(destination, false, "Invalid folder URI.")
                val doc = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
                when {
                    doc == null -> ApkDestinationStatus(destination, false, "Folder cannot be opened. Please choose it again.")
                    !doc.exists() -> ApkDestinationStatus(destination, false, "Folder is unavailable or disconnected (e.g., USB OTG removed).")
                    !doc.isDirectory -> ApkDestinationStatus(destination, false, "Selected location is not a folder.")
                    !doc.canWrite() -> ApkDestinationStatus(destination, false, "Write permission was revoked. Please choose this folder again.")
                    else -> ApkDestinationStatus(destination, true, null)
                }
            }
        }
    }

    /**
     * Checks whether any requested filenames already exist in the destination folder.
     */
    suspend fun checkExistingConflicts(
        context: Context,
        destination: ApkSaveDestination,
        fileNames: List<String>
    ): List<String> = withContext(Dispatchers.IO) {
        val cleanNames = fileNames.map(::sanitizeFileName).distinct()
        if (cleanNames.isEmpty()) return@withContext emptyList()
        when (destination.kind) {
            ApkDestinationKind.LOCAL_DIR -> {
                val path = Uri.parse(destination.uriString).path ?: return@withContext emptyList()
                val dir = File(path)
                if (!dir.isDirectory) return@withContext emptyList()
                cleanNames.filter { File(dir, it).exists() }
            }
            ApkDestinationKind.SAF_TREE -> {
                val uri = runCatching { Uri.parse(destination.uriString) }.getOrNull() ?: return@withContext emptyList()
                val dir = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull() ?: return@withContext emptyList()
                if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
                val existing = runCatching {
                    dir.listFiles().mapNotNull { it.name }.toSet()
                }.getOrDefault(emptySet())
                cleanNames.filter { it in existing }
            }
            ApkDestinationKind.MEDIASTORE_DOWNLOADS,
            ApkDestinationKind.MEDIASTORE_DOCUMENTS -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext emptyList()
                val collection = mediaStoreCollection(destination.kind)
                val relPath = mediaStoreRelativePath(destination.kind)
                val existing = mutableSetOf<String>()
                runCatching {
                    context.contentResolver.query(
                        collection,
                        arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                        "${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                        arrayOf(relPath, relPath.trimEnd('/')),
                        null
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            cursor.getString(0)?.let { existing += it }
                        }
                    }
                }
                cleanNames.filter { it in existing }
            }
        }
    }

    /**
     * Preserves original name & extension cleanly (removes unsafe path separators only).
     */
    fun sanitizeFileName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace("\u0000", "")
            .replace(Regex("[:*?\"<>|]"), "_")
            .trim()
        return base.ifBlank { "file.bin" }
    }

    /**
     * Builds a non-destructive copy filename for modified entries (e.g. config.json -> config_modified.json).
     */
    fun buildModifiedFileName(originalEntryName: String): String {
        val clean = sanitizeFileName(originalEntryName)
        val dot = clean.lastIndexOf('.')
        return if (dot > 0) {
            "${clean.substring(0, dot)}_modified${clean.substring(dot)}"
        } else {
            "${clean}_modified"
        }
    }

    /**
     * Generates a unique name without changing extension (e.g. file.png -> file (1).png).
     */
    fun generateUniqueFileName(desiredName: String, existingNames: Set<String>): String {
        val clean = sanitizeFileName(desiredName)
        if (clean !in existingNames) return clean
        val dot = clean.lastIndexOf('.')
        val stem = if (dot > 0) clean.substring(0, dot) else clean
        val ext = if (dot > 0) clean.substring(dot) else ""
        var counter = 1
        while (counter < 10_000) {
            val candidate = "$stem ($counter)$ext"
            if (candidate !in existingNames) return candidate
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    fun exactMimeTypeFor(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext == "apk") return "application/vnd.android.package-archive"
        if (ext == "json") return "application/json"
        if (ext == "xml") return "application/xml"
        if (ext == "svg") return "image/svg+xml"
        if (ext == "txt" || ext == "log" || ext == "smali" || ext == "pro" || ext == "mf" || ext == "sf") {
            return "text/plain"
        }
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /**
     * Saves one or more requests to [destination] with duplicate-save protection, cancellation support,
     * raw byte preservation, real error reporting, and atomic/pending cleanup on failure.
     */
    suspend fun saveRequestsToDestination(
        context: Context,
        destination: ApkSaveDestination,
        requests: List<ApkSaveRequest>,
        onProgress: (ApkSaveProgress) -> Unit = {}
    ): Result<ApkSaveSummary> = withContext(Dispatchers.IO) {
        if (!activeSaveLock.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("A save operation is already in progress."))
        }
        try {
            if (requests.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No files selected to save."))
            }

            val status = checkDestinationStatus(context, destination)
            if (!status.isAvailable) {
                return@withContext Result.failure(IOException(status.reason ?: "Destination folder is unavailable."))
            }

            // Space check for local/MediaStore destinations when size is known
            val totalExpected = requests.sumOf { it.expectedSizeBytes.coerceAtLeast(0L) }
            if (totalExpected > 0L && destination.kind != ApkDestinationKind.SAF_TREE) {
                val avail = availableBytesFor(context, destination)
                if (avail in 1 until totalExpected) {
                    return@withContext Result.failure(
                        IOException("Insufficient storage space (${avail / 1024} KB free, ${totalExpected / 1024} KB required).")
                    )
                }
            }

            val savedNames = mutableListOf<String>()
            val failedItems = mutableListOf<Pair<String, String>>()
            val reservedNames = mutableSetOf<String>()
            var totalBytesWritten = 0L

            for ((index, req) in requests.withIndex()) {
                currentCoroutineContext().ensureActive()
                val desiredName = sanitizeFileName(req.fileName)
                val progressBase = index.toFloat() / requests.size.toFloat()
                onProgress(
                    ApkSaveProgress(
                        currentIndex = index + 1,
                        totalCount = requests.size,
                        currentFileName = desiredName,
                        bytesWritten = totalBytesWritten,
                        totalBytes = totalExpected,
                        fraction = progressBase.coerceIn(0f, 0.99f)
                    )
                )

                val itemResult = runCatching {
                    val finalName = writeSingleToDestination(
                        context = context,
                        destination = destination,
                        request = req.copy(fileName = desiredName),
                        reservedNames = reservedNames,
                        onBytes = { writtenInItem ->
                            val frac = if (totalExpected > 0L) {
                                ((totalBytesWritten + writtenInItem).toFloat() / totalExpected.toFloat()).coerceIn(0f, 0.99f)
                            } else {
                                ((index + 0.5f) / requests.size.toFloat()).coerceIn(0f, 0.99f)
                            }
                            onProgress(
                                ApkSaveProgress(
                                    currentIndex = index + 1,
                                    totalCount = requests.size,
                                    currentFileName = desiredName,
                                    bytesWritten = totalBytesWritten + writtenInItem,
                                    totalBytes = totalExpected,
                                    fraction = frac
                                )
                            )
                        }
                    )
                    finalName
                }

                itemResult.onSuccess { (finalName, bytes) ->
                    reservedNames += finalName
                    savedNames += finalName
                    totalBytesWritten += bytes
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    val msg = friendlySaveError(err)
                    Log.e(TAG, "Failed saving '$desiredName' to ${destination.displayName}", err)
                    failedItems += desiredName to msg
                }
            }

            onProgress(
                ApkSaveProgress(
                    currentIndex = requests.size,
                    totalCount = requests.size,
                    currentFileName = savedNames.lastOrNull() ?: "",
                    bytesWritten = totalBytesWritten,
                    totalBytes = maxOf(totalExpected, totalBytesWritten),
                    fraction = 1f
                )
            )

            if (savedNames.isNotEmpty()) {
                ApkSaveDestinationStore.saveDestination(context, destination)
            }

            Result.success(
                ApkSaveSummary(
                    savedCount = savedNames.size,
                    savedNames = savedNames,
                    failedItems = failedItems,
                    destination = destination,
                    cancelled = false
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            activeSaveLock.set(false)
        }
    }

    /**
     * Saves a single request directly to a SAF CreateDocument URI (Save As… flow).
     */
    suspend fun saveRequestToUri(
        context: Context,
        destUri: Uri,
        request: ApkSaveRequest,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!activeSaveLock.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("A save operation is already in progress."))
        }
        try {
            val out = context.contentResolver.openOutputStream(destUri, "wt")
                ?: context.contentResolver.openOutputStream(destUri)
                ?: throw IOException("Destination refused output stream.")
            val bytes = out.use { os ->
                streamPayload(request.payload, os, request.expectedSizeBytes, onProgress)
            }
            Result.success(bytes)
        } catch (ce: CancellationException) {
            runCatching { DocumentFile.fromSingleUri(context, destUri)?.delete() }
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Save As failed for '${request.fileName}' to $destUri", t)
            Result.failure(IOException(friendlySaveError(t), t))
        } finally {
            activeSaveLock.set(false)
        }
    }

    private suspend fun writeSingleToDestination(
        context: Context,
        destination: ApkSaveDestination,
        request: ApkSaveRequest,
        reservedNames: Set<String>,
        onBytes: (Long) -> Unit
    ): Pair<String, Long> {
        return when (destination.kind) {
            ApkDestinationKind.LOCAL_DIR -> {
                val path = Uri.parse(destination.uriString).path
                    ?: throw IOException("Invalid destination folder path.")
                val dir = File(path).apply { if (!exists()) mkdirs() }
                if (!dir.isDirectory || !dir.canWrite()) {
                    throw IOException("Destination folder is not writable.")
                }
                val existing = dir.list()?.toSet().orEmpty() + reservedNames
                val targetName = resolveTargetName(request, existing)
                val targetFile = File(dir, targetName)
                val tempFile = File(dir, ".tmp_${UUID.randomUUID()}_$targetName")
                try {
                    val bytes = FileOutputStream(tempFile).use { fos ->
                        streamPayload(request.payload, fos, request.expectedSizeBytes) { w, _ -> onBytes(w) }
                    }
                    if (request.overwriteExisting && targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = request.overwriteExisting)
                        tempFile.delete()
                    }
                    targetName to bytes
                } catch (e: Throwable) {
                    runCatching { tempFile.delete() }
                    throw e
                }
            }

            ApkDestinationKind.SAF_TREE -> {
                val treeUri = Uri.parse(destination.uriString)
                val dir = DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw IOException("Folder is unavailable. Please select it again.")
                if (!dir.exists() || !dir.isDirectory || !dir.canWrite()) {
                    throw IOException("Write permission revoked or storage disconnected.")
                }
                val existingDocs = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
                val existingMap = existingDocs.mapNotNull { doc -> doc.name?.let { it to doc } }.toMap()
                val existingNames = existingMap.keys + reservedNames
                val targetName = resolveTargetName(request, existingNames)

                if (request.overwriteExisting) {
                    existingMap[targetName]?.let { oldDoc ->
                        val deleted = runCatching { oldDoc.delete() }.getOrDefault(false)
                        if (!deleted) {
                            throw IOException("Could not replace existing file '$targetName'.")
                        }
                    }
                }

                val mime = exactMimeTypeFor(targetName)
                val created = dir.createFile(mime, targetName)
                    ?: dir.createFile("application/octet-stream", targetName)
                    ?: throw IOException("Could not create '$targetName' in ${destination.displayName}.")

                try {
                    val out = context.contentResolver.openOutputStream(created.uri, "wt")
                        ?: context.contentResolver.openOutputStream(created.uri)
                        ?: throw IOException("Destination refused output stream for '$targetName'.")
                    val bytes = out.use { os ->
                        streamPayload(request.payload, os, request.expectedSizeBytes) { w, _ -> onBytes(w) }
                    }
                    (created.name ?: targetName) to bytes
                } catch (e: Throwable) {
                    runCatching { created.delete() }
                    throw e
                }
            }

            ApkDestinationKind.MEDIASTORE_DOWNLOADS,
            ApkDestinationKind.MEDIASTORE_DOCUMENTS -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    throw IOException("MediaStore saving requires Android 10 or newer.")
                }
                val collection = mediaStoreCollection(destination.kind)
                val relPath = mediaStoreRelativePath(destination.kind)
                val existingEntries = queryMediaStoreEntries(context, collection, relPath)
                val existingNames = existingEntries.keys + reservedNames
                val targetName = resolveTargetName(request, existingNames)

                if (request.overwriteExisting) {
                    existingEntries[targetName]?.let { oldUri ->
                        runCatching { context.contentResolver.delete(oldUri, null, null) }
                    }
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, targetName)
                    put(MediaStore.MediaColumns.MIME_TYPE, exactMimeTypeFor(targetName))
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val inserted = context.contentResolver.insert(collection, values)
                    ?: throw IOException("Could not create '$targetName' in ${destination.displayName}.")
                try {
                    val out = context.contentResolver.openOutputStream(inserted, "wt")
                        ?: context.contentResolver.openOutputStream(inserted)
                        ?: throw IOException("MediaStore refused output stream for '$targetName'.")
                    val bytes = out.use { os ->
                        streamPayload(request.payload, os, request.expectedSizeBytes) { w, _ -> onBytes(w) }
                    }
                    val finishValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    context.contentResolver.update(inserted, finishValues, null, null)
                    targetName to bytes
                } catch (e: Throwable) {
                    runCatching { context.contentResolver.delete(inserted, null, null) }
                    throw e
                }
            }
        }
    }

    private fun resolveTargetName(request: ApkSaveRequest, existingNames: Set<String>): String {
        val clean = sanitizeFileName(request.fileName)
        return when {
            request.overwriteExisting -> clean
            request.autoRenameOnConflict -> generateUniqueFileName(clean, existingNames)
            clean in existingNames -> throw IOException("'$clean' already exists in destination folder.")
            else -> clean
        }
    }

    private suspend fun streamPayload(
        payload: ApkSavePayload,
        output: OutputStream,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit
    ): Long {
        return when (payload) {
            is ApkSavePayload.LocalFile -> {
                if (!payload.file.isFile || !payload.file.canRead()) {
                    throw IOException("Source file '${payload.file.name}' is not accessible.")
                }
                FileInputStream(payload.file).use { inp ->
                    copyStreamCancelable(inp, output, payload.file.length(), onProgress)
                }
            }
            is ApkSavePayload.InMemoryText -> {
                val bytes = payload.text.toByteArray(payload.charset)
                ByteArrayInputStream(bytes).use { inp ->
                    copyStreamCancelable(inp, output, bytes.size.toLong(), onProgress)
                }
            }
            is ApkSavePayload.ArchiveEntry -> {
                when {
                    payload.textOverride != null -> {
                        val bytes = payload.textOverride.toByteArray(Charsets.UTF_8)
                        ByteArrayInputStream(bytes).use { inp ->
                            copyStreamCancelable(inp, output, bytes.size.toLong(), onProgress)
                        }
                    }
                    payload.binaryOverride != null -> {
                        ByteArrayInputStream(payload.binaryOverride).use { inp ->
                            copyStreamCancelable(inp, output, payload.binaryOverride.size.toLong(), onProgress)
                        }
                    }
                    else -> {
                        ZipFile(payload.sourceFile).use { zip ->
                            val entry = zip.getEntry(payload.entryName)
                                ?: throw IOException("Entry '${payload.entryName}' not found in APK.")
                            if (entry.isDirectory) {
                                throw IOException("Cannot save a directory entry as a file.")
                            }
                            val size = if (entry.size >= 0L) entry.size else expectedSize
                            zip.getInputStream(entry).use { inp ->
                                copyStreamCancelable(inp, output, size, onProgress)
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun copyStreamCancelable(
        input: InputStream,
        output: OutputStream,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit
    ): Long {
        val buf = ByteArray(STREAM_BUFFER_SIZE)
        var written = 0L
        var lastReport = 0L
        var read = input.read(buf)
        while (read >= 0) {
            currentCoroutineContext().ensureActive()
            if (read > 0) {
                output.write(buf, 0, read)
                written += read
                if (written - lastReport >= 64 * 1024L || (totalBytes > 0 && written >= totalBytes)) {
                    lastReport = written
                    onProgress(written, totalBytes)
                }
            }
            read = input.read(buf)
        }
        output.flush()
        onProgress(written, maxOf(totalBytes, written))
        return written
    }

    private fun mediaStoreCollection(kind: ApkDestinationKind): Uri {
        return if (kind == ApkDestinationKind.MEDIASTORE_DOWNLOADS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Files.getContentUri("external")
        }
    }

    private fun mediaStoreRelativePath(kind: ApkDestinationKind): String {
        return if (kind == ApkDestinationKind.MEDIASTORE_DOWNLOADS) {
            "${Environment.DIRECTORY_DOWNLOADS}/SYLDE/"
        } else {
            "${Environment.DIRECTORY_DOCUMENTS}/SYLDE/"
        }
    }

    private fun queryMediaStoreEntries(
        context: Context,
        collection: Uri,
        relPath: String
    ): Map<String, Uri> {
        val out = mutableMapOf<String, Uri>()
        runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(relPath, relPath.trimEnd('/')),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val name = cursor.getString(1) ?: continue
                    out[name] = Uri.withAppendedPath(collection, id.toString())
                }
            }
        }
        return out
    }

    private fun availableBytesFor(context: Context, destination: ApkSaveDestination): Long {
        return runCatching {
            val path = when (destination.kind) {
                ApkDestinationKind.LOCAL_DIR -> Uri.parse(destination.uriString).path
                ApkDestinationKind.MEDIASTORE_DOWNLOADS,
                ApkDestinationKind.MEDIASTORE_DOCUMENTS -> {
                    (context.getExternalFilesDir(null) ?: context.filesDir).absolutePath
                }
                ApkDestinationKind.SAF_TREE -> null
            } ?: return -1L
            StatFs(path).availableBytes
        }.getOrDefault(-1L)
    }

    private fun friendlySaveError(err: Throwable): String {
        val raw = err.message.orEmpty()
        return when {
            err is SecurityException -> "Storage permission denied or revoked. Choose the destination folder again."
            raw.contains("ENOSPC", ignoreCase = true) || raw.contains("No space", ignoreCase = true) ->
                "Insufficient storage space at the selected destination."
            raw.contains("Read-only", ignoreCase = true) ->
                "Selected destination is read-only."
            raw.isNotBlank() -> raw
            else -> "Failed to save file (${err.javaClass.simpleName})."
        }
    }
}
