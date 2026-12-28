package com.example.model

import android.webkit.MimeTypeMap
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FileFormatUtils {

    val imageExtensions = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "tiff", "tif", "svg", "dng", "raw", "avif", "ico"
    )
    val videoExtensions = setOf(
        "mp4", "mov", "mkv", "avi", "webm", "3gp", "3g2", "m4v", "flv", "mpeg", "mpg", "ts", "mts", "m2ts", "wmv", "ogv", "vob"
    )
    val audioExtensions = setOf(
        "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "aiff", "alac", "amr", "mid", "midi"
    )
    val documentExtensions = setOf(
        "pdf", "doc", "docx", "txt", "rtf", "xls", "xlsx", "ppt", "pptx", "csv", "odt", "ods", "odp", "md", "log", "epub"
    )
    val archiveExtensions = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "zst"
    )
    val codeExtensions = setOf(
        "json", "xml", "html", "htm", "css", "js", "ts", "kt", "kts", "java", "py", "c", "cpp", "h", "sh", "yaml", "yml", "toml", "ini", "gradle", "sql"
    )
    val apkExtensions = setOf("apk", "apks", "xapk", "aab")

    val textPreviewExtensions = setOf(
        "txt", "md", "log", "csv", "rtf", "json", "xml", "html", "htm", "css", "js", "kt", "kts", "java", "py", "c", "cpp", "h", "sh", "yaml", "yml", "toml", "ini", "gradle", "sql", "svg", "srt", "vtt"
    )

    fun extractExtension(name: String): String {
        val idx = name.lastIndexOf('.')
        if (idx <= 0 || idx == name.length - 1) return ""
        return name.substring(idx + 1).lowercase(Locale.ROOT)
    }

    fun resolveMimeType(name: String, fallbackMime: String? = null): String {
        if (!fallbackMime.isNullOrBlank() && fallbackMime != "application/octet-stream") {
            return fallbackMime
        }
        val ext = extractExtension(name)
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
            when (ext) {
                "mov" -> return "video/quicktime"
                "mkv" -> return "video/x-matroska"
                "avi" -> return "video/x-msvideo"
                "webm" -> return "video/webm"
                "m4v" -> return "video/x-m4v"
                "3gp" -> return "video/3gpp"
                "mpeg", "mpg" -> return "video/mpeg"
                "flv" -> return "video/x-flv"
                "wmv" -> return "video/x-ms-wmv"
                "ts", "mts", "m2ts" -> return "video/mp2t"
                "heic" -> return "image/heic"
                "heif" -> return "image/heif"
                "avif" -> return "image/avif"
                "tiff", "tif" -> return "image/tiff"
                "svg" -> return "image/svg+xml"
                "md" -> return "text/markdown"
                "csv" -> return "text/csv"
                "rtf" -> return "application/rtf"
                "doc" -> return "application/msword"
                "docx" -> return "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "xls" -> return "application/vnd.ms-excel"
                "xlsx" -> return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "ppt" -> return "application/vnd.ms-powerpoint"
                "pptx" -> return "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                "json" -> return "application/json"
                "xml" -> return "application/xml"
                "html", "htm" -> return "text/html"
                "apk" -> return "application/vnd.android.package-archive"
                "xapk" -> return "application/vnd.android.package-archive"
                "apks" -> return "application/vnd.android.package-archive"
                "epub" -> return "application/epub+zip"
                "7z" -> return "application/x-7z-compressed"
                "rar" -> return "application/vnd.rar"
                "tar" -> return "application/x-tar"
                "gz", "tgz" -> return "application/gzip"
                "bz2" -> return "application/x-bzip2"
                "flac" -> return "audio/flac"
                "opus" -> return "audio/opus"
                "aiff" -> return "audio/aiff"
                "alac" -> return "audio/alac"
                "amr" -> return "audio/amr"
                "mid", "midi" -> return "audio/midi"
                "wma" -> return "audio/x-ms-wma"
                "m4a" -> return "audio/mp4"
                "srt" -> return "application/x-subrip"
                "vtt" -> return "text/vtt"
            }
        }
        return "application/octet-stream"
    }

    fun categorize(name: String, mimeType: String?, isDirectory: Boolean = false): FileCategory {
        if (isDirectory) return FileCategory.FOLDER
        val ext = extractExtension(name)
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()

        return when {
            ext in imageExtensions || mime.startsWith("image/") -> FileCategory.IMAGE
            ext in videoExtensions || mime.startsWith("video/") -> FileCategory.VIDEO
            ext in audioExtensions || mime.startsWith("audio/") -> FileCategory.AUDIO
            ext in apkExtensions || mime == "application/vnd.android.package-archive" -> FileCategory.APK
            ext in archiveExtensions || mime.contains("zip") && !mime.contains("epub") && !mime.contains("openxmlformats") ||
                mime.contains("rar") || mime.contains("7z") || mime.contains("tar") || mime.contains("gzip") || mime.contains("bzip2") -> FileCategory.ARCHIVE
            ext in codeExtensions -> FileCategory.CODE
            ext in documentExtensions || mime.startsWith("text/") || mime == "application/pdf" || mime == "application/epub+zip" ||
                mime.contains("word") || mime.contains("excel") || mime.contains("powerpoint") || mime.contains("document") || mime.contains("spreadsheet") -> FileCategory.DOCUMENT
            else -> FileCategory.OTHER
        }
    }

    fun canPreviewAsText(item: FileItem): Boolean {
        val ext = item.extension.lowercase(Locale.ROOT)
        return ext in textPreviewExtensions || item.mimeType.startsWith("text/") || item.mimeType == "application/json"
    }

    fun isPdf(item: FileItem): Boolean {
        return item.extension.equals("pdf", ignoreCase = true) || item.mimeType == "application/pdf"
    }

    fun isEpub(item: FileItem): Boolean {
        return item.extension.equals("epub", ignoreCase = true) || item.mimeType == "application/epub+zip"
    }

    fun isOfficeOoxml(item: FileItem): Boolean {
        val ext = item.extension.lowercase(Locale.ROOT)
        return ext in setOf("docx", "xlsx", "pptx") || item.mimeType.contains("openxmlformats")
    }

    fun isArchive(item: FileItem): Boolean {
        val ext = item.extension.lowercase(Locale.ROOT)
        return ext in archiveExtensions || ext == "apk" ||
            item.mimeType in setOf("application/zip", "application/x-tar", "application/gzip", "application/x-gzip", "application/x-bzip2", "application/vnd.rar", "application/x-7z-compressed")
    }

    fun isZipArchive(item: FileItem): Boolean {
        return item.extension.equals("zip", ignoreCase = true) || item.mimeType == "application/zip"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        val pattern = if (digitGroups == 0) "#,##0" else if (value >= 100) "#,##0" else "#,##0.#"
        return "${DecimalFormat(pattern).format(value)} ${units[digitGroups]}"
    }

    fun formatDuration(millis: Long): String {
        if (millis <= 0L) return "0:00"
        val totalSeconds = millis / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    private val shortDateFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    }
    private val fullDateFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault())
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "Unknown date"
        return shortDateFormat.get()?.format(Date(millis)) ?: "Unknown date"
    }

    fun formatDateTime(millis: Long): String {
        if (millis <= 0L) return "Unknown date"
        return fullDateFormat.get()?.format(Date(millis)) ?: "Unknown date"
    }

    fun qualityBadge(width: Int, height: Int): String? {
        val maxDim = maxOf(width, height)
        return when {
            maxDim >= 3800 -> "4K"
            maxDim >= 2500 -> "2K"
            maxDim >= 1900 -> "HD"
            maxDim >= 1200 -> "720p"
            else -> null
        }
    }

    fun sortItems(items: List<FileItem>, sortOption: SortOption, foldersFirst: Boolean = false): List<FileItem> {
        val comparator = when (sortOption) {
            SortOption.DATE_DESC -> compareByDescending<FileItem> { it.lastModifiedMillis }.thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.DATE_ASC -> compareBy<FileItem> { it.lastModifiedMillis }.thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.SIZE_DESC -> compareByDescending<FileItem> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.SIZE_ASC -> compareBy<FileItem> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.NAME_ASC -> compareBy<FileItem> { it.name.lowercase(Locale.ROOT) }
            SortOption.NAME_DESC -> compareByDescending<FileItem> { it.name.lowercase(Locale.ROOT) }
        }
        return if (foldersFirst) {
            items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(comparator))
        } else {
            items.sortedWith(comparator)
        }
    }
}
