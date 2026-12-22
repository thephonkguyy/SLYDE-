package com.example.model

import android.net.Uri
import com.example.data.storage.StoragePrivacyPolicy
import com.example.data.storage.StorageVisibilitySettings
import java.util.concurrent.TimeUnit

/**
 * Scan sources for Swipe Cleaner.
 */
enum class CleanerScanMode(val label: String, val shortLabel: String) {
    ALL_ACCESSIBLE_MEDIA("All Accessible Media", "ALL MEDIA"),
    SELECTED_FOLDERS("Selected Folders", "SELECTED FOLDERS"),
    CUSTOM_FILTERS("Custom Filters", "CUSTOM FILTERS")
}

/**
 * Multi-selectable file type categories for Swipe Cleaner filtering.
 */
enum class SwipeFileTypeFilter(val label: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    PDFS("PDFs"),
    ARCHIVES("Archives"),
    APKS("APK files"),
    OTHER("Other supported");

    fun matches(item: FileItem): Boolean {
        val isPdf = item.extension.equals("pdf", ignoreCase = true) ||
            item.mimeType.equals("application/pdf", ignoreCase = true)
        return when (this) {
            IMAGES -> item.category == FileCategory.IMAGE
            VIDEOS -> item.category == FileCategory.VIDEO
            AUDIO -> item.category == FileCategory.AUDIO
            PDFS -> isPdf
            DOCUMENTS -> !isPdf && (item.category == FileCategory.DOCUMENT || item.category == FileCategory.CODE)
            ARCHIVES -> item.category == FileCategory.ARCHIVE
            APKS -> item.category == FileCategory.APK
            OTHER -> item.category == FileCategory.OTHER
        }
    }
}

private const val MB = 1024L * 1024L

/**
 * Size range presets plus Custom min/max support.
 */
enum class SwipeSizeRangeFilter(
    val label: String,
    val summaryLabel: String,
    val minBytes: Long?,
    val maxBytes: Long?
) {
    ANY("Any size", "", null, null),
    UNDER_1MB("Under 1 MB", "UNDER 1 MB", null, 1L * MB - 1L),
    MB_1_TO_10("1–10 MB", "1–10 MB", 1L * MB, 10L * MB),
    MB_10_TO_50("10–50 MB", "10–50 MB", 10L * MB, 50L * MB),
    MB_50_TO_100("50–100 MB", "50–100 MB", 50L * MB, 100L * MB),
    MB_100_TO_500("100–500 MB", "100–500 MB", 100L * MB, 500L * MB),
    ABOVE_500MB("Above 500 MB", "ABOVE 500 MB", 500L * MB + 1L, null),
    CUSTOM("Custom range", "CUSTOM SIZE", null, null)
}

/**
 * Date range presets plus Custom date range support.
 */
enum class SwipeDateRangeFilter(val label: String, val summaryLabel: String) {
    ANY("Any date", ""),
    TODAY("Today", "TODAY"),
    LAST_7_DAYS("Last 7 days", "LAST 7 DAYS"),
    LAST_30_DAYS("Last 30 days", "LAST 30 DAYS"),
    LAST_90_DAYS("Last 90 days", "LAST 90 DAYS"),
    OLDER_6_MONTHS("Older than 6 months", "6+ MONTHS OLD"),
    OLDER_1_YEAR("Older than 1 year", "1+ YEAR OLD"),
    CUSTOM("Custom range", "CUSTOM DATES")
}

/**
 * Full immutable filter configuration for Swipe Cleaner.
 */
