package com.example.receiver

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.ExifInterface
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Parcelable
import android.provider.OpenableColumns
import com.example.model.DetectedFileType
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.FileTypeDetector
import com.example.model.UniversalViewerKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.Locale

enum class IncomingErrorKind {
    NONE,
    NO_URI,
    UNSUPPORTED_SCHEME,
    BLOCKED_PRIVATE_PATH,
    PERMISSION_REVOKED,
    UNAVAILABLE_PROVIDER,
    EMPTY_OR_CORRUPT
}

data class IncomingExtendedMetadata(
    val resolution: String? = null,
    val orientationLabel: String? = null,
    val colorProfile: String? = null,
    val cameraInfo: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val frameRateLabel: String? = null,
    val codecCompatibilityWarning: String? = null,
    val isApkArchive: Boolean = false,
    val extraPairs: Map<String, String> = emptyMap()
)

data class IncomingResolvedEntry(
    val index: Int,
    val uri: Uri,
    val item: FileItem,
    val detected: DetectedFileType,
    val errorKind: IncomingErrorKind = IncomingErrorKind.NONE,
    val errorMessage: String? = null,
    val livePhotoVideoUri: Uri? = null,
    val livePhotoVideoName: String? = null,
    val livePhotoStillUri: Uri? = null,
    val extendedMetadata: IncomingExtendedMetadata? = null,
    val isMetadataLoaded: Boolean = false
) {
    val isReadable: Boolean get() = errorKind == IncomingErrorKind.NONE
    val isApkPackage: Boolean
        get() = detected.formatLabel == "APK" ||
            item.extension.equals("apk", ignoreCase = true) ||
            detected.detectedMimeType == "application/vnd.android.package-archive"
}

object IncomingFileResolver {

    const val EXTRA_OPEN_FROM_INCOMING = "com.example.receiver.EXTRA_OPEN_FROM_INCOMING"
    const val EXTRA_INCOMING_URIS = "com.example.receiver.EXTRA_INCOMING_URIS"
    const val EXTRA_INCOMING_ACTIVE_INDEX = "com.example.receiver.EXTRA_INCOMING_ACTIVE_INDEX"
    private const val HEADER_READ_BYTES = 4096

    fun extractIncomingUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val ordered = LinkedHashSet<Uri>()

        // Explicit multi-URI extra used for internal "Open in SLYDE" handoff
        getParcelableUriListExtra(intent, EXTRA_INCOMING_URIS).forEach { ordered.add(it) }

