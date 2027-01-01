package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.storage.StorageVisibilitySettings
import com.example.model.AccentPreset
import com.example.model.AnimationIntensity
import com.example.model.AppSettings
import com.example.model.CardDensity
import com.example.model.CleanerScanMode
import com.example.model.GlassIntensity
import com.example.model.LandingTab
import com.example.model.MediaSourcePreferences
import com.example.model.MotionPerformanceMode
import com.example.model.SortOption
import com.example.model.SwipeSensitivity
import com.example.model.SwipeSortOption
import com.example.model.ThemeMode
import com.example.model.VaultAccessMethod
import com.example.model.ViewLayout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "universal_files_prefs")

class PreferencesManager(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val GLASS_INTENSITY = stringPreferencesKey("glass_intensity")
        val LIQUID_GLASS_ENABLED = booleanPreferencesKey("liquid_glass_enabled")
        val CARD_DENSITY = stringPreferencesKey("card_density")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val DEFAULT_LAYOUT = stringPreferencesKey("default_layout")
        val DEFAULT_SORT = stringPreferencesKey("default_sort")

        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val ANIMATION_INTENSITY = stringPreferencesKey("animation_intensity")
        val MOTION_PERFORMANCE_MODE = stringPreferencesKey("motion_performance_mode")
        val DEFAULT_LANDING_TAB = stringPreferencesKey("default_landing_tab")
        val CONFIRM_EXIT_CLEANUP = booleanPreferencesKey("confirm_exit_cleanup")

        val DEFAULT_SWIPE_CATEGORY = stringPreferencesKey("default_swipe_category")
        val DEFAULT_SWIPE_SORT = stringPreferencesKey("default_swipe_sort")
        val SWIPE_SENSITIVITY = stringPreferencesKey("swipe_sensitivity")
        val SHOW_SWIPE_FILE_SIZE = booleanPreferencesKey("show_swipe_file_size")
        val SHOW_SWIPE_METADATA = booleanPreferencesKey("show_swipe_metadata")
        val SKIP_REVIEWED_FILES = booleanPreferencesKey("skip_reviewed_files")
        val ENABLE_SWIPE_UNDO = booleanPreferencesKey("enable_swipe_undo")

        val CONFIRM_BEFORE_DELETE = booleanPreferencesKey("confirm_before_delete")
        val PREFER_TRASH = booleanPreferencesKey("prefer_trash")
        val WARN_LARGE_DELETE = booleanPreferencesKey("warn_large_delete")
        val SHOW_PERMANENT_WARNING = booleanPreferencesKey("show_permanent_warning")

        val DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
        val AUTO_ROTATE_VIDEO = booleanPreferencesKey("auto_rotate_video")
        val REMEMBER_PLAYBACK_POS = booleanPreferencesKey("remember_playback_pos")
        val KEEP_SCREEN_AWAKE_VIDEO = booleanPreferencesKey("keep_screen_awake_video")
        val PREFER_SUBTITLES = booleanPreferencesKey("prefer_subtitles")
        val VIDEO_GESTURE_CONTROLS = booleanPreferencesKey("video_gesture_controls")

        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val SHOW_FILE_EXTENSIONS = booleanPreferencesKey("show_file_extensions")
        val CONFIRM_BEFORE_RENAME = booleanPreferencesKey("confirm_before_rename")

        val HIDE_HIDDEN_FILES = booleanPreferencesKey("privacy_hide_hidden_files")
        val HIDE_SYSTEM_FOLDERS = booleanPreferencesKey("privacy_hide_system_folders")
        val HIDE_APP_PRIVATE_DIRS = booleanPreferencesKey("privacy_hide_app_private_dirs")
        val HIDE_CACHE_DIRS = booleanPreferencesKey("privacy_hide_cache_dirs")
        val SHOW_PROTECTED_LOCATIONS = booleanPreferencesKey("privacy_show_protected_locations")
        val CLEANER_SCAN_MODE = stringPreferencesKey("cleaner_scan_mode")

        val TRACK_PLAYBACK_HISTORY = booleanPreferencesKey("media_track_playback_history")
        val BACKGROUND_AUDIO_PLAYBACK = booleanPreferencesKey("media_background_audio")
        val VIDEO_BACKGROUND_AUDIO = booleanPreferencesKey("media_video_background_audio")
        val READER_FONT_SIZE_SP = floatPreferencesKey("reader_font_size_sp")
        val READER_THEME_NAME = stringPreferencesKey("reader_theme_name")
        val VAULT_ACCESS_METHOD = stringPreferencesKey("vault_access_method")
        val TUTORIAL_COMPLETED = booleanPreferencesKey("tutorial_completed")
        val DONT_SHOW_TUTORIAL_AGAIN = booleanPreferencesKey("dont_show_tutorial_again")

        val EXCLUDED_PHOTO_SOURCE_IDS = stringSetPreferencesKey("excluded_photo_source_ids")
        val EXCLUDED_VIDEO_SOURCE_IDS = stringSetPreferencesKey("excluded_video_source_ids")
        val CUSTOM_PHOTO_SAF_URIS = stringSetPreferencesKey("custom_photo_saf_uris")
        val CUSTOM_VIDEO_SAF_URIS = stringSetPreferencesKey("custom_video_saf_uris")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.AMOLED,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let { saved ->
                when (saved) {
                    "VIOLET" -> AccentPreset.PURPLE
                    "TITANIUM" -> AccentPreset.TITANIUM
                    else -> runCatching { AccentPreset.valueOf(saved) }.getOrNull()
                }
            } ?: AccentPreset.BLUE,
            glassIntensity = prefs[Keys.GLASS_INTENSITY]?.let { runCatching { GlassIntensity.valueOf(it) }.getOrNull() } ?: GlassIntensity.BALANCED,
            liquidGlassEnabled = prefs[Keys.LIQUID_GLASS_ENABLED] ?: false,
            cardDensity = prefs[Keys.CARD_DENSITY]?.let { runCatching { CardDensity.valueOf(it) }.getOrNull() } ?: CardDensity.ROUNDED,
            gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 3).coerceIn(2, 4),
            defaultLayout = prefs[Keys.DEFAULT_LAYOUT]?.let { runCatching { ViewLayout.valueOf(it) }.getOrNull() } ?: ViewLayout.GRID,
            defaultSort = prefs[Keys.DEFAULT_SORT]?.let { runCatching { SortOption.valueOf(it) }.getOrNull() } ?: SortOption.DATE_DESC,

            hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
            animationIntensity = prefs[Keys.ANIMATION_INTENSITY]?.let {
                runCatching { AnimationIntensity.valueOf(it) }.getOrNull()
            } ?: AnimationIntensity.BALANCED,
            motionPerformanceMode = prefs[Keys.MOTION_PERFORMANCE_MODE]?.let {
                runCatching { MotionPerformanceMode.valueOf(it) }.getOrNull()
            } ?: MotionPerformanceMode.AUTO,
            defaultLandingTab = prefs[Keys.DEFAULT_LANDING_TAB]?.let { runCatching { LandingTab.valueOf(it) }.getOrNull() } ?: LandingTab.HOME,
            confirmExitCleanup = prefs[Keys.CONFIRM_EXIT_CLEANUP] ?: false,
            tutorialCompleted = prefs[Keys.TUTORIAL_COMPLETED] ?: false,
            dontShowTutorialAgain = prefs[Keys.DONT_SHOW_TUTORIAL_AGAIN] ?: false,

            defaultSwipeCategoryName = prefs[Keys.DEFAULT_SWIPE_CATEGORY] ?: "ALL",
            defaultSwipeSort = prefs[Keys.DEFAULT_SWIPE_SORT]?.let { runCatching { SwipeSortOption.valueOf(it) }.getOrNull() } ?: SwipeSortOption.NEWEST,
            swipeSensitivity = prefs[Keys.SWIPE_SENSITIVITY]?.let { runCatching { SwipeSensitivity.valueOf(it) }.getOrNull() } ?: SwipeSensitivity.MEDIUM,
            showSwipeFileSize = prefs[Keys.SHOW_SWIPE_FILE_SIZE] ?: true,
            showSwipeMetadata = prefs[Keys.SHOW_SWIPE_METADATA] ?: true,
            skipReviewedFiles = prefs[Keys.SKIP_REVIEWED_FILES] ?: true,
            enableSwipeUndo = prefs[Keys.ENABLE_SWIPE_UNDO] ?: true,

            confirmBeforeDelete = prefs[Keys.CONFIRM_BEFORE_DELETE] ?: true,
            preferTrashOverPermanent = prefs[Keys.PREFER_TRASH] ?: true,
            warnLargeFileDelete = prefs[Keys.WARN_LARGE_DELETE] ?: true,
            showPermanentDeleteWarning = prefs[Keys.SHOW_PERMANENT_WARNING] ?: true,

            defaultPlaybackSpeed = prefs[Keys.DEFAULT_PLAYBACK_SPEED] ?: 1.0f,
            autoRotateVideo = prefs[Keys.AUTO_ROTATE_VIDEO] ?: true,
            rememberPlaybackPosition = prefs[Keys.REMEMBER_PLAYBACK_POS] ?: true,
            keepScreenAwakeVideo = prefs[Keys.KEEP_SCREEN_AWAKE_VIDEO] ?: true,
            preferSubtitles = prefs[Keys.PREFER_SUBTITLES] ?: true,
            videoGestureControls = prefs[Keys.VIDEO_GESTURE_CONTROLS] ?: true,
            trackPlaybackHistory = prefs[Keys.TRACK_PLAYBACK_HISTORY] ?: true,
            backgroundAudioPlayback = prefs[Keys.BACKGROUND_AUDIO_PLAYBACK] ?: true,
            videoBackgroundAudio = prefs[Keys.VIDEO_BACKGROUND_AUDIO] ?: false,
            readerFontSizeSp = (prefs[Keys.READER_FONT_SIZE_SP] ?: 16f).coerceIn(12f, 28f),
            readerThemeName = prefs[Keys.READER_THEME_NAME] ?: "AMOLED",

            showHiddenFiles = !(prefs[Keys.HIDE_HIDDEN_FILES] ?: !(prefs[Keys.SHOW_HIDDEN_FILES] ?: false)),
            showFileExtensions = prefs[Keys.SHOW_FILE_EXTENSIONS] ?: true,
            confirmBeforeRename = prefs[Keys.CONFIRM_BEFORE_RENAME] ?: true,
            storageVisibility = StorageVisibilitySettings(
                hideHiddenFiles = prefs[Keys.HIDE_HIDDEN_FILES] ?: !(prefs[Keys.SHOW_HIDDEN_FILES] ?: false),
                hideSystemFolders = prefs[Keys.HIDE_SYSTEM_FOLDERS] ?: true,
                hideAppPrivateDirs = prefs[Keys.HIDE_APP_PRIVATE_DIRS] ?: true,
                hideCacheDirs = prefs[Keys.HIDE_CACHE_DIRS] ?: true,
                showProtectedLocations = prefs[Keys.SHOW_PROTECTED_LOCATIONS] ?: false
            ),
            defaultCleanerScanMode = prefs[Keys.CLEANER_SCAN_MODE]?.let {
                runCatching { CleanerScanMode.valueOf(it) }.getOrNull()
            } ?: CleanerScanMode.ALL_ACCESSIBLE_MEDIA,
            vaultAccessMethod = prefs[Keys.VAULT_ACCESS_METHOD]?.let {
                runCatching { VaultAccessMethod.valueOf(it) }.getOrNull()
            } ?: VaultAccessMethod.LONG_PRESS_HOME_TITLE
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun setAccentPreset(preset: AccentPreset) = context.settingsDataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    suspend fun setGlassIntensity(intensity: GlassIntensity) = context.settingsDataStore.edit { it[Keys.GLASS_INTENSITY] = intensity.name }
    suspend fun setLiquidGlassEnabled(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.LIQUID_GLASS_ENABLED] = enabled }
    suspend fun setCardDensity(density: CardDensity) = context.settingsDataStore.edit { it[Keys.CARD_DENSITY] = density.name }
    suspend fun setGridColumns(cols: Int) = context.settingsDataStore.edit { it[Keys.GRID_COLUMNS] = cols.coerceIn(2, 4) }
    suspend fun setDefaultLayout(layout: ViewLayout) = context.settingsDataStore.edit { it[Keys.DEFAULT_LAYOUT] = layout.name }
    suspend fun setDefaultSort(sort: SortOption) = context.settingsDataStore.edit { it[Keys.DEFAULT_SORT] = sort.name }

    suspend fun setHapticFeedback(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    suspend fun setAnimationsEnabled(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.ANIMATIONS_ENABLED] = enabled }
    suspend fun setAnimationIntensity(intensity: AnimationIntensity) = context.settingsDataStore.edit { it[Keys.ANIMATION_INTENSITY] = intensity.name }
    suspend fun setMotionPerformanceMode(mode: MotionPerformanceMode) = context.settingsDataStore.edit { it[Keys.MOTION_PERFORMANCE_MODE] = mode.name }
    suspend fun setDefaultLandingTab(tab: LandingTab) = context.settingsDataStore.edit { it[Keys.DEFAULT_LANDING_TAB] = tab.name }
    suspend fun setConfirmExitCleanup(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.CONFIRM_EXIT_CLEANUP] = enabled }

    suspend fun setDefaultSwipeCategory(name: String) = context.settingsDataStore.edit { it[Keys.DEFAULT_SWIPE_CATEGORY] = name }
    suspend fun setDefaultSwipeSort(sort: SwipeSortOption) = context.settingsDataStore.edit { it[Keys.DEFAULT_SWIPE_SORT] = sort.name }
    suspend fun setSwipeSensitivity(sens: SwipeSensitivity) = context.settingsDataStore.edit { it[Keys.SWIPE_SENSITIVITY] = sens.name }
    suspend fun setShowSwipeFileSize(show: Boolean) = context.settingsDataStore.edit { it[Keys.SHOW_SWIPE_FILE_SIZE] = show }
    suspend fun setShowSwipeMetadata(show: Boolean) = context.settingsDataStore.edit { it[Keys.SHOW_SWIPE_METADATA] = show }
    suspend fun setSkipReviewedFiles(skip: Boolean) = context.settingsDataStore.edit { it[Keys.SKIP_REVIEWED_FILES] = skip }
    suspend fun setEnableSwipeUndo(enable: Boolean) = context.settingsDataStore.edit { it[Keys.ENABLE_SWIPE_UNDO] = enable }

    suspend fun setConfirmBeforeDelete(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.CONFIRM_BEFORE_DELETE] = enabled }
    suspend fun setPreferTrash(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.PREFER_TRASH] = enabled }
    suspend fun setWarnLargeFileDelete(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.WARN_LARGE_DELETE] = enabled }
    suspend fun setShowPermanentDeleteWarning(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.SHOW_PERMANENT_WARNING] = enabled }

    suspend fun setDefaultPlaybackSpeed(speed: Float) = context.settingsDataStore.edit { it[Keys.DEFAULT_PLAYBACK_SPEED] = speed }
    suspend fun setAutoRotateVideo(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.AUTO_ROTATE_VIDEO] = enabled }
    suspend fun setRememberPlaybackPosition(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.REMEMBER_PLAYBACK_POS] = enabled }
    suspend fun setKeepScreenAwakeVideo(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.KEEP_SCREEN_AWAKE_VIDEO] = enabled }
    suspend fun setPreferSubtitles(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.PREFER_SUBTITLES] = enabled }
    suspend fun setVideoGestureControls(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.VIDEO_GESTURE_CONTROLS] = enabled }
    suspend fun setTrackPlaybackHistory(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.TRACK_PLAYBACK_HISTORY] = enabled }
    suspend fun setBackgroundAudioPlayback(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.BACKGROUND_AUDIO_PLAYBACK] = enabled }
    suspend fun setVideoBackgroundAudio(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.VIDEO_BACKGROUND_AUDIO] = enabled }
    suspend fun setReaderFontSizeSp(sizeSp: Float) = context.settingsDataStore.edit { it[Keys.READER_FONT_SIZE_SP] = sizeSp.coerceIn(12f, 28f) }
    suspend fun setReaderThemeName(themeName: String) = context.settingsDataStore.edit { it[Keys.READER_THEME_NAME] = themeName }

    suspend fun setShowHiddenFiles(enabled: Boolean) = context.settingsDataStore.edit {
        it[Keys.SHOW_HIDDEN_FILES] = enabled
        it[Keys.HIDE_HIDDEN_FILES] = !enabled
    }
    suspend fun setShowFileExtensions(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.SHOW_FILE_EXTENSIONS] = enabled }
    suspend fun setConfirmBeforeRename(enabled: Boolean) = context.settingsDataStore.edit { it[Keys.CONFIRM_BEFORE_RENAME] = enabled }

    suspend fun setHideHiddenFiles(hide: Boolean) = context.settingsDataStore.edit {
        it[Keys.HIDE_HIDDEN_FILES] = hide
        it[Keys.SHOW_HIDDEN_FILES] = !hide
    }
    suspend fun setHideSystemFolders(hide: Boolean) = context.settingsDataStore.edit { it[Keys.HIDE_SYSTEM_FOLDERS] = hide }
    suspend fun setHideAppPrivateDirs(hide: Boolean) = context.settingsDataStore.edit { it[Keys.HIDE_APP_PRIVATE_DIRS] = hide }
    suspend fun setHideCacheDirs(hide: Boolean) = context.settingsDataStore.edit { it[Keys.HIDE_CACHE_DIRS] = hide }
    suspend fun setShowProtectedLocations(show: Boolean) = context.settingsDataStore.edit { it[Keys.SHOW_PROTECTED_LOCATIONS] = show }
    suspend fun setDefaultCleanerScanMode(mode: CleanerScanMode) = context.settingsDataStore.edit { it[Keys.CLEANER_SCAN_MODE] = mode.name }
    suspend fun setVaultAccessMethod(method: VaultAccessMethod) = context.settingsDataStore.edit { it[Keys.VAULT_ACCESS_METHOD] = method.name }

    suspend fun setTutorialCompleted(completed: Boolean) = context.settingsDataStore.edit { it[Keys.TUTORIAL_COMPLETED] = completed }
    suspend fun setDontShowTutorialAgain(dontShow: Boolean) = context.settingsDataStore.edit { it[Keys.DONT_SHOW_TUTORIAL_AGAIN] = dontShow }
    val mediaSourcePrefsFlow: Flow<MediaSourcePreferences> = context.settingsDataStore.data.map { prefs ->
        MediaSourcePreferences(
            excludedPhotoFolderIds = prefs[Keys.EXCLUDED_PHOTO_SOURCE_IDS] ?: emptySet(),
            excludedVideoFolderIds = prefs[Keys.EXCLUDED_VIDEO_SOURCE_IDS] ?: emptySet(),
            customPhotoSafUris = prefs[Keys.CUSTOM_PHOTO_SAF_URIS] ?: emptySet(),
            customVideoSafUris = prefs[Keys.CUSTOM_VIDEO_SAF_URIS] ?: emptySet()
        )
    }

    suspend fun setExcludedPhotoSourceIds(ids: Set<String>) = context.settingsDataStore.edit {
        it[Keys.EXCLUDED_PHOTO_SOURCE_IDS] = ids
    }

    suspend fun setExcludedVideoSourceIds(ids: Set<String>) = context.settingsDataStore.edit {
        it[Keys.EXCLUDED_VIDEO_SOURCE_IDS] = ids
    }

    suspend fun setCustomPhotoSafUris(uris: Set<String>) = context.settingsDataStore.edit {
        it[Keys.CUSTOM_PHOTO_SAF_URIS] = uris
    }

    suspend fun setCustomVideoSafUris(uris: Set<String>) = context.settingsDataStore.edit {
        it[Keys.CUSTOM_VIDEO_SAF_URIS] = uris
    }

    suspend fun resetTutorial() = context.settingsDataStore.edit {
        it[Keys.TUTORIAL_COMPLETED] = false
        it[Keys.DONT_SHOW_TUTORIAL_AGAIN] = false
    }
}