data class SwipeFilterConfig(
    val scanMode: CleanerScanMode = CleanerScanMode.ALL_ACCESSIBLE_MEDIA,
    val fileTypes: Set<SwipeFileTypeFilter> = emptySet(),
    val sizeRange: SwipeSizeRangeFilter = SwipeSizeRangeFilter.ANY,
    val customMinSizeMb: Float? = null,
    val customMaxSizeMb: Float? = null,
    val dateRange: SwipeDateRangeFilter = SwipeDateRangeFilter.ANY,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val sortOption: SwipeSortOption = SwipeSortOption.NEWEST,
    val onlyLargeFiles: Boolean = false,
    val onlyDownloadedFiles: Boolean = false,
    val onlyScreenshots: Boolean = false,
    val onlyVideos: Boolean = false,
    val onlySelectedFolders: Boolean = false,
    val excludeFavorites: Boolean = false,
    val excludePreviouslyReviewed: Boolean = true
) {
    val activeFilterCount: Int
        get() {
            var count = 0
            if (fileTypes.isNotEmpty()) count++
            if (sizeRange != SwipeSizeRangeFilter.ANY) count++
            if (dateRange != SwipeDateRangeFilter.ANY) count++
            if (onlyLargeFiles) count++
            if (onlyDownloadedFiles) count++
            if (onlyScreenshots) count++
            if (onlyVideos) count++
            if (onlySelectedFolders || scanMode == CleanerScanMode.SELECTED_FOLDERS) count++
            if (excludeFavorites) count++
            if (!excludePreviouslyReviewed) count++
            return count
        }

    val hasAnyFiltersApplied: Boolean
        get() = fileTypes.isNotEmpty() ||
            sizeRange != SwipeSizeRangeFilter.ANY ||
            dateRange != SwipeDateRangeFilter.ANY ||
            onlyLargeFiles ||
            onlyDownloadedFiles ||
            onlyScreenshots ||
            onlyVideos ||
            onlySelectedFolders ||
            excludeFavorites

    fun effectiveSizeBoundsBytes(): Pair<Long?, Long?> {
        return when (sizeRange) {
            SwipeSizeRangeFilter.CUSTOM -> {
                val minB = customMinSizeMb?.takeIf { it >= 0f }?.let { (it * MB).toLong() }
                val maxB = customMaxSizeMb?.takeIf { it >= 0f }?.let { (it * MB).toLong() }
                minB to maxB
            }
            else -> sizeRange.minBytes to sizeRange.maxBytes
        }
    }

    /**
     * Human-readable uppercase summary string displayed above the preview card.
     * Example: "VIDEOS · ABOVE 500 MB · DOWNLOADS"
     */
    fun buildSummaryBanner(selectedFolderNames: List<String>): String {
        val parts = ArrayList<String>()
        when {
            onlyVideos -> parts.add("VIDEOS")
            fileTypes.isNotEmpty() -> parts.add(fileTypes.joinToString(" + ") { it.label.uppercase() })
        }
        if (sizeRange == SwipeSizeRangeFilter.CUSTOM) {
            val minLabel = customMinSizeMb?.let { "${it.toInt()}MB" } ?: "0MB"
            val maxLabel = customMaxSizeMb?.let { "${it.toInt()}MB" } ?: "∞"
            parts.add("$minLabel–$maxLabel")
        } else if (sizeRange != SwipeSizeRangeFilter.ANY) {
            parts.add(sizeRange.summaryLabel)
        } else if (onlyLargeFiles) {
            parts.add("LARGE FILES")
        }
        if (dateRange != SwipeDateRangeFilter.ANY) {
            parts.add(dateRange.summaryLabel)
        }
        if (onlyDownloadedFiles) parts.add("DOWNLOADS")
        if (onlyScreenshots) parts.add("SCREENSHOTS")
        if (scanMode == CleanerScanMode.SELECTED_FOLDERS || onlySelectedFolders) {
            when {
                selectedFolderNames.isEmpty() -> parts.add("NO FOLDERS SELECTED")
                selectedFolderNames.size == 1 -> parts.add(selectedFolderNames.first().uppercase())
                else -> parts.add("${selectedFolderNames.size} FOLDERS")
            }
        }
        if (excludeFavorites) parts.add("NO FAVORITES")
        if (parts.isEmpty()) {
            parts.add(scanMode.shortLabel)
        }
        return parts.joinToString(" · ")
    }
}

/**
 * UI model representing a user-selected SAF folder for Swipe Cleaner.
 */
data class SelectedCleanerFolder(
    val uriString: String,
    val displayName: String,
    val displayPath: String,
    val addedAtMillis: Long,
    val isSelectedForScan: Boolean,
    val hasPermission: Boolean,
    val permissionRevoked: Boolean,
    val accessibleFileCount: Int,
    val totalIndexedBytes: Long,
    val lastScannedAtMillis: Long,
    val isScanning: Boolean = false
)

