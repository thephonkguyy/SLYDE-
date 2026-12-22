package com.example.notifications

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Calendar

private val Context.notificationsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "slyde_notifications_prefs"
)

data class StoredStorageState(
    val level: StorageAlertLevel,
    val freeBytes: Long
)

class NotificationPreferencesStore(private val context: Context) {

    private object Keys {
        val ALL_ENABLED = booleanPreferencesKey("all_enabled")

        val STORAGE_ENABLED = booleanPreferencesKey("storage_enabled")
        val CLEANUP_ENABLED = booleanPreferencesKey("cleanup_enabled")
        val TRASH_ENABLED = booleanPreferencesKey("trash_enabled")
        val FILE_OPS_ENABLED = booleanPreferencesKey("file_ops_enabled")
        val VAULT_ENABLED = booleanPreferencesKey("vault_enabled")
        val MEDIA_ENABLED = booleanPreferencesKey("media_enabled")
        val BG_TASKS_ENABLED = booleanPreferencesKey("bg_tasks_enabled")
        val SYSTEM_ENABLED = booleanPreferencesKey("system_enabled")

        val LOW_THRESHOLD_PCT = intPreferencesKey("low_threshold_pct")
        val CRITICAL_THRESHOLD_PCT = intPreferencesKey("critical_threshold_pct")
        val STORAGE_RECOVERED = booleanPreferencesKey("storage_recovered")
        val LARGE_FILES_FOUND = booleanPreferencesKey("large_files_found")

        val LARGE_VIDEO_SUGGESTIONS = booleanPreferencesKey("large_video_suggestions")
        val DOWNLOADS_REMINDERS = booleanPreferencesKey("downloads_reminders")
        val SCREENSHOT_SUGGESTIONS = booleanPreferencesKey("screenshot_suggestions")
        val OLD_FILE_REMINDERS = booleanPreferencesKey("old_file_reminders")
        val UNFINISHED_SWIPE_REMINDER = booleanPreferencesKey("unfinished_swipe_reminder")
        val CLEANUP_FREQUENCY = stringPreferencesKey("cleanup_frequency")

        val PENDING_DELETE_REMINDERS = booleanPreferencesKey("pending_delete_reminders")
        val FAILED_DELETE_ALERTS = booleanPreferencesKey("failed_delete_alerts")
        val CLEANUP_COMPLETION_MESSAGES = booleanPreferencesKey("cleanup_completion_messages")
        val RETRY_NOTIFICATIONS = booleanPreferencesKey("retry_notifications")

        val IMPORT_PROGRESS = booleanPreferencesKey("import_progress")
        val SAVE_COMPLETION = booleanPreferencesKey("save_completion")
        val COPY_MOVE_COMPLETION = booleanPreferencesKey("copy_move_completion")
        val FAILED_OP_ALERTS = booleanPreferencesKey("failed_op_alerts")

        val VAULT_AUTO_LOCK = booleanPreferencesKey("vault_auto_lock")
        val VAULT_SECURITY_CHANGE = booleanPreferencesKey("vault_security_change")
        val VAULT_AUTH_UPDATE = booleanPreferencesKey("vault_auth_update")
        val VAULT_RECOVERY_CHANGE = booleanPreferencesKey("vault_recovery_change")
        val VAULT_PRIVACY_MODE = stringPreferencesKey("vault_privacy_mode")

        val MEDIA_VISIBLE = booleanPreferencesKey("media_visible")
        val MEDIA_CONTROLS = booleanPreferencesKey("media_controls")
        val MEDIA_LOCK_SCREEN = booleanPreferencesKey("media_lock_screen")

        val SCAN_PROGRESS = booleanPreferencesKey("scan_progress")
        val ANALYSIS_COMPLETION = booleanPreferencesKey("analysis_completion")
        val FAILED_BG_OPS = booleanPreferencesKey("failed_bg_ops")

