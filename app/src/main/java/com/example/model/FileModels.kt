package com.example.model

import android.net.Uri

enum class FileCategory(val label: String) {
    IMAGE("Images"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    DOCUMENT("Documents"),
    ARCHIVE("Archives"),
    CODE("Code"),
    APK("Apps"),
    FOLDER("Folders"),
    OTHER("Other")
}

enum class FileSource {
    MEDIA_STORE_IMAGE,
    MEDIA_STORE_VIDEO,
    MEDIA_STORE_AUDIO,
    MEDIA_STORE_FILE,
    LOCAL_FILE,
    SAF_DOCUMENT
}

enum class PlaybackSource {
    INTERNAL,
    EXTERNAL
}

enum class SortOption(val label: String) {
    DATE_DESC("Newest first"),
    DATE_ASC("Oldest first"),
    SIZE_DESC("Largest first"),
    SIZE_ASC("Smallest first"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)")
}

enum class ViewLayout(val label: String) {
    GRID("Grid"),
    LIST("List")
}

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    AMOLED("AMOLED"),
    LIGHT("Light")
}

enum class AccentPreset(val label: String) {
    RED("Red"),
    ORANGE("Orange"),
    GREEN("Green"),
    CYAN("Cyan"),
    BLUE("Blue"),
    PURPLE("Purple"),
    PINK("Pink"),
    TITANIUM("Titanium")
}

enum class GlassIntensity(val label: String) {
    SUBTLE("Subtle"),
    BALANCED("Balanced"),
    LIQUID("Liquid")
}

enum class CardDensity(val label: String) {
    ROUNDED("Rounded"),
    COMPACT("Compact")
}

enum class LandingTab(val label: String, val route: String) {
    HOME("Home", "home"),
    CLEAN("Swipe Cleaner", "clean"),
    GALLERY("Media Gallery", "gallery"),
    FILES("File Explorer", "files")
}

enum class SwipeSensitivity(val label: String, val thresholdPx: Float) {
    LOW("Low", 310f),
    MEDIUM("Normal", 230f),
    HIGH("High", 160f)
}

enum class SwipeSortOption(val label: String) {
    LARGEST("Largest first"),
    SMALLEST("Smallest first"),
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    ALPHA("Alphabetical"),
    FILE_TYPE("File type")
}

enum class SizeFilter(val label: String, val minBytes: Long) {
    ANY("Any size", 0L),
    OVER_1MB("> 1 MB", 1L * 1024 * 1024),
    OVER_10MB("> 10 MB", 10L * 1024 * 1024),
    OVER_50MB("> 50 MB", 50L * 1024 * 1024),
    OVER_100MB("> 100 MB", 100L * 1024 * 1024)
}

enum class DateFilter(val label: String, val maxAgeDays: Int?) {
    ANY("Any date", null),
    TODAY("Today", 1),
    LAST_7_DAYS("Last 7 days", 7),
    LAST_30_DAYS("Last 30 days", 30),
    OLDER_6_MONTHS("Older than 6 mo", -180)
}

data class FileItem(
    val id: String,
    val name: String,
    val uri: Uri,
    val path: String?,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val mimeType: String,
    val extension: String,
    val category: FileCategory,
    val source: FileSource,
    val isDirectory: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val durationMillis: Long = 0L,
    val bucketName: String? = null,
    val mediaStoreId: Long? = null,
    val isTrashed: Boolean = false,
    val trashExpiresAtMillis: Long = 0L
) {
    val stableKey: String get() = "${source.name}:$id:$uri"
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else ""
}

