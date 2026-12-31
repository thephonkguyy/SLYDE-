package com.example.model

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

enum class UniversalViewerKind {
    IMAGE,
    VIDEO,
    AUDIO,
    PDF,
    TEXT_CODE,
    EPUB,
    OFFICE_OOXML,
    ARCHIVE_BROWSEABLE,
    ARCHIVE_EXTERNAL_ONLY,
    EXTERNAL_FALLBACK,
    CORRUPT_OR_EMPTY
}

data class DetectedFileType(
    val category: FileCategory,
    val formatLabel: String,
    val detectedMimeType: String,
    val declaredExtension: String,
    val detectedBySignature: Boolean,
    val extensionMismatch: Boolean,
    val viewerKind: UniversalViewerKind,
    val isPlayableMedia: Boolean,
    val compatibilityNote: String? = null
)

object FileTypeDetector {

    private const val HEADER_SAMPLE_BYTES = 4096

    suspend fun detect(context: Context, item: FileItem): DetectedFileType = withContext(Dispatchers.IO) {
        if (item.isDirectory) {
            return@withContext DetectedFileType(
                category = FileCategory.FOLDER,
                formatLabel = "Folder",
                detectedMimeType = "resource/folder",
                declaredExtension = "",
                detectedBySignature = false,
                extensionMismatch = false,
                viewerKind = UniversalViewerKind.EXTERNAL_FALLBACK,
                isPlayableMedia = false
            )
        }
        val uri = item.uri
        val resolverMime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: item.mimeType
        val bytes = readHeaderBytes(context, uri)
        if (bytes != null && bytes.isEmpty() && item.sizeBytes == 0L) {
            return@withContext DetectedFileType(
                category = item.category,
                formatLabel = item.extension.uppercase(Locale.ROOT).ifEmpty { "EMPTY" },
                detectedMimeType = resolverMime,
                declaredExtension = item.extension.lowercase(Locale.ROOT),
                detectedBySignature = false,
                extensionMismatch = false,
                viewerKind = UniversalViewerKind.CORRUPT_OR_EMPTY,
                isPlayableMedia = false,
                compatibilityNote = "This file is 0 bytes or unreadable."
            )
        }
        detectFromBytes(
            fileName = item.name,
            declaredMime = resolverMime,
            headerBytes = bytes ?: ByteArray(0),
            zipInspectionProvider = if (bytes != null && isZipMagic(bytes)) {
                { context.contentResolver.openInputStream(uri) }
            } else null
        )
    }

    fun detectFromBytes(
        fileName: String,
        declaredMime: String?,
        headerBytes: ByteArray,
        zipInspectionProvider: (() -> InputStream?)? = null
    ): DetectedFileType {
        val ext = FileFormatUtils.extractExtension(fileName).lowercase(Locale.ROOT)
        val sig = matchSignature(headerBytes, ext, zipInspectionProvider)

        if (sig != null) {
            val mismatch = isMeaningfulMismatch(ext, sig.category, sig.mimeType, sig.formatLabel)
            return DetectedFileType(
                category = sig.category,
                formatLabel = sig.formatLabel,
                detectedMimeType = sig.mimeType,
                declaredExtension = ext,
                detectedBySignature = true,
                extensionMismatch = mismatch,
                viewerKind = sig.viewerKind,
                isPlayableMedia = sig.viewerKind == UniversalViewerKind.VIDEO || sig.viewerKind == UniversalViewerKind.AUDIO,
                compatibilityNote = sig.note
            )
        }

        // Fallback to MIME + extension when stream is unavailable or has no distinctive magic bytes (e.g. plain text/code/CSV/SRT)
        val fallbackMime = FileFormatUtils.resolveMimeType(fileName, declaredMime)
        val fallbackCat = FileFormatUtils.categorize(fileName, fallbackMime, false)
        val fallbackKind = viewerKindForFallback(ext, fallbackMime, fallbackCat)
        val note = when {
            ext in setOf("doc", "xls", "ppt") ->
                "Legacy binary Office formats (.doc/.xls/.ppt) require an external viewer app when no OOXML container is present."
            ext in setOf("rar", "7z", "bz2", "xz", "zst") ->
                "Archive browsing is built in for ZIP, TAR, GZ, and APK. Use Open Externally for ${ext.uppercase(Locale.ROOT)}."
            fallbackKind == UniversalViewerKind.EXTERNAL_FALLBACK ->
                "Built-in preview is not available for this format. Open with an external app if installed."
            else -> null
        }

        return DetectedFileType(
            category = fallbackCat,
            formatLabel = ext.uppercase(Locale.ROOT).ifEmpty { fallbackMime.substringAfter('/').uppercase(Locale.ROOT) },
            detectedMimeType = fallbackMime,
            declaredExtension = ext,
            detectedBySignature = false,
            extensionMismatch = false,
            viewerKind = fallbackKind,
            isPlayableMedia = fallbackKind == UniversalViewerKind.VIDEO || fallbackKind == UniversalViewerKind.AUDIO,
            compatibilityNote = note
        )
    }