        when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { ordered.add(it) }
                collectClipDataUris(intent.clipData, ordered)
            }
            Intent.ACTION_SEND -> {
                getParcelableUriExtra(intent, Intent.EXTRA_STREAM)?.let { ordered.add(it) }
                collectClipDataUris(intent.clipData, ordered)
                if (ordered.isEmpty()) {
                    intent.data?.let { ordered.add(it) }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                getParcelableUriListExtra(intent, Intent.EXTRA_STREAM).forEach { ordered.add(it) }
                collectClipDataUris(intent.clipData, ordered)
            }
            else -> {
                intent.data?.let { ordered.add(it) }
                getParcelableUriExtra(intent, Intent.EXTRA_STREAM)?.let { ordered.add(it) }
                collectClipDataUris(intent.clipData, ordered)
            }
        }
        return ordered.toList()
    }

    private fun collectClipDataUris(clipData: ClipData?, out: MutableSet<Uri>) {
        if (clipData == null) return
        for (i in 0 until clipData.itemCount) {
            clipData.getItemAt(i)?.uri?.let { out.add(it) }
        }
    }

    private fun getParcelableUriExtra(intent: Intent, key: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<Parcelable>(key) as? Uri
        }
    }

    private fun getParcelableUriListExtra(intent: Intent, key: String): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(key).orEmpty()
        }
    }

    fun takePersistablePermissionIfOffered(
        contentResolver: ContentResolver,
        uri: Uri,
        intentFlags: Int
    ) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return
        val hasPersistFlag = (intentFlags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0
        if (!hasPersistFlag) return
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun isBlockedInternalUri(context: Context, uri: Uri): Boolean {
        val rawStr = uri.toString().lowercase(Locale.ROOT)
        val decodedPath = runCatching { Uri.decode(uri.path ?: "") }.getOrDefault("").lowercase(Locale.ROOT)
        if (rawStr.contains("sylde_vault") || decodedPath.contains("sylde_vault")) {
            return true
        }
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val filePath = uri.path ?: return true
            val canonical = runCatching { File(filePath).canonicalPath }.getOrDefault(filePath)
            val appFiles = runCatching { context.filesDir.canonicalPath }.getOrNull()
            val appCache = runCatching { context.cacheDir.canonicalPath }.getOrNull()
            val archivePreviewDir = runCatching { File(context.cacheDir, "archive_preview").canonicalPath }.getOrNull()
            if (appFiles != null && canonical.startsWith(appFiles)) return true
            if (appCache != null && canonical.startsWith(appCache)) {
                val allowedArchivePreview = archivePreviewDir != null && canonical.startsWith(archivePreviewDir)
                if (!allowedArchivePreview) return true
            }
        }
        // Block external intents targeting our own FileProvider if they reference private vault/db/files
        if (uri.authority == "${context.packageName}.fileprovider" && decodedPath.contains("/vault")) {
            return true
        }
        return false
    }

    fun sanitizeUntrustedFileName(rawName: String?, fallbackIndex: Int = 0): String {
        val fallback = if (fallbackIndex > 0) "shared_file_${fallbackIndex + 1}" else "shared_file"
        if (rawName.isNullOrBlank()) return fallback
        val normalized = rawName
            .replace('\u0000', '_')
            .replace('\\', '/')
            .substringAfterLast('/')
            .trim()
        val cleaned = buildString(normalized.length) {
            for (ch in normalized) {
                when {
                    ch.code < 0x20 || ch.code == 0x7F -> Unit
                    ch == '/' || ch == '\\' || ch == ':' || ch == '*' || ch == '?' || ch == '"' || ch == '<' || ch == '>' || ch == '|' -> append('_')
                    else -> append(ch)
                }
            }
        }.replace("..", "_").trim().trimStart('.')
        if (cleaned.isBlank() || cleaned.all { it == '.' || it == '_' || it == ' ' }) return fallback
        return if (cleaned.length <= 180) {
            cleaned
        } else {
            val dot = cleaned.lastIndexOf('.')
            if (dot in 1 until cleaned.length - 1) {
                val ext = cleaned.substring(dot).take(16)
                cleaned.substring(0, 180 - ext.length) + ext
            } else {
                cleaned.take(180)
            }
        }
    }

    suspend fun resolveAll(context: Context, intent: Intent?): List<IncomingResolvedEntry> =
        withContext(Dispatchers.IO) {
            val uris = extractIncomingUris(intent)
            if (uris.isEmpty()) return@withContext emptyList()
            val flags = intent?.flags ?: 0
            val fallbackMime = intent?.type
            val resolved = uris.mapIndexed { idx, uri ->
                takePersistablePermissionIfOffered(context.contentResolver, uri, flags)
                resolveSingleUri(context, uri, idx, fallbackMime)
            }
            pairLivePhotos(resolved)
        }

    suspend fun resolveSingleUri(
        context: Context,
        uri: Uri,
        index: Int,
        fallbackMime: String? = null
    ): IncomingResolvedEntry = withContext(Dispatchers.IO) {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != ContentResolver.SCHEME_CONTENT && scheme != ContentResolver.SCHEME_FILE) {
            val placeholder = createPlaceholderItem(uri, sanitizeUntrustedFileName(uri.lastPathSegment, index), fallbackMime)
            return@withContext IncomingResolvedEntry(
                index = index,
                uri = uri,
                item = placeholder,
                detected = FileTypeDetector.detectFromBytes(placeholder.name, fallbackMime, ByteArray(0)),
                errorKind = IncomingErrorKind.UNSUPPORTED_SCHEME,
                errorMessage = "Unsupported URI scheme (${scheme ?: "unknown"}). Only local content and file URIs are supported."
            )
        }

        if (isBlockedInternalUri(context, uri)) {
            val placeholder = createPlaceholderItem(uri, "protected_file", fallbackMime)
            return@withContext IncomingResolvedEntry(
                index = index,
                uri = uri,
                item = placeholder,
                detected = FileTypeDetector.detectFromBytes(placeholder.name, fallbackMime, ByteArray(0)),
                errorKind = IncomingErrorKind.BLOCKED_PRIVATE_PATH,
                errorMessage = "Access to internal protected storage paths is blocked."
            )
        }

        val resolver = context.contentResolver
        var rawDisplayName: String? = null
        var sizeBytes = 0L
        var lastModified = System.currentTimeMillis()
        var resolverMime: String? = null
        var querySecurityFailure = false

        if (scheme == ContentResolver.SCHEME_FILE) {
            val file = uri.path?.let { File(it) }
            if (file == null || !file.exists()) {
                val item = createPlaceholderItem(uri, sanitizeUntrustedFileName(uri.lastPathSegment, index), fallbackMime)
                return@withContext IncomingResolvedEntry(
                    index = index,
                    uri = uri,
                    item = item,
                    detected = FileTypeDetector.detectFromBytes(item.name, fallbackMime, ByteArray(0)),
                    errorKind = IncomingErrorKind.UNAVAILABLE_PROVIDER,
                    errorMessage = "The file no longer exists or cannot be located."
                )
            }
            if (!file.canRead()) {
                val item = createPlaceholderItem(uri, sanitizeUntrustedFileName(file.name, index), fallbackMime)
                return@withContext IncomingResolvedEntry(
                    index = index,
                    uri = uri,
                    item = item,
                    detected = FileTypeDetector.detectFromBytes(item.name, fallbackMime, ByteArray(0)),
                    errorKind = IncomingErrorKind.PERMISSION_REVOKED,
                    errorMessage = "Read permission denied for this file."
                )
            }
            rawDisplayName = file.name
            sizeBytes = file.length().coerceAtLeast(0L)
            lastModified = file.lastModified().takeIf { it > 0L } ?: lastModified
        } else {
            runCatching {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nIdx >= 0 && !cursor.isNull(nIdx)) rawDisplayName = cursor.getString(nIdx)
                        if (sIdx >= 0 && !cursor.isNull(sIdx)) sizeBytes = cursor.getLong(sIdx).coerceAtLeast(0L)
                    }
                }
            }.onFailure { err ->
                if (err is SecurityException) querySecurityFailure = true
            }
            resolverMime = runCatching { resolver.getType(uri) }.getOrNull()
        }

        val safeName = sanitizeUntrustedFileName(
            rawName = rawDisplayName ?: uri.lastPathSegment,
            fallbackIndex = index
        )

        var readErrorKind = if (querySecurityFailure) IncomingErrorKind.PERMISSION_REVOKED else IncomingErrorKind.NONE
        var readErrorMessage: String? = null
        var headerBytes = ByteArray(0)

        try {
            val stream = resolver.openInputStream(uri)
            if (stream == null) {
                readErrorKind = IncomingErrorKind.UNAVAILABLE_PROVIDER
                readErrorMessage = "The source app did not provide a readable file stream."
            } else {
                stream.use { input ->
                    val buf = ByteArray(HEADER_READ_BYTES)
                    var total = 0
                    while (total < buf.size) {
                        val r = input.read(buf, total, buf.size - total)
                        if (r <= 0) break
                        total += r
                    }
                    headerBytes = buf.copyOf(total)
                    readErrorKind = IncomingErrorKind.NONE
                }
            }
        } catch (se: SecurityException) {
            readErrorKind = IncomingErrorKind.PERMISSION_REVOKED
            readErrorMessage = se.message?.takeIf { it.isNotBlank() }
                ?: "Permission to read this shared file was revoked or expired."
        } catch (fnf: FileNotFoundException) {
            readErrorKind = IncomingErrorKind.UNAVAILABLE_PROVIDER
            readErrorMessage = fnf.message?.takeIf { it.isNotBlank() }
                ?: "This shared file is no longer available from its source provider."
        } catch (e: Exception) {
            readErrorKind = IncomingErrorKind.UNAVAILABLE_PROVIDER
            readErrorMessage = e.message?.takeIf { it.isNotBlank() }
                ?: "Unable to read shared file."
        }

        if (readErrorKind == IncomingErrorKind.NONE && headerBytes.isEmpty() && sizeBytes == 0L) {
            readErrorKind = IncomingErrorKind.EMPTY_OR_CORRUPT
            readErrorMessage = "This file is 0 bytes or empty."
        }

        val declaredOrFallbackMime = resolverMime ?: fallbackMime
        val detected = if (readErrorKind == IncomingErrorKind.NONE) {
            FileTypeDetector.detectFromBytes(
                fileName = safeName,
                declaredMime = declaredOrFallbackMime,
                headerBytes = headerBytes,
                zipInspectionProvider = {
                    runCatching { resolver.openInputStream(uri) }.getOrNull()
                }
            )
        } else {
            FileTypeDetector.detectFromBytes(
                fileName = safeName,
                declaredMime = declaredOrFallbackMime,
                headerBytes = ByteArray(0),
                zipInspectionProvider = null
            )
        }

        val finalExt = FileFormatUtils.extractExtension(safeName).ifEmpty {
            detected.formatLabel.lowercase(Locale.ROOT).takeIf { it != "unknown" && it != "empty" } ?: ""
        }
        val finalName = if (FileFormatUtils.extractExtension(safeName).isEmpty() && finalExt.isNotEmpty() && readErrorKind == IncomingErrorKind.NONE) {
            // Keep extensionless name readable while letting FileItem.extension carry detected format
            safeName
        } else {
            safeName
        }

        val finalCategory = if (detected.category != FileCategory.OTHER) {
            detected.category
        } else {
            FileFormatUtils.categorize(finalName, detected.detectedMimeType, isDirectory = false)
        }

        val fileItem = FileItem(
            id = uri.toString(),
            name = finalName,
            uri = uri,
            path = if (scheme == ContentResolver.SCHEME_FILE) uri.path else null,
            sizeBytes = if (sizeBytes > 0L) sizeBytes else headerBytes.size.toLong(),
            lastModifiedMillis = lastModified,
            mimeType = detected.detectedMimeType,
            extension = finalExt,
            category = finalCategory,
            source = if (scheme == ContentResolver.SCHEME_FILE) FileSource.LOCAL_FILE else FileSource.SAF_DOCUMENT
        )

        val effectiveErrorKind = if (readErrorKind == IncomingErrorKind.NONE && detected.viewerKind == UniversalViewerKind.CORRUPT_OR_EMPTY) {
            IncomingErrorKind.EMPTY_OR_CORRUPT
        } else {
            readErrorKind
        }
        val effectiveErrorMsg = readErrorMessage ?: if (effectiveErrorKind == IncomingErrorKind.EMPTY_OR_CORRUPT) {
            detected.compatibilityNote ?: "File appears empty or corrupted."
        } else null

        IncomingResolvedEntry(
            index = index,
            uri = uri,
            item = fileItem,
            detected = detected,
            errorKind = effectiveErrorKind,
            errorMessage = effectiveErrorMsg
        )
    }

    fun pairLivePhotos(entries: List<IncomingResolvedEntry>): List<IncomingResolvedEntry> {
        if (entries.size < 2) return entries
        val stemToVideo = mutableMapOf<String, IncomingResolvedEntry>()
        val stemToImage = mutableMapOf<String, IncomingResolvedEntry>()

        for (entry in entries) {
            if (!entry.isReadable) continue
            val stem = entry.item.name.substringBeforeLast('.').lowercase(Locale.ROOT)
            if (stem.isBlank()) continue
            when (entry.detected.viewerKind) {
                UniversalViewerKind.IMAGE -> stemToImage.putIfAbsent(stem, entry)
                UniversalViewerKind.VIDEO -> {
                    val isLikelyMotion = entry.detected.formatLabel in setOf("MOV", "MP4") ||
                        entry.item.extension.lowercase(Locale.ROOT) in setOf("mov", "mp4")
                    if (isLikelyMotion && (entry.item.durationMillis <= 8_000L || entry.item.durationMillis == 0L)) {
                        stemToVideo.putIfAbsent(stem, entry)
                    }
                }
                else -> Unit
            }
        }

        if (stemToImage.isEmpty() || stemToVideo.isEmpty()) return entries

        return entries.map { entry ->
            val stem = entry.item.name.substringBeforeLast('.').lowercase(Locale.ROOT)
            val companionVideo = stemToVideo[stem]
            val companionImage = stemToImage[stem]
            when {
                entry.detected.viewerKind == UniversalViewerKind.IMAGE && companionVideo != null ->
                    entry.copy(
                        livePhotoVideoUri = companionVideo.uri,
                        livePhotoVideoName = companionVideo.item.name
                    )
                entry.detected.viewerKind == UniversalViewerKind.VIDEO && companionImage != null ->
                    entry.copy(livePhotoStillUri = companionImage.uri)
                else -> entry
            }
        }
    }

    suspend fun loadExtendedMetadataAsync(
        context: Context,
        entry: IncomingResolvedEntry
    ): IncomingExtendedMetadata = withContext(Dispatchers.IO) {
        if (!entry.isReadable) return@withContext IncomingExtendedMetadata()

        val extras = linkedMapOf<String, String>()
        extras["Detected Format"] = buildString {
            append(entry.detected.formatLabel)
            append(if (entry.detected.detectedBySignature) " (verified by header)" else " (by extension/MIME)")
        }
        if (entry.detected.extensionMismatch) {
            extras["Extension Warning"] = "Named .${entry.detected.declaredExtension} but file signature is ${entry.detected.formatLabel}"
        }
        if (entry.livePhotoVideoUri != null) {
            extras["Live Photo Motion"] = entry.livePhotoVideoName ?: "Companion MOV clip attached"
        }

        return@withContext when (entry.detected.viewerKind) {
            UniversalViewerKind.IMAGE -> extractImageMetadata(context, entry, extras)
            UniversalViewerKind.VIDEO -> extractVideoMetadata(context, entry, extras)
            UniversalViewerKind.ARCHIVE_BROWSEABLE -> {
                if (entry.isApkPackage) {
                    extras["Package Safety"] = "Inspected read-only. APK installation is never started automatically."
                }
                IncomingExtendedMetadata(isApkArchive = entry.isApkPackage, extraPairs = extras)
            }
            else -> IncomingExtendedMetadata(extraPairs = extras)
        }
    }

    private fun extractImageMetadata(
        context: Context,
        entry: IncomingResolvedEntry,
        extras: LinkedHashMap<String, String>
    ): IncomingExtendedMetadata {
        var resolution: String? = null
        var orientationLabel: String? = null
        var colorProfile: String? = null
        var cameraInfo: String? = null

        runCatching {
            context.contentResolver.openInputStream(entry.uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val w = exif.getAttributeInt(ExifInterface.TAG_PIXEL_X_DIMENSION, 0)
                    .takeIf { it > 0 } ?: exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                val h = exif.getAttributeInt(ExifInterface.TAG_PIXEL_Y_DIMENSION, 0)
                    .takeIf { it > 0 } ?: exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                if (w > 0 && h > 0) {
                    resolution = "${w}x${h}"
                    extras["Dimensions"] = "$w × $h px"
                }

                val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)
                orientationLabel = when (orientation) {
                    ExifInterface.ORIENTATION_NORMAL -> "Normal (0°)"
                    ExifInterface.ORIENTATION_ROTATE_90 -> "Rotated 90° CW"
                    ExifInterface.ORIENTATION_ROTATE_180 -> "Rotated 180°"
                    ExifInterface.ORIENTATION_ROTATE_270 -> "Rotated 270° CW"
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> "Mirrored Horizontal"
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> "Mirrored Vertical"
                    else -> null
                }
                orientationLabel?.let { extras["EXIF Orientation"] = it }

                val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                val cam = listOf(make, model).filter { it.isNotBlank() }.distinct().joinToString(" ")
                if (cam.isNotBlank()) {
                    cameraInfo = cam
                    extras["Camera"] = cam
                }

                val date = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                if (!date.isNullOrBlank()) extras["Captured"] = date

                val cs = exif.getAttributeInt("ColorSpace", -1)
                colorProfile = when (cs) {
                    1 -> "sRGB"
                    2, 65535 -> "Wide Color / Display P3"
                    else -> null
                }
                colorProfile?.let { extras["Color Profile"] = it }

                val fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                val iso = exif.getAttribute("PhotographicSensitivity")
                    ?: exif.getAttribute("ISOSpeedRatings")
                val lens = exif.getAttribute("LensModel")
                if (!lens.isNullOrBlank()) extras["Lens"] = lens
                val exposureParts = listOfNotNull(
                    fNumber?.let { "f/$it" },
                    iso?.let { "ISO $it" }
                )
                if (exposureParts.isNotEmpty()) extras["Exposure"] = exposureParts.joinToString(" • ")
            }
        }

        return IncomingExtendedMetadata(
            resolution = resolution,
            orientationLabel = orientationLabel,
            colorProfile = colorProfile,
            cameraInfo = cameraInfo,
            extraPairs = extras
        )
    }

    private fun extractVideoMetadata(
        context: Context,
        entry: IncomingResolvedEntry,
        extras: LinkedHashMap<String, String>
    ): IncomingExtendedMetadata {
        var resolution: String? = null
        var videoCodecLabel: String? = null
        var audioCodecLabel: String? = null
        var colorProfile: String? = null
        var frameRateLabel: String? = null
        var warning: String? = null

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, entry.uri, null)
            var videoMime: String? = null
            var audioMime: String? = null

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoMime == null) {
                    videoMime = mime
                    val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                    val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                    if (w > 0 && h > 0) {
                        resolution = "${w}x${h}"
                        extras["Resolution"] = "$w × $h"
                    }
                    if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        val fps = format.getFloatOrInt(MediaFormat.KEY_FRAME_RATE)
                        if (fps > 0f) {
                            val formattedRate = String.format(Locale.US, "%.2f fps", fps).replace(".00", "")
                            frameRateLabel = formattedRate
                            extras["Frame Rate"] = formattedRate
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                        val transfer = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                        colorProfile = when (transfer) {
                            MediaFormat.COLOR_TRANSFER_ST2084 -> "HDR10 (PQ 10-bit)"
                            MediaFormat.COLOR_TRANSFER_HLG -> "HLG HDR (10-bit)"
                            else -> if (mime == MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION) "Dolby Vision HDR" else "SDR"
                        }
                    } else if (mime == MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION) {
                        colorProfile = "Dolby Vision HDR"
                    }
                    colorProfile?.let { extras["Color Profile"] = it }
                    val detectedVideoCodec = friendlyCodecName(mime)
                    videoCodecLabel = detectedVideoCodec
                    extras["Video Codec"] = detectedVideoCodec

                    if (!isMimeSupportedForDecode(mime)) {
                        warning = "$detectedVideoCodec ($mime) is not supported by this Android device's built-in decoders. Tap Open Externally to play in a dedicated player."
                    }
                } else if (mime.startsWith("audio/") && audioMime == null) {
                    audioMime = mime
                    val detectedAudioCodec = friendlyCodecName(mime)
                    audioCodecLabel = detectedAudioCodec
                    extras["Audio Track"] = detectedAudioCodec
                }
            }
        } catch (_: Exception) {
            // Fallback to MediaMetadataRetriever when MediaExtractor cannot parse container directly
        } finally {
            runCatching { extractor.release() }
        }

        if (resolution == null) {
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, entry.uri)
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                if (w > 0 && h > 0) {
                    resolution = "${w}x${h}"
                    extras["Resolution"] = "$w × $h"
                }
                val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (dur > 0L) extras["Duration"] = FileFormatUtils.formatDuration(dur)
            }
            runCatching { retriever.release() }
        }

        return IncomingExtendedMetadata(
            resolution = resolution,
            colorProfile = colorProfile,
            videoCodec = videoCodecLabel,
            audioCodec = audioCodecLabel,
            frameRateLabel = frameRateLabel,
            codecCompatibilityWarning = warning,
            extraPairs = extras
        )
    }

    private fun MediaFormat.getFloatOrInt(key: String): Float {
        return runCatching { getFloat(key) }
            .getOrElse { runCatching { getInteger(key).toFloat() }.getOrDefault(0f) }
    }

    private fun isMimeSupportedForDecode(mime: String): Boolean {
        return runCatching {
            val codecs = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
            codecs.any { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
        }.getOrDefault(true)
    }

    private fun friendlyCodecName(mime: String): String {
        return when (mime.lowercase(Locale.ROOT)) {
            "video/hevc" -> "HEVC (H.265)"
            "video/avc" -> "H.264 / AVC"
            "video/dolby-vision" -> "Dolby Vision"
            "video/av01" -> "AV1"
            "video/x-vnd.on2.vp9" -> "VP9"
            "video/x-vnd.on2.vp8" -> "VP8"
            "video/mp4v-es" -> "MPEG-4 Visual"
            "video/apcn", "video/prores" -> "Apple ProRes"
            "audio/mp4a-latm" -> "AAC"
            "audio/mpeg" -> "MP3"
            "audio/flac" -> "FLAC"
            "audio/alac" -> "Apple Lossless (ALAC)"
            "audio/opus" -> "Opus"
            "audio/vorbis" -> "Vorbis"
            "audio/raw" -> "PCM"
            "audio/ac3" -> "Dolby AC-3"
            "audio/eac3" -> "Dolby E-AC-3"
            else -> mime
        }
    }

    private fun createPlaceholderItem(uri: Uri, name: String, mime: String?): FileItem {
        val resolvedMime = FileFormatUtils.resolveMimeType(name, mime)
        return FileItem(
            id = uri.toString(),
            name = name,
            uri = uri,
            path = null,
            sizeBytes = 0L,
            lastModifiedMillis = System.currentTimeMillis(),
            mimeType = resolvedMime,
            extension = FileFormatUtils.extractExtension(name),
            category = FileFormatUtils.categorize(name, resolvedMime),
            source = FileSource.SAF_DOCUMENT
        )
    }
}