        val QUIET_ENABLED = booleanPreferencesKey("quiet_enabled")
        val QUIET_START_MIN = intPreferencesKey("quiet_start_min")
        val QUIET_END_MIN = intPreferencesKey("quiet_end_min")
        val QUIET_DAYS = stringSetPreferencesKey("quiet_days")

        val LOCK_SCREEN_VISIBILITY = stringPreferencesKey("lock_screen_visibility")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val GROUPING_ENABLED = booleanPreferencesKey("grouping_enabled")
        val SHOW_PREVIEWS = booleanPreferencesKey("show_previews")
        val COOLDOWN_MINUTES = intPreferencesKey("cooldown_minutes")

        // Runtime tracking
        val LAST_STORAGE_LEVEL = stringPreferencesKey("last_storage_level")
        val LAST_STORAGE_FREE_BYTES = longPreferencesKey("last_storage_free_bytes")
        val COOLDOWN_ENTRIES = stringSetPreferencesKey("cooldown_entries")
        val PERMISSION_PROMPTED_ONCE = booleanPreferencesKey("permission_prompted_once")
    }

    private val defaultDaysSet = setOf(
        Calendar.SUNDAY,
        Calendar.MONDAY,
        Calendar.TUESDAY,
        Calendar.WEDNESDAY,
        Calendar.THURSDAY,
        Calendar.FRIDAY,
        Calendar.SATURDAY
    )