    private data class SignatureMatch(
        val category: FileCategory,
        val formatLabel: String,
        val mimeType: String,
        val viewerKind: UniversalViewerKind,
        val note: String? = null
    )

    private fun matchSignature(
        b: ByteArray,
        ext: String,
        zipInspectionProvider: (() -> InputStream?)?
    ): SignatureMatch? {
        if (b.isEmpty()) return null

        // PDF: %PDF-
        if (startsWithAscii(b, "%PDF-")) {
            return SignatureMatch(FileCategory.DOCUMENT, "PDF", "application/pdf", UniversalViewerKind.PDF)
        }
        // Binary Android XML (compiled AndroidManifest.xml / res/*.xml): 03 00 08 00
        if (startsWithBytes(b, 0x03, 0x00, 0x08, 0x00)) {
            return SignatureMatch(
                FileCategory.CODE,
                "AXML",
                "application/octet-stream",
                UniversalViewerKind.EXTERNAL_FALLBACK,
                note = "Compiled binary Android XML (AXML). Inspect in Universal Viewer to decode readable XML."
            )
        }
        // Dalvik Executable (DEX): dex\n...\0
        if (b.size >= 8 && b[0] == 'd'.code.toByte() && b[1] == 'e'.code.toByte() &&
            b[2] == 'x'.code.toByte() && b[3] == '\n'.code.toByte() && b[7] == 0.toByte()
        ) {
            return SignatureMatch(
                FileCategory.CODE,
                "DEX",
                "application/x-dex",
                UniversalViewerKind.EXTERNAL_FALLBACK,
                note = "Compiled Dalvik bytecode (DEX). Inspect in Universal Viewer for header, classes, and strings."
            )
        }
        // Android compiled resource table (resources.arsc): 02 00 0C 00
        if (startsWithBytes(b, 0x02, 0x00, 0x0C, 0x00)) {
            return SignatureMatch(
                FileCategory.OTHER,
                "ARSC",
                "application/octet-stream",
                UniversalViewerKind.EXTERNAL_FALLBACK,
                note = "Compiled Android resource table (resources.arsc). Inspect in Universal Viewer."
            )
        }
        // Native ELF shared library (.so): 7F 45 4C 46
        if (startsWithBytes(b, 0x7F, 0x45, 0x4C, 0x46)) {
            return SignatureMatch(
                FileCategory.OTHER,
                "ELF",
                "application/x-elf",
                UniversalViewerKind.EXTERNAL_FALLBACK,
                note = "Native ELF binary/library (.so). Inspect in Universal Viewer for ABI and section metadata."
            )
        }
        // RTF: {\rtf
        if (startsWithAscii(b, "{\\rtf")) {
            return SignatureMatch(FileCategory.DOCUMENT, "RTF", "application/rtf", UniversalViewerKind.TEXT_CODE)
        }
        // JPEG: FF D8 FF
        if (b.size >= 3 && (b[0].toInt() and 0xFF) == 0xFF && (b[1].toInt() and 0xFF) == 0xD8 && (b[2].toInt() and 0xFF) == 0xFF) {
            return SignatureMatch(FileCategory.IMAGE, "JPEG", "image/jpeg", UniversalViewerKind.IMAGE)
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (startsWithBytes(b, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return SignatureMatch(FileCategory.IMAGE, "PNG", "image/png", UniversalViewerKind.IMAGE)
        }
        // GIF: GIF87a / GIF89a
        if (startsWithAscii(b, "GIF87a") || startsWithAscii(b, "GIF89a")) {
            return SignatureMatch(FileCategory.IMAGE, "GIF", "image/gif", UniversalViewerKind.IMAGE)
        }
        // BMP: BM
        if (b.size >= 2 && b[0] == 'B'.code.toByte() && b[1] == 'M'.code.toByte()) {
            return SignatureMatch(FileCategory.IMAGE, "BMP", "image/bmp", UniversalViewerKind.IMAGE)
        }
        // TIFF: II*\0 or MM\0*
        if (startsWithBytes(b, 0x49, 0x49, 0x2A, 0x00) || startsWithBytes(b, 0x4D, 0x4D, 0x00, 0x2A)) {
            return SignatureMatch(FileCategory.IMAGE, "TIFF", "image/tiff", UniversalViewerKind.IMAGE)
        }
        // RIFF containers: WEBP / AVI / WAV
        if (b.size >= 12 && startsWithAscii(b, "RIFF")) {
            val fourcc = String(b, 8, 4, Charsets.US_ASCII)
            when (fourcc) {
                "WEBP" -> return SignatureMatch(FileCategory.IMAGE, "WEBP", "image/webp", UniversalViewerKind.IMAGE)
                "AVI " -> return SignatureMatch(FileCategory.VIDEO, "AVI", "video/x-msvideo", UniversalViewerKind.VIDEO)
                "WAVE" -> return SignatureMatch(FileCategory.AUDIO, "WAV", "audio/wav", UniversalViewerKind.AUDIO)
            }
        }
        // AIFF: FORM....AIFF / AIFC
        if (b.size >= 12 && startsWithAscii(b, "FORM")) {
            val fourcc = String(b, 8, 4, Charsets.US_ASCII)
            if (fourcc == "AIFF" || fourcc == "AIFC") {
                return SignatureMatch(FileCategory.AUDIO, "AIFF", "audio/aiff", UniversalViewerKind.AUDIO)
            }
        }
        // ISO BMFF (ftyp at offset 4): HEIC, HEIF, AVIF, MP4, MOV, M4V, M4A, 3GP
        if (b.size >= 12 && String(b, 4, 4, Charsets.US_ASCII) == "ftyp") {
            val brand = String(b, 8, 4, Charsets.US_ASCII)
            val compatibleBrands = if (b.size >= 16) String(b, 8, minOf(48, b.size - 8), Charsets.US_ASCII) else brand
            return when {
                brand in setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1") ->
                    SignatureMatch(FileCategory.IMAGE, if (brand.startsWith("hei")) "HEIC" else "HEIF", "image/heic", UniversalViewerKind.IMAGE)
                brand in setOf("avif", "avis") ->
                    SignatureMatch(FileCategory.IMAGE, "AVIF", "image/avif", UniversalViewerKind.IMAGE)
                brand == "qt  " ->
                    SignatureMatch(FileCategory.VIDEO, "MOV", "video/quicktime", UniversalViewerKind.VIDEO)
                brand in setOf("M4A ", "M4B ", "M4P ") || (ext == "m4a" || ext == "alac") ->
                    SignatureMatch(FileCategory.AUDIO, if (ext == "alac") "ALAC" else "M4A", "audio/mp4", UniversalViewerKind.AUDIO)
                brand == "M4V " ->
                    SignatureMatch(FileCategory.VIDEO, "M4V", "video/x-m4v", UniversalViewerKind.VIDEO)
                brand.startsWith("3gp") || brand.startsWith("3g2") ->
                    SignatureMatch(FileCategory.VIDEO, "3GP", "video/3gpp", UniversalViewerKind.VIDEO)
                compatibleBrands.contains("heic") || compatibleBrands.contains("avif") ->
                    if (compatibleBrands.contains("avif")) {
                        SignatureMatch(FileCategory.IMAGE, "AVIF", "image/avif", UniversalViewerKind.IMAGE)
                    } else {
                        SignatureMatch(FileCategory.IMAGE, "HEIC", "image/heic", UniversalViewerKind.IMAGE)
                    }
                else -> SignatureMatch(FileCategory.VIDEO, "MP4", "video/mp4", UniversalViewerKind.VIDEO)
            }
        }
        // EBML (Matroska / WebM): 1A 45 DF A3
        if (startsWithBytes(b, 0x1A, 0x45, 0xDF, 0xA3)) {
            val headStr = String(b, 0, minOf(b.size, 128), Charsets.ISO_8859_1).lowercase(Locale.ROOT)
            return if (headStr.contains("webm")) {
                SignatureMatch(FileCategory.VIDEO, "WEBM", "video/webm", UniversalViewerKind.VIDEO)
            } else {
                SignatureMatch(FileCategory.VIDEO, "MKV", "video/x-matroska", UniversalViewerKind.VIDEO)
            }
        }
        // FLV: FLV\x01
        if (startsWithAscii(b, "FLV") && b.size >= 4 && b[3].toInt() == 1) {
            return SignatureMatch(FileCategory.VIDEO, "FLV", "video/x-flv", UniversalViewerKind.VIDEO)
        }
        // FLAC: fLaC
        if (startsWithAscii(b, "fLaC")) {
            return SignatureMatch(FileCategory.AUDIO, "FLAC", "audio/flac", UniversalViewerKind.AUDIO)
        }
        // OGG / OPUS: OggS
        if (startsWithAscii(b, "OggS")) {
            val headStr = String(b, 0, minOf(b.size, 96), Charsets.ISO_8859_1)
            return when {
                headStr.contains("OpusHead") -> SignatureMatch(FileCategory.AUDIO, "OPUS", "audio/opus", UniversalViewerKind.AUDIO)
                headStr.contains("theora") -> SignatureMatch(FileCategory.VIDEO, "OGV", "video/ogg", UniversalViewerKind.VIDEO)
                else -> SignatureMatch(FileCategory.AUDIO, "OGG", "audio/ogg", UniversalViewerKind.AUDIO)
            }
        }
        // MP3: ID3 or MPEG sync frame (only if not MPEG-TS)
        if (startsWithAscii(b, "ID3")) {
            return SignatureMatch(FileCategory.AUDIO, "MP3", "audio/mpeg", UniversalViewerKind.AUDIO)
        }
        // AMR: #!AMR
        if (startsWithAscii(b, "#!AMR")) {
            return SignatureMatch(FileCategory.AUDIO, "AMR", "audio/amr", UniversalViewerKind.AUDIO)
        }
        // MIDI: MThd
        if (startsWithAscii(b, "MThd")) {
            return SignatureMatch(FileCategory.AUDIO, "MIDI", "audio/midi", UniversalViewerKind.AUDIO)
        }
        // ASF (WMA / WMV): 30 26 B2 75 8E 66 CF 11
        if (startsWithBytes(b, 0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11)) {
            return if (ext == "wmv") {
                SignatureMatch(FileCategory.VIDEO, "WMV", "video/x-ms-wmv", UniversalViewerKind.VIDEO)
            } else {
                SignatureMatch(FileCategory.AUDIO, "WMA", "audio/x-ms-wma", UniversalViewerKind.AUDIO)
            }
        }
        // MPEG-PS: 00 00 01 BA or 00 00 01 B3
        if (startsWithBytes(b, 0x00, 0x00, 0x01, 0xBA) || startsWithBytes(b, 0x00, 0x00, 0x01, 0xB3)) {
            return SignatureMatch(FileCategory.VIDEO, "MPEG", "video/mpeg", UniversalViewerKind.VIDEO)
        }
        // MPEG-TS: 0x47 sync cadence at 0, 188, 376
        if (b.size >= 377 && b[0] == 0x47.toByte() && b[188] == 0x47.toByte() && b[376] == 0x47.toByte()) {
            return SignatureMatch(FileCategory.VIDEO, "TS", "video/mp2t", UniversalViewerKind.VIDEO)
        }
        // MP3 / AAC ADTS raw frames (after TS/MPEG check)
        if (b.size >= 2 && (b[0].toInt() and 0xFF) == 0xFF) {
            val b1 = b[1].toInt() and 0xFF
            if (b1 == 0xF1 || b1 == 0xF9) {
                return SignatureMatch(FileCategory.AUDIO, "AAC", "audio/aac", UniversalViewerKind.AUDIO)
            }
            if (b1 in setOf(0xFB, 0xFA, 0xF3, 0xF2, 0xE3, 0xE2)) {
                return SignatureMatch(FileCategory.AUDIO, "MP3", "audio/mpeg", UniversalViewerKind.AUDIO)
            }
        }
        // ZIP-based formats (EPUB, DOCX, XLSX, PPTX, APK, plain ZIP)
        if (isZipMagic(b)) {
            return classifyZipContainer(b, ext, zipInspectionProvider)
        }
        // RAR: Rar!
        if (startsWithAscii(b, "Rar!")) {
            return SignatureMatch(
                FileCategory.ARCHIVE,
                "RAR",
                "application/vnd.rar",
                UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY,
                note = "RAR archives use a proprietary format. Use Open Externally with an extraction app."
            )
        }
        // 7Z: 37 7A BC AF 27 1C
        if (startsWithBytes(b, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C)) {
            return SignatureMatch(
                FileCategory.ARCHIVE,
                "7Z",
                "application/x-7z-compressed",
                UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY,
                note = "7Z archives require LZMA2 decoding. Use Open Externally with an archive utility."
            )
        }
        // GZIP: 1F 8B
        if (b.size >= 2 && (b[0].toInt() and 0xFF) == 0x1F && (b[1].toInt() and 0xFF) == 0x8B) {
            return SignatureMatch(FileCategory.ARCHIVE, if (ext == "tgz") "TAR.GZ" else "GZ", "application/gzip", UniversalViewerKind.ARCHIVE_BROWSEABLE)
        }
        // BZ2: BZh
        if (startsWithAscii(b, "BZh")) {
            return SignatureMatch(
                FileCategory.ARCHIVE,
                "BZ2",
                "application/x-bzip2",
                UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY,
                note = "BZip2 streams can be extracted with an external archive app."
            )
        }
        // TAR: "ustar" at offset 257
        if (b.size >= 263 && String(b, 257, 5, Charsets.US_ASCII) == "ustar") {
            return SignatureMatch(FileCategory.ARCHIVE, "TAR", "application/x-tar", UniversalViewerKind.ARCHIVE_BROWSEABLE)
        }
        // Legacy binary Office (OLE2): D0 CF 11 E0 A1 B1 1A E1
        if (startsWithBytes(b, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1)) {
            val label = when (ext) {
                "xls" -> "XLS"
                "ppt" -> "PPT"
                else -> "DOC"
            }
            val mime = when (ext) {
                "xls" -> "application/vnd.ms-excel"
                "ppt" -> "application/vnd.ms-powerpoint"
                else -> "application/msword"
            }
            return SignatureMatch(
                FileCategory.DOCUMENT,
                label,
                mime,
                UniversalViewerKind.EXTERNAL_FALLBACK,
                note = "Legacy binary $label format is not directly renderable offline. Tap Open Externally to view in a compatible office app."
            )
        }

        // Text / SVG / HTML / XML / JSON heuristics from UTF-8 sample
        val textPreview = decodePrintableSample(b)
        if (textPreview != null) {
            val trimmed = textPreview.trimStart()
            if (trimmed.contains("<svg", ignoreCase = true)) {
                return SignatureMatch(FileCategory.IMAGE, "SVG", "image/svg+xml", UniversalViewerKind.IMAGE)
            }
            if (trimmed.startsWith("<!doctype html", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
                return SignatureMatch(FileCategory.CODE, "HTML", "text/html", UniversalViewerKind.TEXT_CODE)
            }
            if (trimmed.startsWith("<?xml", ignoreCase = true) && ext !in setOf("html", "htm")) {
                return SignatureMatch(FileCategory.CODE, "XML", "application/xml", UniversalViewerKind.TEXT_CODE)
            }
            if ((trimmed.startsWith("{") || trimmed.startsWith("[")) && ext == "json") {
                return SignatureMatch(FileCategory.CODE, "JSON", "application/json", UniversalViewerKind.TEXT_CODE)
            }
            if (trimmed.startsWith("WEBVTT")) {
                return SignatureMatch(FileCategory.DOCUMENT, "VTT", "text/vtt", UniversalViewerKind.TEXT_CODE)
            }
        }

        return null
    }

    private fun classifyZipContainer(
        headerBytes: ByteArray,
        ext: String,
        zipInspectionProvider: (() -> InputStream?)?
    ): SignatureMatch {
        // Quick scan of header ASCII for EPUB mimetype or OOXML / APK entry names
        val asciiHeader = String(headerBytes, 0, minOf(headerBytes.size, 2048), Charsets.ISO_8859_1)
        if (asciiHeader.contains("application/epub+zip")) {
            return SignatureMatch(FileCategory.DOCUMENT, "EPUB", "application/epub+zip", UniversalViewerKind.EPUB)
        }
        if (asciiHeader.contains("AndroidManifest.xml")) {
            return SignatureMatch(FileCategory.APK, "APK", "application/vnd.android.package-archive", UniversalViewerKind.ARCHIVE_BROWSEABLE)
        }

        // Inspect first 25 ZIP entry names safely when a stream provider is given
        var foundEpub = false
        var foundDocx = false
        var foundXlsx = false
        var foundPptx = false
        var foundApk = false

        val provider = zipInspectionProvider ?: { ByteArrayInputStream(headerBytes) }
        runCatching {
            provider()?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var count = 0
                    var entry = zis.nextEntry
                    while (entry != null && count < 25) {
                        val name = entry.name.lowercase(Locale.ROOT)
                        when {
                            name == "meta-inf/container.xml" || name == "mimetype" && ext == "epub" -> foundEpub = true
                            name.startsWith("word/") -> foundDocx = true
                            name.startsWith("xl/") -> foundXlsx = true
                            name.startsWith("ppt/") -> foundPptx = true
                            name == "androidmanifest.xml" || name == "classes.dex" -> foundApk = true
                        }
                        count++
                        entry = runCatching { zis.nextEntry }.getOrNull()
                    }
                }
            }
        }

        return when {
            foundEpub || ext == "epub" -> SignatureMatch(FileCategory.DOCUMENT, "EPUB", "application/epub+zip", UniversalViewerKind.EPUB)
            foundDocx || ext == "docx" -> SignatureMatch(
                FileCategory.DOCUMENT,
                "DOCX",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                UniversalViewerKind.OFFICE_OOXML
            )
            foundXlsx || ext == "xlsx" -> SignatureMatch(
                FileCategory.DOCUMENT,
                "XLSX",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                UniversalViewerKind.OFFICE_OOXML
            )
            foundPptx || ext == "pptx" -> SignatureMatch(
                FileCategory.DOCUMENT,
                "PPTX",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                UniversalViewerKind.OFFICE_OOXML
            )
            ext == "xapk" -> SignatureMatch(
                FileCategory.APK,
                "XAPK",
                "application/vnd.android.package-archive",
                UniversalViewerKind.ARCHIVE_BROWSEABLE
            )
            foundApk || ext in FileFormatUtils.apkExtensions -> SignatureMatch(
                FileCategory.APK,
                "APK",
                "application/vnd.android.package-archive",
                UniversalViewerKind.ARCHIVE_BROWSEABLE
            )
            else -> SignatureMatch(FileCategory.ARCHIVE, "ZIP", "application/zip", UniversalViewerKind.ARCHIVE_BROWSEABLE)
        }
    }

    private fun viewerKindForFallback(ext: String, mime: String, category: FileCategory): UniversalViewerKind {
        return when {
            ext == "pdf" || mime == "application/pdf" -> UniversalViewerKind.PDF
            ext == "epub" || mime == "application/epub+zip" -> UniversalViewerKind.EPUB
            ext in setOf("docx", "xlsx", "pptx") -> UniversalViewerKind.OFFICE_OOXML
            ext in setOf("zip", "tar", "gz", "tgz", "apk", "xapk", "apks") ||
                mime in setOf("application/zip", "application/x-tar", "application/gzip", "application/vnd.android.package-archive") ->
                UniversalViewerKind.ARCHIVE_BROWSEABLE
            ext in setOf("rar", "7z", "bz2", "xz", "zst") -> UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY
            ext in FileFormatUtils.textPreviewExtensions || mime.startsWith("text/") || mime == "application/json" ->
                UniversalViewerKind.TEXT_CODE
            category == FileCategory.IMAGE -> UniversalViewerKind.IMAGE
            category == FileCategory.VIDEO -> UniversalViewerKind.VIDEO
            category == FileCategory.AUDIO -> UniversalViewerKind.AUDIO
            else -> UniversalViewerKind.EXTERNAL_FALLBACK
        }
    }

    private fun isMeaningfulMismatch(
        declaredExt: String,
        detectedCategory: FileCategory,
        detectedMime: String,
        formatLabel: String
    ): Boolean {
        if (declaredExt.isEmpty()) return false
        val declaredCat = FileFormatUtils.categorize("file.$declaredExt", null, false)
        if (declaredCat != FileCategory.OTHER && declaredCat != detectedCategory) {
            // APK/EPUB/OOXML are ZIP-based; don't flag APK vs ARCHIVE or EPUB vs DOCUMENT unless category truly differs
            if (!(formatLabel == "APK" && declaredExt in FileFormatUtils.apkExtensions)) {
                return true
            }
        }
        // Check obvious within-category swap like png named .jpg or mkv named .mp4
        return when (formatLabel) {
            "PNG" -> declaredExt !in setOf("png")
            "JPEG" -> declaredExt !in setOf("jpg", "jpeg", "jpe")
            "GIF" -> declaredExt != "gif"
            "WEBP" -> declaredExt != "webp"
            "PDF" -> declaredExt != "pdf"
            "FLAC" -> declaredExt != "flac"
            "WAV" -> declaredExt != "wav"
            "MP3" -> declaredExt != "mp3"
            "MKV" -> declaredExt !in setOf("mkv", "mka")
            "WEBM" -> declaredExt != "webm"
            "AVI" -> declaredExt != "avi"
            else -> false
        }
    }

    private fun readHeaderBytes(context: Context, uri: Uri): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(HEADER_SAMPLE_BYTES)
                var total = 0
                while (total < buf.size) {
                    val read = input.read(buf, total, buf.size - total)
                    if (read <= 0) break
                    total += read
                }
                buf.copyOf(total)
            }
        }.getOrNull()
    }

    private fun isZipMagic(b: ByteArray): Boolean =
        b.size >= 4 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte() &&
            ((b[2] == 0x03.toByte() && b[3] == 0x04.toByte()) || (b[2] == 0x05.toByte() && b[3] == 0x06.toByte()))

    private fun startsWithAscii(b: ByteArray, prefix: String): Boolean {
        if (b.size < prefix.length) return false
        for (i in prefix.indices) {
            if (b[i] != prefix[i].code.toByte()) return false
        }
        return true
    }

    private fun startsWithBytes(b: ByteArray, vararg bytes: Int): Boolean {
        if (b.size < bytes.size) return false
        for (i in bytes.indices) {
            if ((b[i].toInt() and 0xFF) != bytes[i]) return false
        }
        return true
    }

    private fun decodePrintableSample(b: ByteArray): String? {
        val len = minOf(b.size, 1024)
        var nonText = 0
        for (i in 0 until len) {
            val v = b[i].toInt() and 0xFF
            if (v == 0) return null
            if (v < 0x09 || (v in 0x0E..0x1F)) nonText++
        }
        if (len > 0 && nonText > len / 10) return null
        return String(b, 0, len, Charsets.UTF_8)
    }
}