/**
 * Pure Kotlin filter, deduplication, and sort pipeline for Swipe Cleaner.
 */
object SwipeFilterEngine {

    /**
     * Combines MediaStore and SAF folder pools according to the active scan mode and
     * deduplicates overlapping items without losing valid files.
     */
    fun buildSourcePool(
        scanMode: CleanerScanMode,
        onlySelectedFolders: Boolean,
        mediaStoreFiles: List<FileItem>,
        selectedFolderFiles: List<FileItem>
    ): List<FileItem> {
        val useFoldersOnly = scanMode == CleanerScanMode.SELECTED_FOLDERS ||
            (scanMode == CleanerScanMode.CUSTOM_FILTERS && onlySelectedFolders)
        val raw = if (useFoldersOnly) {
            selectedFolderFiles
        } else if (scanMode == CleanerScanMode.CUSTOM_FILTERS && selectedFolderFiles.isNotEmpty()) {
            // In Custom mode without folder-only restriction, combine accessible MediaStore + SAF files cleanly
            selectedFolderFiles + mediaStoreFiles
        } else {
            mediaStoreFiles
        }
        return deduplicateFiles(raw)
    }

    /**
     * Prevents duplicate indexing when selected folders overlap (e.g. Pictures + Pictures/Screenshots)
     * or when a file appears in both MediaStore and SAF.
     */
    fun deduplicateFiles(items: List<FileItem>): List<FileItem> {
        val seenUris = HashSet<String>(items.size)
        val seenPaths = HashSet<String>(items.size)
        val seenSignatures = HashSet<String>(items.size)
        val result = ArrayList<FileItem>(items.size)

        for (item in items) {
            if (item.isDirectory || item.isTrashed) continue
            val uriKey = item.uri.toString()
            if (!seenUris.add(uriKey)) continue

            val pathKey = item.path?.lowercase()
            if (pathKey != null && !seenPaths.add(pathKey)) continue

            // Deduplicate overlapping SAF folder roots & MediaStore matches using normalized folder+name+size+mtime
            val parentFolder = extractParentFolderName(item).lowercase()
            val sigKey = "$parentFolder|${item.name.lowercase()}|${item.sizeBytes}|${item.lastModifiedMillis / 1000L}"
            if (!seenSignatures.add(sigKey)) continue

            result.add(item)
        }
        return result
    }

    fun matchesFilters(
        item: FileItem,
        config: SwipeFilterConfig,
        favoriteUris: Set<String>,
        reviewedUris: Set<String>,
        reviewedPaths: Set<String>,
        skippedUris: Set<String>,
        visibilitySettings: StorageVisibilitySettings,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        // Strict privacy rule: never let protected locations or unreadable files enter Swipe Cleaner
        if (!StoragePrivacyPolicy.isEligibleForSwipeCleaner(item, visibilitySettings)) {
            return false
        }

        val uriStr = item.uri.toString()
        if (uriStr in skippedUris) return false

        if (config.excludePreviouslyReviewed) {
            if (uriStr in reviewedUris) return false
            if (item.path != null && item.path in reviewedPaths) return false
        }

        if (config.excludeFavorites && uriStr in favoriteUris) {
            return false
        }

        if (config.onlyVideos && item.category != FileCategory.VIDEO) {
            return false
        }

        if (config.fileTypes.isNotEmpty() && config.fileTypes.none { it.matches(item) }) {
            return false
        }

        if (config.onlyLargeFiles && item.sizeBytes < 10L * MB) {
            return false
        }

        val (minSize, maxSize) = config.effectiveSizeBoundsBytes()
        if (minSize != null && item.sizeBytes < minSize) return false
        if (maxSize != null && item.sizeBytes > maxSize) return false

        if (!matchesDateRange(item.lastModifiedMillis, config, nowMillis)) {
            return false
        }

        if (config.onlyDownloadedFiles && !isDownloadedFile(item)) {
            return false
        }

        if (config.onlyScreenshots && !isScreenshotFile(item)) {
            return false
        }

        return true
    }

