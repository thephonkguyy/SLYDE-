package com.example.ui.screens

import com.example.model.FileItem
import com.example.model.SortOption
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Real adaptive density levels for SYLDE's Vivo Gallery & Apple Photos-inspired gallery grid.
 * Each level defines a genuinely distinct layout configuration (columns, spacing, outer margins,
 * aspect ratio, corner radius, and appropriate thumbnail decode size).
 */
enum class GalleryDensityLevel(
    val label: String,
    val portraitPhotoCols: Int,
    val landscapePhotoCols: Int,
    val portraitVideoCols: Int,
    val landscapeVideoCols: Int,
    val spacingDp: Float,
    val horizontalPaddingDp: Float,
    val cornerRadiusDp: Float,
    val photoAspectRatio: Float,
    val videoAspectRatio: Float,
    val thumbSizePx: Int,
    val showWideOverlay: Boolean
) {
    COMPACT(
        label = "Compact",
        portraitPhotoCols = 5,
        landscapePhotoCols = 7,
        portraitVideoCols = 3,
        landscapeVideoCols = 5,
        spacingDp = 2f,
        horizontalPaddingDp = 2f,
        cornerRadiusDp = 3f,
        photoAspectRatio = 1.0f,
        videoAspectRatio = 1.18f,
        thumbSizePx = 220,
        showWideOverlay = false
    ),
    STANDARD(
        label = "Standard",
        portraitPhotoCols = 3,
        landscapePhotoCols = 5,
        portraitVideoCols = 2,
        landscapeVideoCols = 4,
        spacingDp = 4f,
        horizontalPaddingDp = 6f,
        cornerRadiusDp = 8f,
        photoAspectRatio = 1.0f,
        videoAspectRatio = 1.35f,
        thumbSizePx = 360,
        showWideOverlay = false
    ),
    LARGE(
        label = "Large",
        portraitPhotoCols = 2,
        landscapePhotoCols = 4,
        portraitVideoCols = 2,
        landscapeVideoCols = 3,
        spacingDp = 6f,
        horizontalPaddingDp = 8f,
        cornerRadiusDp = 12f,
        photoAspectRatio = 1.06f,
        videoAspectRatio = 1.42f,
        thumbSizePx = 520,
        showWideOverlay = true
    ),
    WIDE(
        label = "Wide",
        portraitPhotoCols = 2,
        landscapePhotoCols = 3,
        portraitVideoCols = 1,
        landscapeVideoCols = 2,
        spacingDp = 3f,
        horizontalPaddingDp = 2f,
        cornerRadiusDp = 6f,
        photoAspectRatio = 1.48f,
        videoAspectRatio = 1.62f,
        thumbSizePx = 720,
        showWideOverlay = true
    ),
    FOCUS(
        label = "Focus",
        portraitPhotoCols = 1,
        landscapePhotoCols = 2,
        portraitVideoCols = 1,
        landscapeVideoCols = 2,
        spacingDp = 4f,
        horizontalPaddingDp = 0f,
        cornerRadiusDp = 4f,
        photoAspectRatio = 1.32f,
        videoAspectRatio = 1.58f,
        thumbSizePx = 960,
        showWideOverlay = true
    );

    fun columnsFor(isVideo: Boolean, isLandscape: Boolean): Int = when {
        isVideo && isLandscape -> landscapeVideoCols
        isVideo -> portraitVideoCols
        isLandscape -> landscapePhotoCols
        else -> portraitPhotoCols
    }

    fun aspectRatioFor(isVideo: Boolean): Float = if (isVideo) videoAspectRatio else photoAspectRatio

    /** Pinch outward -> larger thumbnails (fewer columns), toward [WIDE] and [FOCUS]. */
    fun zoomIn(): GalleryDensityLevel {
        val nextIdx = (ordinal + 1).coerceAtMost(entries.lastIndex)
        return entries[nextIdx]
    }

    /** Pinch inward -> smaller thumbnails (more columns), toward [COMPACT]. */
    fun zoomOut(): GalleryDensityLevel {
        val prevIdx = (ordinal - 1).coerceAtLeast(0)
        return entries[prevIdx]
    }

    fun nextCycle(): GalleryDensityLevel = entries[(ordinal + 1) % entries.size]

    fun toPreferenceColumns(): Int = when (this) {
        COMPACT -> 4
        STANDARD -> 3
        LARGE, WIDE, FOCUS -> 2
    }

    companion object {
        fun fromGridColumns(cols: Int): GalleryDensityLevel = when (cols) {
            in 4..Int.MAX_VALUE -> COMPACT
            3 -> STANDARD
            else -> LARGE
        }
    }
}

