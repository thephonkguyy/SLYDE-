package com.example.notifications

import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.navigation.Routes
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

object NotificationPolicies {

    private const val FULL_BYTES_THRESHOLD = 128L * 1024L * 1024L // 128 MB
    const val MIN_RECOVERY_BYTES = 256L * 1024L * 1024L // 256 MB meaningful gain
    const val LARGE_VIDEO_BYTES = 150L * 1024L * 1024L // 150 MB
    const val LARGE_DOWNLOAD_TOTAL_BYTES = 200L * 1024L * 1024L // 200 MB
    const val LARGE_FILE_DISCOVERY_BYTES = 250L * 1024L * 1024L // 250 MB
    const val SCREENSHOT_SUGGESTION_COUNT = 25
    const val PENDING_TRASH_LARGE_COUNT = 10
    const val UNFINISHED_SWIPE_MIN_REMAINING = 15

    fun evaluateStorageLevel(
        totalBytes: Long,
        freeBytes: Long,
        lowThresholdPercent: Int = 15,
        criticalThresholdPercent: Int = 5
    ): StorageAlertLevel {
        if (totalBytes <= 0L) return StorageAlertLevel.NORMAL
        val safeFree = freeBytes.coerceIn(0L, totalBytes)
        val freePercent = (safeFree.toDouble() / totalBytes.toDouble()) * 100.0
        val effectiveCritical = criticalThresholdPercent.coerceIn(1, 20)
        val effectiveLow = lowThresholdPercent.coerceIn(effectiveCritical + 1, 40)

        return when {
            safeFree <= FULL_BYTES_THRESHOLD || freePercent < 1.0 -> StorageAlertLevel.FULL
            freePercent < effectiveCritical -> StorageAlertLevel.CRITICAL
            freePercent < effectiveLow -> StorageAlertLevel.LOW
            else -> StorageAlertLevel.NORMAL
        }
    }

    fun shouldSendStorageRecovery(
        previousLevel: StorageAlertLevel,
        currentLevel: StorageAlertLevel,
        previousFreeBytes: Long,
        currentFreeBytes: Long,
        minRecoveredBytes: Long = MIN_RECOVERY_BYTES
    ): Boolean {
        if (previousLevel == StorageAlertLevel.NORMAL) return false
        if (currentLevel.severity >= previousLevel.severity) return false
        val gained = currentFreeBytes - previousFreeBytes
        return currentLevel == StorageAlertLevel.NORMAL || gained >= minRecoveredBytes
    }

    fun isWithinQuietHours(
        calendar: Calendar,
        prefs: NotificationPreferences
    ): Boolean {
        if (!prefs.quietHoursEnabled) return false
        val days = prefs.quietHoursDays
        if (days.isEmpty()) return false

        val start = prefs.quietHoursStartMinutes.coerceIn(0, 23 * 60 + 59)
        val end = prefs.quietHoursEndMinutes.coerceIn(0, 23 * 60 + 59)
        if (start == end) return false

        val currentMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        val currentDay = calendar.get(Calendar.DAY_OF_WEEK)

        return if (start < end) {
            currentDay in days && currentMinutes in start until end
        } else {
            // Overnight window (e.g. 22:00 -> 07:00)
            if (currentMinutes >= start) {
                currentDay in days
            } else if (currentMinutes < end) {
                val prevDay = if (currentDay == Calendar.SUNDAY) Calendar.SATURDAY else currentDay - 1
                prevDay in days
            } else {
                false
            }
        }
    }

    fun shouldSuppressForQuietHours(
        priority: NotificationPriority,
        isInQuietHours: Boolean
    ): Boolean {
        if (!isInQuietHours) return false
        return priority != NotificationPriority.CRITICAL
    }

    fun shouldAllowAfterCooldown(
        lastSentMillis: Long,
        nowMillis: Long,
        cooldownMillis: Long,
        forceBypass: Boolean = false
    ): Boolean {
        if (forceBypass) return true
        if (cooldownMillis == Long.MAX_VALUE) return false
        if (lastSentMillis <= 0L) return true
        return (nowMillis - lastSentMillis) >= cooldownMillis
    }