    private fun matchesDateRange(
        lastModifiedMillis: Long,
        config: SwipeFilterConfig,
        nowMillis: Long
    ): Boolean {
        if (config.dateRange == SwipeDateRangeFilter.ANY) return true
        if (lastModifiedMillis <= 0L) return false
        val ageMillis = (nowMillis - lastModifiedMillis).coerceAtLeast(0L)
        return when (config.dateRange) {
            SwipeDateRangeFilter.ANY -> true
            SwipeDateRangeFilter.TODAY -> ageMillis <= TimeUnit.DAYS.toMillis(1)
            SwipeDateRangeFilter.LAST_7_DAYS -> ageMillis <= TimeUnit.DAYS.toMillis(7)
            SwipeDateRangeFilter.LAST_30_DAYS -> ageMillis <= TimeUnit.DAYS.toMillis(30)
            SwipeDateRangeFilter.LAST_90_DAYS -> ageMillis <= TimeUnit.DAYS.toMillis(90)
            SwipeDateRangeFilter.OLDER_6_MONTHS -> ageMillis > TimeUnit.DAYS.toMillis(180)
            SwipeDateRangeFilter.OLDER_1_YEAR -> ageMillis > TimeUnit.DAYS.toMillis(365)
            SwipeDateRangeFilter.CUSTOM -> {
                val startOk = config.customStartMillis?.let { lastModifiedMillis >= it } ?: true
                val endOk = config.customEndMillis?.let { lastModifiedMillis <= it } ?: true
                startOk && endOk
            }
        }
    }

    fun isDownloadedFile(item: FileItem): Boolean {
        val path = (item.path ?: "").lowercase().replace('\\', '/')
        val bucket = (item.bucketName ?: "").lowercase()
        val uriDecoded = runCatching { Uri.decode(item.uri.toString()) }.getOrDefault("").lowercase()
        return path.contains("/download/") ||
            path.endsWith("/download") ||
            bucket == "download" ||
            bucket == "downloads" ||
            uriDecoded.contains("download/") ||
            uriDecoded.contains(":download")
    }

    fun isScreenshotFile(item: FileItem): Boolean {
        val path = (item.path ?: "").lowercase().replace('\\', '/')
        val bucket = (item.bucketName ?: "").lowercase()
        val name = item.name.lowercase()
        val uriDecoded = runCatching { Uri.decode(item.uri.toString()) }.getOrDefault("").lowercase()
        return path.contains("/screenshots") ||
            bucket.contains("screenshot") ||
            name.startsWith("screenshot") ||
            uriDecoded.contains("screenshots")
    }

    fun sortQueue(items: List<FileItem>, sortOption: SwipeSortOption): List<FileItem> {
        return when (sortOption) {
            SwipeSortOption.LARGEST -> items.sortedByDescending { it.sizeBytes }
            SwipeSortOption.SMALLEST -> items.sortedBy { it.sizeBytes }
            SwipeSortOption.NEWEST -> items.sortedByDescending { it.lastModifiedMillis }
            SwipeSortOption.OLDEST -> items.sortedBy { it.lastModifiedMillis }
            SwipeSortOption.ALPHA -> items.sortedBy { it.name.lowercase() }
            SwipeSortOption.FILE_TYPE -> items.sortedWith(
                compareBy<FileItem> { it.category.label }
                    .thenBy { it.extension.lowercase() }
                    .thenByDescending { it.sizeBytes }
            )
        }
    }

    fun extractParentFolderName(item: FileItem): String {
        item.bucketName?.takeIf { it.isNotBlank() }?.let { return it }
        item.path?.let { p ->
            val parent = p.substringBeforeLast('/', "")
            val folder = parent.substringAfterLast('/', "")
            if (folder.isNotBlank()) return folder
        }
        val decoded = runCatching { Uri.decode(item.uri.toString()) }.getOrDefault("")
        val docPart = decoded.substringAfterLast(':', "")
        val parentDoc = docPart.substringBeforeLast('/', "")
        val lastFolder = parentDoc.substringAfterLast('/', "")
        return lastFolder.ifBlank { "Device Storage" }
    }
}