sealed interface GalleryGridEntry {
    val entryKey: String

    data class SectionHeader(
        val id: String,
        val title: String,
        val count: Int
    ) : GalleryGridEntry {
        override val entryKey: String = "header_$id"
    }

    data class MediaItem(
        val item: FileItem,
        val mediaIndex: Int
    ) : GalleryGridEntry {
        override val entryKey: String = item.stableKey
    }
}

/**
 * Builds a deduplicated, date-grouped list of gallery grid entries with stable unique keys.
 * Date grouping activates for date-sorted views; non-date sorts (Name/Size) keep a flat grid.
 */
fun buildGalleryGridEntries(
    items: List<FileItem>,
    sortOption: SortOption,
    nowMillis: Long = System.currentTimeMillis()
): List<GalleryGridEntry> {
    if (items.isEmpty()) return emptyList()
    val uniqueItems = items.distinctBy { it.stableKey }
    val groupByDate = sortOption == SortOption.DATE_DESC || sortOption == SortOption.DATE_ASC
    if (!groupByDate) {
        return uniqueItems.mapIndexed { idx, item -> GalleryGridEntry.MediaItem(item, idx) }
    }

    val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val todayYear = nowCal.get(Calendar.YEAR)
    val todayDay = nowCal.get(Calendar.DAY_OF_YEAR)
    val yesterdayCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    val yestYear = yesterdayCal.get(Calendar.YEAR)
    val yestDay = yesterdayCal.get(Calendar.DAY_OF_YEAR)
    val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
    val itemCal = Calendar.getInstance()

    val grouped = LinkedHashMap<String, Pair<String, MutableList<Pair<FileItem, Int>>>>()
    uniqueItems.forEachIndexed { idx, item ->
        val ts = item.lastModifiedMillis
        val (bucketId, bucketTitle) = if (ts <= 0L) {
            "undated" to "Earlier"
        } else {
            itemCal.timeInMillis = ts
            val yr = itemCal.get(Calendar.YEAR)
            val dy = itemCal.get(Calendar.DAY_OF_YEAR)
            when {
                yr == todayYear && dy == todayDay -> "today" to "Today"
                yr == yestYear && dy == yestDay -> "yesterday" to "Yesterday"
                nowMillis - ts in 0L..(6L * 24L * 60L * 60L * 1000L) -> "this_week" to "This Week"
                else -> {
                    val m = itemCal.get(Calendar.MONTH)
                    val label = if (yr == todayYear) {
                        monthFormat.format(Date(ts)).substringBeforeLast(' ')
                    } else {
                        monthFormat.format(Date(ts))
                    }
                    "m_${yr}_${m}" to label
                }
            }
        }
        val bucket = grouped.getOrPut(bucketId) { bucketTitle to mutableListOf() }
        bucket.second.add(item to idx)
    }

    val result = ArrayList<GalleryGridEntry>(uniqueItems.size + grouped.size)
    for ((id, pair) in grouped) {
        result.add(GalleryGridEntry.SectionHeader(id = id, title = pair.first, count = pair.second.size))
        for ((item, mediaIdx) in pair.second) {
            result.add(GalleryGridEntry.MediaItem(item = item, mediaIndex = mediaIdx))
        }
    }
    return result
}

/**
 * Finds the grid entry index of a media item by [stableKey] so scroll position stays anchored
 * across density switches and photo open/return transitions.
 */
fun findGridEntryIndexByKey(entries: List<GalleryGridEntry>, stableKey: String?): Int {
    if (stableKey == null) return -1
    return entries.indexOfFirst { it is GalleryGridEntry.MediaItem && it.item.stableKey == stableKey }
}

/**
 * Given the first visible lazy grid item indices, returns the stableKey of the first visible media
 * item (skipping section headers) for seamless scroll anchoring across density changes.
 */
fun findFirstVisibleMediaKey(
    entries: List<GalleryGridEntry>,
    visibleIndices: List<Int>
): String? {
    for (idx in visibleIndices) {
        val entry = entries.getOrNull(idx)
        if (entry is GalleryGridEntry.MediaItem) return entry.item.stableKey
    }
    return null
}