    val preferencesFlow: Flow<NotificationPreferences> = context.notificationsDataStore.data.map { p ->
        val days = p[Keys.QUIET_DAYS]
            ?.mapNotNull { it.toIntOrNull() }
            ?.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
            ?.toSet()
            ?: defaultDaysSet

        NotificationPreferences(
            allNotificationsEnabled = p[Keys.ALL_ENABLED] ?: true,
            storageAlertsEnabled = p[Keys.STORAGE_ENABLED] ?: true,
            cleanupSuggestionsEnabled = p[Keys.CLEANUP_ENABLED] ?: true,
            trashNotificationsEnabled = p[Keys.TRASH_ENABLED] ?: true,
            fileOperationsEnabled = p[Keys.FILE_OPS_ENABLED] ?: true,
            vaultSecurityEnabled = p[Keys.VAULT_ENABLED] ?: true,
            mediaPlaybackEnabled = p[Keys.MEDIA_ENABLED] ?: true,
            backgroundTasksEnabled = p[Keys.BG_TASKS_ENABLED] ?: true,
            systemUpdatesEnabled = p[Keys.SYSTEM_ENABLED] ?: true,
            lowStorageThresholdPercent = (p[Keys.LOW_THRESHOLD_PCT] ?: 15).coerceIn(5, 40),
            criticalStorageThresholdPercent = (p[Keys.CRITICAL_THRESHOLD_PCT] ?: 5).coerceIn(1, 20),
            storageRecoveredEnabled = p[Keys.STORAGE_RECOVERED] ?: true,
            largeFilesDiscoveredEnabled = p[Keys.LARGE_FILES_FOUND] ?: true,
            largeVideoSuggestions = p[Keys.LARGE_VIDEO_SUGGESTIONS] ?: true,
            downloadsReminders = p[Keys.DOWNLOADS_REMINDERS] ?: true,
            screenshotSuggestions = p[Keys.SCREENSHOT_SUGGESTIONS] ?: true,
            oldFileReminders = p[Keys.OLD_FILE_REMINDERS] ?: true,
            unfinishedSwipeReminder = p[Keys.UNFINISHED_SWIPE_REMINDER] ?: true,
            cleanupReminderFrequency = p[Keys.CLEANUP_FREQUENCY]
                ?.let { runCatching { ReminderFrequency.valueOf(it) }.getOrNull() }
                ?: ReminderFrequency.EVERY_3_DAYS,
            pendingDeletionReminders = p[Keys.PENDING_DELETE_REMINDERS] ?: true,
            failedDeletionAlerts = p[Keys.FAILED_DELETE_ALERTS] ?: true,
            cleanupCompletionMessages = p[Keys.CLEANUP_COMPLETION_MESSAGES] ?: true,
            retryNotifications = p[Keys.RETRY_NOTIFICATIONS] ?: true,
            importProgressEnabled = p[Keys.IMPORT_PROGRESS] ?: true,
            saveCompletionEnabled = p[Keys.SAVE_COMPLETION] ?: true,
            copyMoveCompletionEnabled = p[Keys.COPY_MOVE_COMPLETION] ?: true,
            failedOperationAlerts = p[Keys.FAILED_OP_ALERTS] ?: true,
            vaultAutoLockAlerts = p[Keys.VAULT_AUTO_LOCK] ?: true,
            vaultSecurityChangeAlerts = p[Keys.VAULT_SECURITY_CHANGE] ?: true,
            vaultAuthMethodUpdateAlerts = p[Keys.VAULT_AUTH_UPDATE] ?: true,
            vaultRecoveryChangeAlerts = p[Keys.VAULT_RECOVERY_CHANGE] ?: true,
            vaultPrivacyMode = p[Keys.VAULT_PRIVACY_MODE]
                ?.let { runCatching { VaultNotificationPrivacy.valueOf(it) }.getOrNull() }
                ?: VaultNotificationPrivacy.DISCREET,
            mediaNotificationVisible = p[Keys.MEDIA_VISIBLE] ?: true,
            mediaControlsEnabled = p[Keys.MEDIA_CONTROLS] ?: true,
            mediaLockScreenControls = p[Keys.MEDIA_LOCK_SCREEN] ?: true,
            scanProgressEnabled = p[Keys.SCAN_PROGRESS] ?: true,
            analysisCompletionEnabled = p[Keys.ANALYSIS_COMPLETION] ?: true,
            failedBackgroundOpsEnabled = p[Keys.FAILED_BG_OPS] ?: true,
            quietHoursEnabled = p[Keys.QUIET_ENABLED] ?: false,
            quietHoursStartMinutes = (p[Keys.QUIET_START_MIN] ?: (22 * 60)).coerceIn(0, 23 * 60 + 59),
            quietHoursEndMinutes = (p[Keys.QUIET_END_MIN] ?: (7 * 60)).coerceIn(0, 23 * 60 + 59),
            quietHoursDays = days,
            lockScreenVisibility = p[Keys.LOCK_SCREEN_VISIBILITY]
                ?.let { runCatching { LockScreenVisibility.valueOf(it) }.getOrNull() }
                ?: LockScreenVisibility.PRIVATE,
            soundEnabled = p[Keys.SOUND_ENABLED] ?: true,
            vibrationEnabled = p[Keys.VIBRATION_ENABLED] ?: true,
            groupingEnabled = p[Keys.GROUPING_ENABLED] ?: true,
            showPreviews = p[Keys.SHOW_PREVIEWS] ?: true,
            cooldownMinutes = (p[Keys.COOLDOWN_MINUTES] ?: 60).coerceIn(5, 720)
        )
    }

    val hasPromptedPermissionFlow: Flow<Boolean> = context.notificationsDataStore.data.map {
        it[Keys.PERMISSION_PROMPTED_ONCE] ?: false
    }

    suspend fun getPreferences(): NotificationPreferences = preferencesFlow.first()

    suspend fun markPermissionPrompted() {
        context.notificationsDataStore.edit { it[Keys.PERMISSION_PROMPTED_ONCE] = true }
    }

    suspend fun update(transform: (NotificationPreferences) -> NotificationPreferences) {
        context.notificationsDataStore.edit { p ->
            val current = readFromPreferences(p)
            val updated = transform(current)
            writeToPreferences(p, updated)
        }
    }

    suspend fun getLastStorageState(): StoredStorageState {
        val p = context.notificationsDataStore.data.first()
        val level = p[Keys.LAST_STORAGE_LEVEL]
            ?.let { runCatching { StorageAlertLevel.valueOf(it) }.getOrNull() }
            ?: StorageAlertLevel.NORMAL
        val freeBytes = p[Keys.LAST_STORAGE_FREE_BYTES] ?: -1L
        return StoredStorageState(level, freeBytes)
    }

