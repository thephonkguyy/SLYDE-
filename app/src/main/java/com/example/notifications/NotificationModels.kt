package com.example.notifications

import java.util.Calendar

enum class NotificationCategory(
    val title: String,
    val description: String,
    val channelId: String,
    val channelName: String,
    val groupKey: String,
    val defaultPriority: NotificationPriority
) {
    STORAGE_ALERTS(
        title = "Storage Alerts",
        description = "Low, critical, full, recovered storage and large file alerts.",
        channelId = "slyde_storage_alerts",
        channelName = "Storage Alerts",
        groupKey = "com.example.group.STORAGE",
        defaultPriority = NotificationPriority.HIGH
    ),
    CLEANUP_SUGGESTIONS(
        title = "Cleanup Suggestions",
        description = "Actionable suggestions for large videos, downloads, screenshots, and unfinished reviews.",
        channelId = "slyde_cleanup_suggestions",
        channelName = "Cleanup Suggestions",
        groupKey = "com.example.group.CLEANUP",
        defaultPriority = NotificationPriority.NORMAL
    ),
    TRASH(
        title = "Trash Notifications",
        description = "Files waiting to be deleted, unfinished cleanups, issues, and freed space.",
        channelId = "slyde_trash",
        channelName = "Trash",
        groupKey = "com.example.group.TRASH",
        defaultPriority = NotificationPriority.NORMAL
    ),
    FILE_OPERATIONS(
        title = "File Operations",
        description = "Progress and completion updates for saves, copies, moves, imports, and transfers.",
        channelId = "slyde_file_operations",
        channelName = "File Operations",
        groupKey = "com.example.group.FILE_OPS",
        defaultPriority = NotificationPriority.LOW
    ),
    PRIVATE_VAULT(
        title = "Private Vault Security",
        description = "Quiet alerts for auto-lock, unlock settings, and backup key changes.",
        channelId = "slyde_vault_security",
        channelName = "Private Vault Security",
        groupKey = "com.example.group.VAULT",
        defaultPriority = NotificationPriority.NORMAL
    ),
    MEDIA_PLAYBACK(
        title = "Media Playback",
        description = "Playback controls, artwork, and lock-screen media session notifications.",
        channelId = "slyde_media_playback",
        channelName = "Media Playback",
        groupKey = "com.example.group.MEDIA",
        defaultPriority = NotificationPriority.LOW
    ),
    BACKGROUND_TASKS(
        title = "Working in the background",
        description = "Updates when longer scans finish or run into a problem.",
        channelId = "slyde_background_tasks",
        channelName = "Background updates",
        groupKey = "com.example.group.TASKS",
        defaultPriority = NotificationPriority.LOW
    ),
    SYSTEM_UPDATES(
        title = "System & App Updates",
        description = "Important SLYDE configuration notices and permission reminders.",
        channelId = "slyde_system_updates",
        channelName = "System & App Updates",
        groupKey = "com.example.group.SYSTEM",
        defaultPriority = NotificationPriority.LOW
    )
}

enum class NotificationPriority(val label: String) {
    CRITICAL("Critical"),
    HIGH("High"),
    NORMAL("Normal"),
    LOW("Low")
}

enum class LockScreenVisibility(val label: String) {
    PUBLIC("Show content"),
    PRIVATE("Hide sensitive"),
    SECRET("Hide on lock screen")
}

enum class VaultNotificationPrivacy(val label: String, val description: String) {
    DISCREET("Discreet", "Generic security notice with lock-screen content hidden"),
    MINIMAL("Minimal", "Brief Vault lock notice only"),
    HISTORY_ONLY("History only", "Record locally without posting a tray notification")
}

enum class ReminderFrequency(val label: String, val millis: Long) {
    DAILY("Daily", 24L * 60L * 60L * 1000L),
    EVERY_3_DAYS("Every 3 days", 3L * 24L * 60L * 60L * 1000L),
    WEEKLY("Weekly", 7L * 24L * 60L * 60L * 1000L),
    MANUAL_ONLY("Off", Long.MAX_VALUE)
}

enum class StorageAlertLevel(val severity: Int) {
    NORMAL(0),
    LOW(1),
    CRITICAL(2),
    FULL(3)
}