data class StorageStats(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val imageCount: Int = 0,
    val imageBytes: Long = 0L,
    val videoCount: Int = 0,
    val videoBytes: Long = 0L,
    val audioCount: Int = 0,
    val audioBytes: Long = 0L,
    val documentCount: Int = 0,
    val documentBytes: Long = 0L,
    val archiveCount: Int = 0,
    val archiveBytes: Long = 0L,
    val otherCount: Int = 0,
    val otherBytes: Long = 0L
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class DeletionPlan(
    val items: List<FileItem>,
    val moveToTrash: Boolean,
    val supportsTrashForAll: Boolean,
    val permanentCount: Int,
    val trashableCount: Int
) {
    val totalCount: Int get() = items.size
    val totalBytes: Long get() = items.sumOf { it.sizeBytes }
    val categoryBreakdown: Map<FileCategory, Int>
        get() = items.groupingBy { it.category }.eachCount()
}

data class DuplicateGroup(
    val id: String,
    val sizeBytes: Long,
    val hashPreview: String,
    val items: List<FileItem>
) {
    val reclaimableBytes: Long get() = sizeBytes * (items.size - 1).coerceAtLeast(0)
}

data class FolderStorageUsage(
    val path: String,
    val name: String,
    val fileCount: Int,
    val totalBytes: Long
)

data class SmartScanResult(
    val largeFiles: List<FileItem> = emptyList(),
    val oldFiles: List<FileItem> = emptyList(),
    val duplicateImages: List<DuplicateGroup> = emptyList(),
    val duplicateVideos: List<DuplicateGroup> = emptyList(),
    val emptyFolders: List<FileItem> = emptyList(),
    val downloads: List<FileItem> = emptyList(),
    val similarImages: List<DuplicateGroup> = emptyList(),
    val folderUsages: List<FolderStorageUsage> = emptyList(),
    val potentialSavingsBytes: Long = 0L,
    val scannedAtMillis: Long = 0L,
    val isScanning: Boolean = false
)

enum class VaultAccessMethod(val label: String, val description: String) {
    LONG_PRESS_HOME_TITLE("Long-press SLYDE", "Press and hold the SLYDE title on Home"),
    TRIPLE_TAP_HOME_TITLE("Triple-tap SLYDE", "Tap the SLYDE title on Home 3 times quickly"),
    DOUBLE_TAP_SETTINGS_HEADER("Double-tap Settings", "Tap the SLYDE card at the top of Settings twice"),
    SETTINGS_ONLY("Settings only", "Open only from this Settings section")
}

enum class AnimationIntensity(val label: String, val description: String) {
    MINIMAL("Minimal", "Fast, restrained micro-transitions"),
    BALANCED("Balanced", "Natural springs and smooth scroll depth"),
    EXPRESSIVE("Expressive", "Livelier springs and richer depth curves")
}

enum class MotionPerformanceMode(val label: String, val shortLabel: String, val description: String) {
    AUTO("Auto (Recommended)", "Auto", "Follows your device's adaptive refresh rate"),
    SMOOTH_60("Smooth (60 FPS target)", "60 FPS", "Consistent 60 Hz frame pacing"),
    HIGH_REFRESH("High Refresh (90/120 Hz where supported)", "90/120 Hz", "Prefers highest supported display rate"),
    BATTERY_SAVER("Battery Saver", "Battery", "Reduces decorative motion and targets lower Hz")
}

data class AppSettings(
    // Appearance
    val themeMode: ThemeMode = ThemeMode.AMOLED,
    val accentPreset: AccentPreset = AccentPreset.BLUE,
    val glassIntensity: GlassIntensity = GlassIntensity.BALANCED,
    val liquidGlassEnabled: Boolean = false,
    val cardDensity: CardDensity = CardDensity.ROUNDED,
    val gridColumns: Int = 3,
    val defaultLayout: ViewLayout = ViewLayout.GRID,
    val defaultSort: SortOption = SortOption.DATE_DESC,
    // General & Motion
    val hapticFeedbackEnabled: Boolean = true,
    val animationsEnabled: Boolean = true,
    val animationIntensity: AnimationIntensity = AnimationIntensity.BALANCED,
    val motionPerformanceMode: MotionPerformanceMode = MotionPerformanceMode.AUTO,
    val defaultLandingTab: LandingTab = LandingTab.HOME,
    val confirmExitCleanup: Boolean = false,
    val tutorialCompleted: Boolean = false,
    val dontShowTutorialAgain: Boolean = false,
    // Cleaner
    val defaultSwipeCategoryName: String = "ALL",
    val defaultSwipeSort: SwipeSortOption = SwipeSortOption.NEWEST,
    val swipeSensitivity: SwipeSensitivity = SwipeSensitivity.MEDIUM,
    val showSwipeFileSize: Boolean = true,
    val showSwipeMetadata: Boolean = true,
    val skipReviewedFiles: Boolean = true,
    val enableSwipeUndo: Boolean = true,
    // Deletion
    val confirmBeforeDelete: Boolean = true,
    val preferTrashOverPermanent: Boolean = true,
    val warnLargeFileDelete: Boolean = true,
    val showPermanentDeleteWarning: Boolean = true,
    // Video & Universal Media Player
    val defaultPlaybackSpeed: Float = 1.0f,
    val autoRotateVideo: Boolean = true,
    val rememberPlaybackPosition: Boolean = true,
    val keepScreenAwakeVideo: Boolean = true,
    val preferSubtitles: Boolean = true,
    val videoGestureControls: Boolean = true,
    val trackPlaybackHistory: Boolean = true,
    val backgroundAudioPlayback: Boolean = true,
    val videoBackgroundAudio: Boolean = false,
    val readerFontSizeSp: Float = 16f,
    val readerThemeName: String = "AMOLED",
    // Files & Storage Visibility
    val showHiddenFiles: Boolean = false,
    val showFileExtensions: Boolean = true,
    val confirmBeforeRename: Boolean = true,
    val storageVisibility: com.example.data.storage.StorageVisibilitySettings = com.example.data.storage.StorageVisibilitySettings(),
    val defaultCleanerScanMode: CleanerScanMode = CleanerScanMode.ALL_ACCESSIBLE_MEDIA,
    // Hidden Private Vault access trigger (never bypasses authentication)
    val vaultAccessMethod: VaultAccessMethod = VaultAccessMethod.LONG_PRESS_HOME_TITLE
)

data class StoragePermissionsState(
    val hasMediaImages: Boolean = false,
    val hasMediaVideos: Boolean = false,
    val hasMediaAudio: Boolean = false,
    val hasPartialVisual: Boolean = false,
    val hasAllFilesAccess: Boolean = false,
    val isAndroid13OrNewer: Boolean = false,
    val isAndroid11OrNewer: Boolean = false
) {
    val hasAnyMediaAccess: Boolean
        get() = hasMediaImages || hasMediaVideos || hasMediaAudio || hasPartialVisual || hasAllFilesAccess
    val hasFullMediaAccess: Boolean
        get() = (hasMediaImages && hasMediaVideos && hasMediaAudio) || hasAllFilesAccess
}

enum class PendingFileAction {
    COPY,
    MOVE
}

data class BrowserLocation(
    val title: String,
    val path: String? = null,
    val safTreeUri: Uri? = null,
    val safDocumentUri: Uri? = null
) {
    val isSaf: Boolean get() = safDocumentUri != null || safTreeUri != null
}