    suspend fun saveStorageState(level: StorageAlertLevel, freeBytes: Long) {
        context.notificationsDataStore.edit { p ->
            p[Keys.LAST_STORAGE_LEVEL] = level.name
            p[Keys.LAST_STORAGE_FREE_BYTES] = freeBytes
        }
    }

    suspend fun getLastSentMillis(dedupKey: String): Long {
        val entries = context.notificationsDataStore.data.first()[Keys.COOLDOWN_ENTRIES] ?: return 0L
        val prefix = "$dedupKey|"
        val match = entries.firstOrNull { it.startsWith(prefix) } ?: return 0L
        return match.substringAfter('|').toLongOrNull() ?: 0L
    }

    suspend fun recordSentMillis(dedupKey: String, nowMillis: Long) {
        context.notificationsDataStore.edit { p ->
            val existing = (p[Keys.COOLDOWN_ENTRIES] ?: emptySet())
                .filterNot { it.startsWith("$dedupKey|") }
                .toMutableSet()
            existing.add("$dedupKey|$nowMillis")
            // Keep bounded so DataStore stays tiny.
            if (existing.size > 120) {
                val sorted = existing.sortedByDescending { it.substringAfter('|').toLongOrNull() ?: 0L }
                p[Keys.COOLDOWN_ENTRIES] = sorted.take(100).toSet()
            } else {
                p[Keys.COOLDOWN_ENTRIES] = existing
            }
        }
    }

    suspend fun clearCooldowns() {
        context.notificationsDataStore.edit { p ->
            p.remove(Keys.COOLDOWN_ENTRIES)
        }
    }