data class NotificationPreferences(
    // Master toggle
    val allNotificationsEnabled: Boolean = true,

    // Individual category toggles
    val storageAlertsEnabled: Boolean = true,
    val cleanupSuggestionsEnabled: Boolean = true,
    val trashNotificationsEnabled: Boolean = true,
    val fileOperationsEnabled: Boolean = true,
    val vaultSecurityEnabled: Boolean = true,
    val mediaPlaybackEnabled: Boolean = true,
    val backgroundTasksEnabled: Boolean = true,
    val systemUpdatesEnabled: Boolean = true,

    // Storage Alerts config
    val lowStorageThresholdPercent: Int = 15,
    val criticalStorageThresholdPercent: Int = 5,
    val storageRecoveredEnabled: Boolean = true,
    val largeFilesDiscoveredEnabled: Boolean = true,

    // Cleanup Suggestions config
    val largeVideoSuggestions: Boolean = true,
    val downloadsReminders: Boolean = true,
    val screenshotSuggestions: Boolean = true,
    val oldFileReminders: Boolean = true,
    val unfinishedSwipeReminder: Boolean = true,
    val cleanupReminderFrequency: ReminderFrequency = ReminderFrequency.EVERY_3_DAYS,

    // Trash config
    val pendingDeletionReminders: Boolean = true,
    val failedDeletionAlerts: Boolean = true,
    val cleanupCompletionMessages: Boolean = true,
    val retryNotifications: Boolean = true,

    // File Operations config
    val importProgressEnabled: Boolean = true,
    val saveCompletionEnabled: Boolean = true,
    val copyMoveCompletionEnabled: Boolean = true,
    val failedOperationAlerts: Boolean = true,

    // Private Vault config
    val vaultAutoLockAlerts: Boolean = true,
    val vaultSecurityChangeAlerts: Boolean = true,
    val vaultAuthMethodUpdateAlerts: Boolean = true,
    val vaultRecoveryChangeAlerts: Boolean = true,
    val vaultPrivacyMode: VaultNotificationPrivacy = VaultNotificationPrivacy.DISCREET,

    // Media Playback config
    val mediaNotificationVisible: Boolean = true,
    val mediaControlsEnabled: Boolean = true,
    val mediaLockScreenControls: Boolean = true,

    // Background Tasks config
    val scanProgressEnabled: Boolean = true,
    val analysisCompletionEnabled: Boolean = true,
    val failedBackgroundOpsEnabled: Boolean = true,

    // Quiet Hours
    val quietHoursEnabled: Boolean = false,
    val quietHoursStartMinutes: Int = 22 * 60, // 22:00
    val quietHoursEndMinutes: Int = 7 * 60,    // 07:00
    val quietHoursDays: Set<Int> = setOf(
        Calendar.SUNDAY,
        Calendar.MONDAY,
        Calendar.TUESDAY,
        Calendar.WEDNESDAY,
        Calendar.THURSDAY,
        Calendar.FRIDAY,
        Calendar.SATURDAY
    ),

    // Appearance & Behavior
    val lockScreenVisibility: LockScreenVisibility = LockScreenVisibility.PRIVATE,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val groupingEnabled: Boolean = true,
    val showPreviews: Boolean = true,
    val cooldownMinutes: Int = 60
) {
    fun isCategoryEnabled(category: NotificationCategory): Boolean {
        if (!allNotificationsEnabled) return false
        return when (category) {
            NotificationCategory.STORAGE_ALERTS -> storageAlertsEnabled
            NotificationCategory.CLEANUP_SUGGESTIONS -> cleanupSuggestionsEnabled
            NotificationCategory.TRASH -> trashNotificationsEnabled
            NotificationCategory.FILE_OPERATIONS -> fileOperationsEnabled
            NotificationCategory.PRIVATE_VAULT -> vaultSecurityEnabled
            NotificationCategory.MEDIA_PLAYBACK -> mediaPlaybackEnabled && mediaNotificationVisible
            NotificationCategory.BACKGROUND_TASKS -> backgroundTasksEnabled
            NotificationCategory.SYSTEM_UPDATES -> systemUpdatesEnabled
        }
    }

    fun isCategorySwitchChecked(category: NotificationCategory): Boolean = when (category) {
        NotificationCategory.STORAGE_ALERTS -> storageAlertsEnabled
        NotificationCategory.CLEANUP_SUGGESTIONS -> cleanupSuggestionsEnabled
        NotificationCategory.TRASH -> trashNotificationsEnabled
        NotificationCategory.FILE_OPERATIONS -> fileOperationsEnabled
        NotificationCategory.PRIVATE_VAULT -> vaultSecurityEnabled
        NotificationCategory.MEDIA_PLAYBACK -> mediaPlaybackEnabled
        NotificationCategory.BACKGROUND_TASKS -> backgroundTasksEnabled
        NotificationCategory.SYSTEM_UPDATES -> systemUpdatesEnabled
    }
}

data class NotificationChannelStatus(
    val category: NotificationCategory,
    val appNotificationsEnabled: Boolean,
    val channelBlocked: Boolean,
    val importance: Int
) {
    val canPost: Boolean get() = appNotificationsEnabled && !channelBlocked
}

data class CleanupSuggestionItem(
    val dedupKey: String,
    val title: String,
    val message: String,
    val route: String,
    val priority: NotificationPriority = NotificationPriority.NORMAL
)

data class NotificationRequest(
    val notificationId: Int,
    val dedupKey: String,
    val category: NotificationCategory,
    val priority: NotificationPriority = category.defaultPriority,
    val title: String,
    val message: String,
    val deepLinkRoute: String? = null,
    val deepLinkAction: String? = null,
    val actionLabel: String? = null,
    val secondaryActionLabel: String? = null,
    val secondaryDeepLinkRoute: String? = null,
    val secondaryDeepLinkAction: String? = null,
    val ongoing: Boolean = false,
    val progressCurrent: Int = 0,
    val progressMax: Int = 0,
    val progressIndeterminate: Boolean = false,
    val recordInHistory: Boolean = true,
    val cooldownMillisOverride: Long? = null,
    val forceBypassCooldown: Boolean = false,
    val isVaultSensitive: Boolean = false
)

enum class NotificationHistorySort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first")
}