    fun buildCleanupSuggestions(
        prefs: NotificationPreferences,
        videos: List<FileItem>,
        images: List<FileItem>,
        allFiles: List<FileItem>,
        pendingTrashCount: Int,
        pendingTrashBytes: Long,
        unfinishedSwipeCount: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): List<CleanupSuggestionItem> {
        if (!prefs.isCategoryEnabled(NotificationCategory.CLEANUP_SUGGESTIONS)) return emptyList()
        if (prefs.cleanupReminderFrequency == ReminderFrequency.MANUAL_ONLY) return emptyList()

        val suggestions = mutableListOf<CleanupSuggestionItem>()

        if (prefs.largeVideoSuggestions) {
            val largeVids = videos.filter { !it.isDirectory && it.sizeBytes >= LARGE_VIDEO_BYTES }
            if (largeVids.isNotEmpty()) {
                val totalSize = largeVids.sumOf { it.sizeBytes }
                suggestions += CleanupSuggestionItem(
                    dedupKey = "cleanup_large_videos",
                    title = "Large videos taking up space.",
                    message = "${largeVids.size} video(s) use ${FileFormatUtils.formatBytes(totalSize)}. Review them when you have a moment.",
                    route = Routes.ANALYTICS
                )
            }
        }

        if (prefs.downloadsReminders) {
            val downloads = allFiles.filter { item ->
                !item.isDirectory && (
                    item.path?.contains("/Download/", ignoreCase = true) == true ||
                        item.bucketName?.equals("Download", ignoreCase = true) == true
                    )
            }
            val downloadBytes = downloads.sumOf { it.sizeBytes }
            if (downloads.isNotEmpty() && downloadBytes >= LARGE_DOWNLOAD_TOTAL_BYTES) {
                suggestions += CleanupSuggestionItem(
                    dedupKey = "cleanup_downloads",
                    title = "Downloads folder is growing.",
                    message = "${downloads.size} file(s) (${FileFormatUtils.formatBytes(downloadBytes)}) in Downloads may be worth reviewing.",
                    route = Routes.CLEANUP
                )
            }
        }

        if (prefs.screenshotSuggestions) {
            val screenshots = images.filter { item ->
                !item.isDirectory && (
                    item.bucketName?.contains("screenshot", ignoreCase = true) == true ||
                        item.path?.contains("/Screenshots/", ignoreCase = true) == true ||
                        item.name.startsWith("Screenshot", ignoreCase = true)
                    )
            }
            if (screenshots.size >= SCREENSHOT_SUGGESTION_COUNT) {
                suggestions += CleanupSuggestionItem(
                    dedupKey = "cleanup_screenshots",
                    title = "Screenshots are accumulating.",
                    message = "You have ${screenshots.size} screenshots ready to review in Swipe Cleaner.",
                    route = Routes.SWIPE_CLEANER
                )
            }
        }

        if (prefs.oldFileReminders) {
            val cutoff = nowMillis - TimeUnit.DAYS.toMillis(180)
            val oldFiles = (videos + images + allFiles)
                .distinctBy { it.path ?: it.uri.toString() }
                .filter { !it.isDirectory && it.lastModifiedMillis in 1L..cutoff }
            if (oldFiles.size >= 20) {
                val bytes = oldFiles.sumOf { it.sizeBytes }
                suggestions += CleanupSuggestionItem(
                    dedupKey = "cleanup_old_files",
                    title = "Old files may be worth reviewing.",
                    message = "${oldFiles.size} older item(s) (${FileFormatUtils.formatBytes(bytes)}) haven't been modified in 6+ months.",
                    route = Routes.CLEANUP
                )
            }
        }

        if (prefs.unfinishedSwipeReminder && unfinishedSwipeCount >= UNFINISHED_SWIPE_MIN_REMAINING) {
            suggestions += CleanupSuggestionItem(
                dedupKey = "cleanup_unfinished_swipe",
                title = "Swipe Cleaner isn't finished yet.",
                message = "You still have $unfinishedSwipeCount file(s) left to look through.",
                route = Routes.SWIPE_CLEANER
            )
        }

        if (pendingTrashCount >= PENDING_TRASH_LARGE_COUNT && prefs.trashNotificationsEnabled && prefs.pendingDeletionReminders) {
            suggestions += CleanupSuggestionItem(
                dedupKey = "cleanup_trash_queue",
                title = "Files waiting in Trash.",
                message = "$pendingTrashCount file(s) (${FileFormatUtils.formatBytes(pendingTrashBytes)}) are waiting to be deleted.",
                route = Routes.BIN
            )
        }

        return suggestions
    }

    fun formatMinutesOfDay(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 23 * 60 + 59)
        val h24 = clamped / 60
        val m = clamped % 60
        val amPm = if (h24 < 12) "AM" else "PM"
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return String.format(Locale.getDefault(), "%d:%02d %s", h12, m, amPm)
    }
}