    private fun readFromPreferences(p: Preferences): NotificationPreferences {
        val days = p[Keys.QUIET_DAYS]
            ?.mapNotNull { it.toIntOrNull() }
            ?.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
            ?.toSet()
            ?: defaultDaysSet

        return NotificationPreferences(
            allNotificationsEnabled = p[Keys.ALL_ENABLED] ?: true,
            storageAlertsEnabled = p[Keys.STORAGE_ENABLED] ?: true,
            cleanupSuggestionsEnabled = p[Keys.CLEANUP_ENABLED] ?: true,
            trashNotificationsEnabled = p[Keys.TRASH_ENABLED] ?: true,
            fileOperationsEnabled = p[Keys.FILE_OPS_ENABLED] ?: true,
            vaultSecurityEnabled = p[Keys.VAULT_ENABLED] ?: true,
            mediaPlaybackEnabled = p[Keys.MEDIA_ENABLED] ?: true,
            backgroundTasksEnabled = p[Keys.BG_TASKS_ENABLED] ?: true,
            systemUpdatesEnabled = p[Keys.SYSTEM_ENABLED] ?: true,
            lowStorageThresholdPercent = (p[Keys.LOW_THRESHOLD_PCT] ?: 15).coerceIn(5, 40),
            criticalStorageThresholdPercent = (p[Keys.CRITICAL_THRESHOLD_PCT] ?: 5).coerceIn(1, 20),
            storageRecoveredEnabled = p[Keys.STORAGE_RECOVERED] ?: true,
            largeFilesDiscoveredEnabled = p[Keys.LARGE_FILES_FOUND] ?: true,
            largeVideoSuggestions = p[Keys.LARGE_VIDEO_SUGGESTIONS] ?: true,
            downloadsReminders = p[Keys.DOWNLOADS_REMINDERS] ?: true,
            screenshotSuggestions = p[Keys.SCREENSHOT_SUGGESTIONS] ?: true,
            oldFileReminders = p[Keys.OLD_FILE_REMINDERS] ?: true,
            unfinishedSwipeReminder = p[Keys.UNFINISHED_SWIPE_REMINDER] ?: true,
            cleanupReminderFrequency = p[Keys.CLEANUP_FREQUENCY]
                ?.let { runCatching { ReminderFrequency.valueOf(it) }.getOrNull() }
                ?: ReminderFrequency.EVERY_3_DAYS,
            pendingDeletionReminders = p[Keys.PENDING_DELETE_REMINDERS] ?: true,
            failedDeletionAlerts = p[Keys.FAILED_DELETE_ALERTS] ?: true,
            cleanupCompletionMessages = p[Keys.CLEANUP_COMPLETION_MESSAGES] ?: true,
            retryNotifications = p[Keys.RETRY_NOTIFICATIONS] ?: true,
            importProgressEnabled = p[Keys.IMPORT_PROGRESS] ?: true,
            saveCompletionEnabled = p[Keys.SAVE_COMPLETION] ?: true,
            copyMoveCompletionEnabled = p[Keys.COPY_MOVE_COMPLETION] ?: true,
            failedOperationAlerts = p[Keys.FAILED_OP_ALERTS] ?: true,
            vaultAutoLockAlerts = p[Keys.VAULT_AUTO_LOCK] ?: true,
            vaultSecurityChangeAlerts = p[Keys.VAULT_SECURITY_CHANGE] ?: true,
            vaultAuthMethodUpdateAlerts = p[Keys.VAULT_AUTH_UPDATE] ?: true,
            vaultRecoveryChangeAlerts = p[Keys.VAULT_RECOVERY_CHANGE] ?: true,
            vaultPrivacyMode = p[Keys.VAULT_PRIVACY_MODE]
                ?.let { runCatching { VaultNotificationPrivacy.valueOf(it) }.getOrNull() }
                ?: VaultNotificationPrivacy.DISCREET,
            mediaNotificationVisible = p[Keys.MEDIA_VISIBLE] ?: true,
            mediaControlsEnabled = p[Keys.MEDIA_CONTROLS] ?: true,
            mediaLockScreenControls = p[Keys.MEDIA_LOCK_SCREEN] ?: true,
            scanProgressEnabled = p[Keys.SCAN_PROGRESS] ?: true,
            analysisCompletionEnabled = p[Keys.ANALYSIS_COMPLETION] ?: true,
            failedBackgroundOpsEnabled = p[Keys.FAILED_BG_OPS] ?: true,
            quietHoursEnabled = p[Keys.QUIET_ENABLED] ?: false,
            quietHoursStartMinutes = (p[Keys.QUIET_START_MIN] ?: (22 * 60)).coerceIn(0, 23 * 60 + 59),
            quietHoursEndMinutes = (p[Keys.QUIET_END_MIN] ?: (7 * 60)).coerceIn(0, 23 * 60 + 59),
            quietHoursDays = days,
            lockScreenVisibility = p[Keys.LOCK_SCREEN_VISIBILITY]
                ?.let { runCatching { LockScreenVisibility.valueOf(it) }.getOrNull() }
                ?: LockScreenVisibility.PRIVATE,
            soundEnabled = p[Keys.SOUND_ENABLED] ?: true,
            vibrationEnabled = p[Keys.VIBRATION_ENABLED] ?: true,
            groupingEnabled = p[Keys.GROUPING_ENABLED] ?: true,
            showPreviews = p[Keys.SHOW_PREVIEWS] ?: true,
            cooldownMinutes = (p[Keys.COOLDOWN_MINUTES] ?: 60).coerceIn(5, 720)
        )
    }

    private fun writeToPreferences(p: MutablePreferences, u: NotificationPreferences) {
        p[Keys.ALL_ENABLED] = u.allNotificationsEnabled
        p[Keys.STORAGE_ENABLED] = u.storageAlertsEnabled
        p[Keys.CLEANUP_ENABLED] = u.cleanupSuggestionsEnabled
        p[Keys.TRASH_ENABLED] = u.trashNotificationsEnabled
        p[Keys.FILE_OPS_ENABLED] = u.fileOperationsEnabled
        p[Keys.VAULT_ENABLED] = u.vaultSecurityEnabled
        p[Keys.MEDIA_ENABLED] = u.mediaPlaybackEnabled
        p[Keys.BG_TASKS_ENABLED] = u.backgroundTasksEnabled
        p[Keys.SYSTEM_ENABLED] = u.systemUpdatesEnabled
        val safeCrit = u.criticalStorageThresholdPercent.coerceIn(1, 20)
        val safeLow = u.lowStorageThresholdPercent.coerceIn(safeCrit + 1, 40)
        p[Keys.CRITICAL_THRESHOLD_PCT] = safeCrit
        p[Keys.LOW_THRESHOLD_PCT] = safeLow
        p[Keys.STORAGE_RECOVERED] = u.storageRecoveredEnabled
        p[Keys.LARGE_FILES_FOUND] = u.largeFilesDiscoveredEnabled
        p[Keys.LARGE_VIDEO_SUGGESTIONS] = u.largeVideoSuggestions
        p[Keys.DOWNLOADS_REMINDERS] = u.downloadsReminders
        p[Keys.SCREENSHOT_SUGGESTIONS] = u.screenshotSuggestions
        p[Keys.OLD_FILE_REMINDERS] = u.oldFileReminders
        p[Keys.UNFINISHED_SWIPE_REMINDER] = u.unfinishedSwipeReminder
        p[Keys.CLEANUP_FREQUENCY] = u.cleanupReminderFrequency.name
        p[Keys.PENDING_DELETE_REMINDERS] = u.pendingDeletionReminders
        p[Keys.FAILED_DELETE_ALERTS] = u.failedDeletionAlerts
        p[Keys.CLEANUP_COMPLETION_MESSAGES] = u.cleanupCompletionMessages
        p[Keys.RETRY_NOTIFICATIONS] = u.retryNotifications
        p[Keys.IMPORT_PROGRESS] = u.importProgressEnabled
        p[Keys.SAVE_COMPLETION] = u.saveCompletionEnabled
        p[Keys.COPY_MOVE_COMPLETION] = u.copyMoveCompletionEnabled
        p[Keys.FAILED_OP_ALERTS] = u.failedOperationAlerts
        p[Keys.VAULT_AUTO_LOCK] = u.vaultAutoLockAlerts
        p[Keys.VAULT_SECURITY_CHANGE] = u.vaultSecurityChangeAlerts
        p[Keys.VAULT_AUTH_UPDATE] = u.vaultAuthMethodUpdateAlerts
        p[Keys.VAULT_RECOVERY_CHANGE] = u.vaultRecoveryChangeAlerts
        p[Keys.VAULT_PRIVACY_MODE] = u.vaultPrivacyMode.name
        p[Keys.MEDIA_VISIBLE] = u.mediaNotificationVisible
        p[Keys.MEDIA_CONTROLS] = u.mediaControlsEnabled
        p[Keys.MEDIA_LOCK_SCREEN] = u.mediaLockScreenControls
        p[Keys.SCAN_PROGRESS] = u.scanProgressEnabled
        p[Keys.ANALYSIS_COMPLETION] = u.analysisCompletionEnabled
        p[Keys.FAILED_BG_OPS] = u.failedBackgroundOpsEnabled
        p[Keys.QUIET_ENABLED] = u.quietHoursEnabled
        p[Keys.QUIET_START_MIN] = u.quietHoursStartMinutes.coerceIn(0, 23 * 60 + 59)
        p[Keys.QUIET_END_MIN] = u.quietHoursEndMinutes.coerceIn(0, 23 * 60 + 59)
        p[Keys.QUIET_DAYS] = u.quietHoursDays.map { it.toString() }.toSet()
        p[Keys.LOCK_SCREEN_VISIBILITY] = u.lockScreenVisibility.name
        p[Keys.SOUND_ENABLED] = u.soundEnabled
        p[Keys.VIBRATION_ENABLED] = u.vibrationEnabled
        p[Keys.GROUPING_ENABLED] = u.groupingEnabled
        p[Keys.SHOW_PREVIEWS] = u.showPreviews
        p[Keys.COOLDOWN_MINUTES] = u.cooldownMinutes.coerceIn(5, 720)
    }
}
