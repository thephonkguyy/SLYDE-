package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppRepository
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.navigation.Routes
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar

class SlydeNotificationManager(
    private val context: Context,
    private val preferencesStore: NotificationPreferencesStore,
    private val repository: AppRepository
) {
    private val appContext = context.applicationContext
    private val systemManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val compatManager = NotificationManagerCompat.from(appContext)
    private val postMutex = Mutex()

    fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channels = listOf(
            NotificationChannel(
                NotificationCategory.STORAGE_ALERTS.channelId,
                NotificationCategory.STORAGE_ALERTS.channelName,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = NotificationCategory.STORAGE_ALERTS.description
                enableVibration(true)
            },
            NotificationChannel(
                NotificationCategory.CLEANUP_SUGGESTIONS.channelId,
                NotificationCategory.CLEANUP_SUGGESTIONS.channelName,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = NotificationCategory.CLEANUP_SUGGESTIONS.description
            },
            NotificationChannel(
                NotificationCategory.TRASH.channelId,
                NotificationCategory.TRASH.channelName,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = NotificationCategory.TRASH.description
            },
            NotificationChannel(
                NotificationCategory.FILE_OPERATIONS.channelId,
                NotificationCategory.FILE_OPERATIONS.channelName,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = NotificationCategory.FILE_OPERATIONS.description
                setShowBadge(false)
            },
            NotificationChannel(
                NotificationCategory.PRIVATE_VAULT.channelId,
                NotificationCategory.PRIVATE_VAULT.channelName,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = NotificationCategory.PRIVATE_VAULT.description
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            },
            NotificationChannel(
                NotificationCategory.MEDIA_PLAYBACK.channelId,
                NotificationCategory.MEDIA_PLAYBACK.channelName,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = NotificationCategory.MEDIA_PLAYBACK.description
                setShowBadge(false)
            },
            NotificationChannel(
                NotificationCategory.BACKGROUND_TASKS.channelId,
                NotificationCategory.BACKGROUND_TASKS.channelName,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = NotificationCategory.BACKGROUND_TASKS.description
                setShowBadge(false)
            },
            NotificationChannel(
                NotificationCategory.SYSTEM_UPDATES.channelId,
                NotificationCategory.SYSTEM_UPDATES.channelName,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = NotificationCategory.SYSTEM_UPDATES.description
            }
        )
        systemManager.createNotificationChannels(channels)
    }

    fun hasRuntimePostPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun areAppNotificationsEnabled(): Boolean {
        return hasRuntimePostPermission() && compatManager.areNotificationsEnabled()
    }

    fun getChannelStatuses(): List<NotificationChannelStatus> {
        createChannels()
        val appEnabled = areAppNotificationsEnabled()
        return NotificationCategory.entries.map { category ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = systemManager.getNotificationChannel(category.channelId)
                val importance = channel?.importance ?: NotificationManager.IMPORTANCE_DEFAULT
                NotificationChannelStatus(
                    category = category,
                    appNotificationsEnabled = appEnabled,
                    channelBlocked = importance == NotificationManager.IMPORTANCE_NONE,
                    importance = importance
                )
            } else {
                NotificationChannelStatus(
                    category = category,
                    appNotificationsEnabled = appEnabled,
                    channelBlocked = false,
                    importance = NotificationManager.IMPORTANCE_DEFAULT
                )
            }
        }
    }

    fun isChannelEnabled(category: NotificationCategory): Boolean {
        if (!areAppNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = systemManager.getNotificationChannel(category.channelId) ?: return true
            return channel.importance != NotificationManager.IMPORTANCE_NONE
        }
        return true
    }

    suspend fun post(request: NotificationRequest, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return postMutex.withLock {
            createChannels()
            val prefs = preferencesStore.getPreferences()

            if (!prefs.allNotificationsEnabled) return@withLock false
            if (!prefs.isCategoryEnabled(request.category)) return@withLock false

            // Respect Vault privacy mode strictly; never emit filenames/secrets.
            val isVault = request.isVaultSensitive || request.category == NotificationCategory.PRIVATE_VAULT
            val sanitizedTitle = request.title
            val sanitizedMessage = if (isVault && prefs.vaultPrivacyMode == VaultNotificationPrivacy.MINIMAL) {
                "Private Vault status updated."
            } else {
                request.message
            }

            // Quiet hours suppress non-critical alerts with NO delayed burst later.
            val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val inQuietHours = NotificationPolicies.isWithinQuietHours(cal, prefs)
            if (!request.ongoing && NotificationPolicies.shouldSuppressForQuietHours(request.priority, inQuietHours)) {
                return@withLock false
            }

            // Cooldown / deduplication
            if (!request.ongoing && !request.forceBypassCooldown) {
                val cooldownMs = request.cooldownMillisOverride
                    ?: (prefs.cooldownMinutes.toLong() * 60_000L)
                val lastSent = preferencesStore.getLastSentMillis(request.dedupKey)
                if (!NotificationPolicies.shouldAllowAfterCooldown(lastSent, nowMillis, cooldownMs)) {
                    return@withLock false
                }
            }

            var historyId = 0L
            if (request.recordInHistory && !request.ongoing) {
                historyId = runCatching {
                    repository.recordNotificationHistory(
                        title = sanitizedTitle,
                        message = sanitizedMessage,
                        category = request.category.name,
                        priority = request.priority.name,
                        deepLinkRoute = request.deepLinkRoute,
                        deepLinkAction = request.deepLinkAction,
                        dedupKey = request.dedupKey,
                        createdAtMillis = nowMillis
                    )
                }.getOrDefault(0L)
            }

            if (!request.ongoing) {
                preferencesStore.recordSentMillis(request.dedupKey, nowMillis)
            }

            // History-only mode for Vault skips system tray posting while preserving history.
            if (isVault && prefs.vaultPrivacyMode == VaultNotificationPrivacy.HISTORY_ONLY) {
                return@withLock true
            }

            if (!isChannelEnabled(request.category)) return@withLock false

            val visibility = if (isVault) {
                NotificationCompat.VISIBILITY_SECRET
            } else {
                when (prefs.lockScreenVisibility) {
                    LockScreenVisibility.PUBLIC -> NotificationCompat.VISIBILITY_PUBLIC
                    LockScreenVisibility.PRIVATE -> NotificationCompat.VISIBILITY_PRIVATE
                    LockScreenVisibility.SECRET -> NotificationCompat.VISIBILITY_SECRET
                }
            }

            val displayText = if (isVault) {
                sanitizedMessage
            } else if (!prefs.showPreviews) {
                "Open SLYDE to view details."
            } else {
                sanitizedMessage
            }

            val builder = NotificationCompat.Builder(appContext, request.category.channelId)
                .setSmallIcon(R.drawable.ic_stat_slyde)
                .setContentTitle(sanitizedTitle)
                .setContentText(displayText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(displayText))
                .setPriority(toCompatPriority(request.priority))
                .setVisibility(visibility)
                .setAutoCancel(!request.ongoing)
                .setOngoing(request.ongoing)
                .setOnlyAlertOnce(request.ongoing)
                .setShowWhen(true)
                .setWhen(nowMillis)
                .setCategory(
                    when {
                        isVault -> NotificationCompat.CATEGORY_STATUS
                        request.ongoing -> NotificationCompat.CATEGORY_PROGRESS
                        request.priority == NotificationPriority.CRITICAL -> NotificationCompat.CATEGORY_ERROR
                        else -> NotificationCompat.CATEGORY_RECOMMENDATION
                    }
                )

            if (isVault) {
                builder.setPublicVersion(
                    NotificationCompat.Builder(appContext, request.category.channelId)
                        .setSmallIcon(R.drawable.ic_stat_slyde)
                        .setContentTitle("SLYDE Security Notice")
                        .setContentText("Unlock your device to view.")
                        .build()
                )
            }

            if (!prefs.soundEnabled || inQuietHours || request.ongoing) {
                builder.setSilent(true)
            } else if (!prefs.vibrationEnabled) {
                builder.setVibrate(longArrayOf(0L))
            }

            if (prefs.groupingEnabled && !request.ongoing) {
                builder.setGroup(request.category.groupKey)
            }

            if (request.progressMax > 0 || request.progressIndeterminate) {
                builder.setProgress(request.progressMax, request.progressCurrent, request.progressIndeterminate)
            }

            if (!request.deepLinkRoute.isNullOrBlank()) {
                builder.setContentIntent(
                    buildActivityPendingIntent(
                        requestCode = request.notificationId,
                        route = request.deepLinkRoute,
                        action = request.deepLinkAction,
                        historyId = historyId
                    )
                )
            }

            if (!request.actionLabel.isNullOrBlank() && !request.deepLinkRoute.isNullOrBlank()) {
                builder.addAction(
                    0,
                    request.actionLabel,
                    buildActivityPendingIntent(
                        requestCode = request.notificationId + 10_000,
                        route = request.deepLinkRoute,
                        action = request.deepLinkAction,
                        historyId = historyId
                    )
                )
            }

            if (!request.secondaryActionLabel.isNullOrBlank() && !request.secondaryDeepLinkRoute.isNullOrBlank()) {
                builder.addAction(
                    0,
                    request.secondaryActionLabel,
                    buildActivityPendingIntent(
                        requestCode = request.notificationId + 20_000,
                        route = request.secondaryDeepLinkRoute,
                        action = request.secondaryDeepLinkAction,
                        historyId = historyId
                    )
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return@withLock false
            }

            try {
                compatManager.notify(request.notificationId, builder.build())
                if (prefs.groupingEnabled && !request.ongoing) {
                    postGroupSummary(request.category)
                }
                true
            } catch (_: SecurityException) {
                false
            } catch (_: Throwable) {
                false
            }
        }
    }

    private fun postGroupSummary(category: NotificationCategory) {
        if (!isChannelEnabled(category)) return
        val summaryId = SUMMARY_ID_BASE + category.ordinal
        val summary = NotificationCompat.Builder(appContext, category.channelId)
            .setSmallIcon(R.drawable.ic_stat_slyde)
            .setContentTitle(category.channelName)
            .setContentText("SLYDE notifications")
            .setGroup(category.groupKey)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setSilent(true)
            .setVisibility(
                if (category == NotificationCategory.PRIVATE_VAULT) {
                    NotificationCompat.VISIBILITY_SECRET
                } else {
                    NotificationCompat.VISIBILITY_PRIVATE
                }
            )
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            compatManager.notify(summaryId, summary)
        } catch (_: SecurityException) {
        } catch (_: Throwable) {
        }
    }

    fun cancel(notificationId: Int) {
        runCatching { compatManager.cancel(notificationId) }
    }

    fun cancelStorageAlerts() {
        cancel(ID_STORAGE_LOW)
        cancel(ID_STORAGE_CRITICAL)
        cancel(ID_STORAGE_FULL)
    }

    fun cancelOptionalNotifications() {
        val optionalIds = listOf(
            ID_STORAGE_LOW,
            ID_STORAGE_CRITICAL,
            ID_STORAGE_FULL,
            ID_STORAGE_RECOVERED,
            ID_STORAGE_LARGE_FILES,
            ID_TRASH_PENDING,
            ID_TRASH_FAILED,
            ID_TRASH_COMPLETE,
            ID_TRASH_PERMISSION,
            ID_VAULT_AUTO_LOCK,
            ID_VAULT_SECURITY,
            ID_VAULT_AUTH,
            ID_VAULT_RECOVERY,
            ID_FILE_OP_ONGOING,
            ID_FILE_OP_RESULT,
            ID_BG_TASK_ONGOING,
            ID_BG_TASK_RESULT,
            ID_SYSTEM_UPDATE
        )
        optionalIds.forEach { cancel(it) }
        NotificationCategory.entries
            .filter { it != NotificationCategory.MEDIA_PLAYBACK }
            .forEach { cancel(SUMMARY_ID_BASE + it.ordinal) }
        for (i in 0..9) {
            cancel(ID_CLEANUP_BASE + i)
        }
    }

    // ─── High-Level Event Helpers ──────────────────────────────────────────

    suspend fun evaluateStorage(
        totalBytes: Long,
        freeBytes: Long,
        largeFilesCount: Int = 0,
        largeFilesBytes: Long = 0L,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val prefs = preferencesStore.getPreferences()
        val prev = preferencesStore.getLastStorageState()
        val currentLevel = NotificationPolicies.evaluateStorageLevel(
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            lowThresholdPercent = prefs.lowStorageThresholdPercent,
            criticalThresholdPercent = prefs.criticalStorageThresholdPercent
        )

        // Cancel outdated alerts whenever level improves.
        if (currentLevel.severity < prev.level.severity) {
            cancelStorageAlerts()
        }

        when (currentLevel) {
            StorageAlertLevel.LOW -> {
                cancel(ID_STORAGE_CRITICAL)
                cancel(ID_STORAGE_FULL)
                post(
                    NotificationRequest(
                        notificationId = ID_STORAGE_LOW,
                        dedupKey = "storage_low",
                        category = NotificationCategory.STORAGE_ALERTS,
                        priority = NotificationPriority.NORMAL,
                        title = "Storage space is running low.",
                        message = "Your device is running out of available storage. Review large files to free up space.",
                        deepLinkRoute = Routes.ANALYTICS,
                        actionLabel = "Review files",
                        cooldownMillisOverride = 6L * 60L * 60L * 1000L
                    ),
                    nowMillis
                )
            }
            StorageAlertLevel.CRITICAL -> {
                cancel(ID_STORAGE_LOW)
                cancel(ID_STORAGE_FULL)
                post(
                    NotificationRequest(
                        notificationId = ID_STORAGE_CRITICAL,
                        dedupKey = "storage_critical",
                        category = NotificationCategory.STORAGE_ALERTS,
                        priority = NotificationPriority.HIGH,
                        title = "Storage almost full!",
                        message = "Your device has very little storage remaining. Consider reviewing large videos, downloads and unnecessary files.",
                        deepLinkRoute = Routes.CLEANUP,
                        actionLabel = "Free up space",
                        cooldownMillisOverride = 3L * 60L * 60L * 1000L
                    ),
                    nowMillis
                )
            }
            StorageAlertLevel.FULL -> {
                cancel(ID_STORAGE_LOW)
                cancel(ID_STORAGE_CRITICAL)
                post(
                    NotificationRequest(
                        notificationId = ID_STORAGE_FULL,
                        dedupKey = "storage_full",
                        category = NotificationCategory.STORAGE_ALERTS,
                        priority = NotificationPriority.CRITICAL,
                        title = "Device storage is full.",
                        message = "Some applications may stop saving or downloading files. Free up space to continue.",
                        deepLinkRoute = Routes.CLEANUP,
                        actionLabel = "Review storage",
                        cooldownMillisOverride = 2L * 60L * 60L * 1000L
                    ),
                    nowMillis
                )
            }
            StorageAlertLevel.NORMAL -> {
                cancelStorageAlerts()
            }
        }

        if (
            prefs.storageRecoveredEnabled &&
            NotificationPolicies.shouldSendStorageRecovery(
                previousLevel = prev.level,
                currentLevel = currentLevel,
                previousFreeBytes = prev.freeBytes.coerceAtLeast(0L),
                currentFreeBytes = freeBytes
            )
        ) {
            post(
                NotificationRequest(
                    notificationId = ID_STORAGE_RECOVERED,
                    dedupKey = "storage_recovered",
                    category = NotificationCategory.STORAGE_ALERTS,
                    priority = NotificationPriority.NORMAL,
                    title = "Storage space recovered.",
                    message = "Your device now has more available storage.",
                    deepLinkRoute = Routes.ANALYTICS,
                    actionLabel = "View storage",
                    forceBypassCooldown = true
                ),
                nowMillis
            )
        }

        if (
            prefs.largeFilesDiscoveredEnabled &&
            largeFilesCount > 0 &&
            largeFilesBytes >= NotificationPolicies.LARGE_FILE_DISCOVERY_BYTES
        ) {
            post(
                NotificationRequest(
                    notificationId = ID_STORAGE_LARGE_FILES,
                    dedupKey = "storage_large_files",
                    category = NotificationCategory.STORAGE_ALERTS,
                    priority = NotificationPriority.NORMAL,
                    title = "Large files found.",
                    message = "Some large files may be worth reviewing.",
                    deepLinkRoute = Routes.ANALYTICS,
                    actionLabel = "Inspect files",
                    cooldownMillisOverride = 24L * 60L * 60L * 1000L
                ),
                nowMillis
            )
        }

        preferencesStore.saveStorageState(currentLevel, freeBytes)
    }

    suspend fun evaluateCleanupSuggestions(
        videos: List<FileItem>,
        images: List<FileItem>,
        allFiles: List<FileItem>,
        pendingTrashCount: Int,
        pendingTrashBytes: Long,
        unfinishedSwipeCount: Int,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val prefs = preferencesStore.getPreferences()
        val suggestions = NotificationPolicies.buildCleanupSuggestions(
            prefs = prefs,
            videos = videos,
            images = images,
            allFiles = allFiles,
            pendingTrashCount = pendingTrashCount,
            pendingTrashBytes = pendingTrashBytes,
            unfinishedSwipeCount = unfinishedSwipeCount,
            nowMillis = nowMillis
        )
        suggestions.take(3).forEachIndexed { idx, item ->
            post(
                NotificationRequest(
                    notificationId = ID_CLEANUP_BASE + idx,
                    dedupKey = item.dedupKey,
                    category = NotificationCategory.CLEANUP_SUGGESTIONS,
                    priority = item.priority,
                    title = item.title,
                    message = item.message,
                    deepLinkRoute = item.route,
                    actionLabel = "Review",
                    cooldownMillisOverride = prefs.cleanupReminderFrequency.millis
                ),
                nowMillis
            )
        }
    }

    suspend fun notifyTrashPending(count: Int, totalBytes: Long) {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.pendingDeletionReminders || count <= 0) return
        val isLarge = count >= NotificationPolicies.PENDING_TRASH_LARGE_COUNT
        post(
            NotificationRequest(
                notificationId = ID_TRASH_PENDING,
                dedupKey = if (isLarge) "trash_pending_large" else "trash_pending",
                category = NotificationCategory.TRASH,
                priority = if (isLarge) NotificationPriority.HIGH else NotificationPriority.NORMAL,
                title = if (isLarge) "Lots of files waiting in Trash." else "Items waiting in Trash.",
                message = "$count file(s) (${FileFormatUtils.formatBytes(totalBytes)}) are waiting to be deleted.",
                deepLinkRoute = Routes.BIN,
                actionLabel = "Open Trash",
                cooldownMillisOverride = 12L * 60L * 60L * 1000L
            )
        )
    }

    suspend fun notifyTrashDeletionComplete(deletedCount: Int, recoveredBytes: Long) {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.cleanupCompletionMessages || deletedCount <= 0) return
        val recoveredLabel = FileFormatUtils.formatBytes(recoveredBytes)
        post(
            NotificationRequest(
                notificationId = ID_TRASH_COMPLETE,
                dedupKey = "trash_complete",
                category = NotificationCategory.TRASH,
                priority = NotificationPriority.NORMAL,
                title = "Trash cleanup completed.",
                message = "Removed $deletedCount item(s) and freed $recoveredLabel.",
                deepLinkRoute = Routes.BIN,
                actionLabel = "Open Trash",
                forceBypassCooldown = true
            )
        )
    }

    suspend fun notifyTrashDeletionFailed(failedCount: Int, permissionNeeded: Boolean = false) {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.failedDeletionAlerts || failedCount <= 0) return
        val title = if (permissionNeeded) "Need permission to delete." else "Couldn't delete some files."
        val message = if (permissionNeeded) {
            "$failedCount file(s) need extra permission before they can be removed."
        } else {
            "$failedCount file(s) couldn't be deleted. Open Trash to try again."
        }
        post(
            NotificationRequest(
                notificationId = if (permissionNeeded) ID_TRASH_PERMISSION else ID_TRASH_FAILED,
                dedupKey = if (permissionNeeded) "trash_permission" else "trash_failed",
                category = NotificationCategory.TRASH,
                priority = NotificationPriority.HIGH,
                title = title,
                message = message,
                deepLinkRoute = Routes.BIN,
                deepLinkAction = if (prefs.retryNotifications) ACTION_RETRY_FAILED_BIN else null,
                actionLabel = if (prefs.retryNotifications) "Retry failed" else "Open Trash",
                secondaryActionLabel = "Open Trash",
                secondaryDeepLinkRoute = Routes.BIN,
                forceBypassCooldown = true
            )
        )
    }

    // Discreet Vault alerts: NEVER accept filenames, paths, thumbnails, or secrets!
    suspend fun notifyVaultAutoLocked() {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.vaultAutoLockAlerts) return
        post(
            NotificationRequest(
                notificationId = ID_VAULT_AUTO_LOCK,
                dedupKey = "vault_auto_lock",
                category = NotificationCategory.PRIVATE_VAULT,
                priority = NotificationPriority.LOW,
                title = "Private Vault locked.",
                message = "Vault protection was re-enabled automatically.",
                deepLinkRoute = Routes.VAULT,
                actionLabel = "Open Vault",
                isVaultSensitive = true,
                cooldownMillisOverride = 10L * 60L * 1000L
            )
        )
    }

    suspend fun notifyVaultSecurityConfigChanged() {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.vaultSecurityChangeAlerts) return
        post(
            NotificationRequest(
                notificationId = ID_VAULT_SECURITY,
                dedupKey = "vault_security_changed",
                category = NotificationCategory.PRIVATE_VAULT,
                priority = NotificationPriority.NORMAL,
                title = "Vault security updated.",
                message = "Private Vault security settings were changed.",
                deepLinkRoute = Routes.VAULT,
                actionLabel = "Review",
                isVaultSensitive = true,
                forceBypassCooldown = true
            )
        )
    }

    suspend fun notifyVaultAuthMethodUpdated() {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.vaultAuthMethodUpdateAlerts) return
        post(
            NotificationRequest(
                notificationId = ID_VAULT_AUTH,
                dedupKey = "vault_auth_updated",
                category = NotificationCategory.PRIVATE_VAULT,
                priority = NotificationPriority.NORMAL,
                title = "Vault unlock updated.",
                message = "Your Private Vault unlock method was changed.",
                deepLinkRoute = Routes.VAULT,
                actionLabel = "Review",
                isVaultSensitive = true,
                forceBypassCooldown = true
            )
        )
    }

    suspend fun notifyVaultRecoveryChanged() {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.vaultRecoveryChangeAlerts) return
        post(
            NotificationRequest(
                notificationId = ID_VAULT_RECOVERY,
                dedupKey = "vault_recovery_changed",
                category = NotificationCategory.PRIVATE_VAULT,
                priority = NotificationPriority.NORMAL,
                title = "Vault backup key updated.",
                message = "Your Private Vault backup key was changed.",
                deepLinkRoute = Routes.VAULT,
                actionLabel = "Review",
                isVaultSensitive = true,
                forceBypassCooldown = true
            )
        )
    }

    suspend fun notifyFileOperationProgress(
        title: String,
        message: String,
        current: Int,
        max: Int,
        isVaultTransfer: Boolean = false
    ) {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.importProgressEnabled) return
        post(
            NotificationRequest(
                notificationId = ID_FILE_OP_ONGOING,
                dedupKey = "file_op_progress",
                category = NotificationCategory.FILE_OPERATIONS,
                priority = NotificationPriority.LOW,
                title = if (isVaultTransfer) "Updating Private Vault…" else title,
                message = if (isVaultTransfer) "Processing protected transfer." else message,
                ongoing = true,
                progressCurrent = current,
                progressMax = max,
                progressIndeterminate = max <= 0,
                recordInHistory = false,
                isVaultSensitive = isVaultTransfer
            )
        )
    }

    suspend fun notifyFileOperationComplete(
        title: String,
        message: String,
        route: String = Routes.FILES,
        isSaveAction: Boolean = false,
        isVaultTransfer: Boolean = false,
        failed: Boolean = false
    ) {
        cancel(ID_FILE_OP_ONGOING)
        val prefs = preferencesStore.getPreferences()
        val allowed = when {
            failed -> prefs.failedOperationAlerts
            isSaveAction -> prefs.saveCompletionEnabled
            else -> prefs.copyMoveCompletionEnabled
        }
        if (!allowed) return

        val finalTitle = when {
            isVaultTransfer && failed -> "Vault transfer incomplete."
            isVaultTransfer -> "Vault transfer completed."
            else -> title
        }
        val finalMessage = when {
            isVaultTransfer && failed -> "One or more protected items could not be transferred."
            isVaultTransfer -> "Protected file transfer finished securely."
            else -> message
        }

        post(
            NotificationRequest(
                notificationId = ID_FILE_OP_RESULT,
                dedupKey = if (failed) "file_op_failed" else "file_op_complete",
                category = NotificationCategory.FILE_OPERATIONS,
                priority = if (failed) NotificationPriority.HIGH else NotificationPriority.LOW,
                title = finalTitle,
                message = finalMessage,
                deepLinkRoute = if (isVaultTransfer) Routes.VAULT else route,
                actionLabel = if (isVaultTransfer) "Open Vault" else "Open",
                forceBypassCooldown = true,
                isVaultSensitive = isVaultTransfer
            )
        )
    }

    suspend fun notifyBackgroundTaskProgress(title: String, message: String) {
        val prefs = preferencesStore.getPreferences()
        if (!prefs.scanProgressEnabled) return
        post(
            NotificationRequest(
                notificationId = ID_BG_TASK_ONGOING,
                dedupKey = "bg_task_progress",
                category = NotificationCategory.BACKGROUND_TASKS,
                priority = NotificationPriority.LOW,
                title = title,
                message = message,
                ongoing = true,
                progressIndeterminate = true,
                recordInHistory = false
            )
        )
    }

    suspend fun notifyBackgroundTaskResult(
        title: String,
        message: String,
        route: String = Routes.CLEANUP,
        failed: Boolean = false
    ) {
        cancel(ID_BG_TASK_ONGOING)
        val prefs = preferencesStore.getPreferences()
        val allowed = if (failed) prefs.failedBackgroundOpsEnabled else prefs.analysisCompletionEnabled
        if (!allowed) return
        post(
            NotificationRequest(
                notificationId = ID_BG_TASK_RESULT,
                dedupKey = if (failed) "bg_task_failed" else "bg_task_done",
                category = NotificationCategory.BACKGROUND_TASKS,
                priority = if (failed) NotificationPriority.HIGH else NotificationPriority.LOW,
                title = title,
                message = message,
                deepLinkRoute = route,
                actionLabel = "View results",
                forceBypassCooldown = true
            )
        )
    }

    suspend fun notifySystemUpdate(title: String, message: String, route: String = Routes.SETTINGS) {
        post(
            NotificationRequest(
                notificationId = ID_SYSTEM_UPDATE,
                dedupKey = "system_update_${title.hashCode()}",
                category = NotificationCategory.SYSTEM_UPDATES,
                priority = NotificationPriority.LOW,
                title = title,
                message = message,
                deepLinkRoute = route,
                actionLabel = "Open",
                cooldownMillisOverride = 24L * 60L * 60L * 1000L
            )
        )
    }

    // ─── System Settings Intents ───────────────────────────────────────────

    fun buildAppNotificationSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", appContext.packageName, null)
            }
        }
    }

    fun buildChannelSettingsIntent(channelId: String): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            }
        } else {
            buildAppNotificationSettingsIntent()
        }
    }

    private fun buildActivityPendingIntent(
        requestCode: Int,
        route: String,
        action: String?,
        historyId: Long
    ): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NOTIFICATION_ROUTE, route)
            if (!action.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_ACTION, action)
            }
            if (historyId > 0L) {
                putExtra(EXTRA_NOTIFICATION_HISTORY_ID, historyId)
            }
        }
        return PendingIntent.getActivity(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun toCompatPriority(priority: NotificationPriority): Int = when (priority) {
        NotificationPriority.CRITICAL -> NotificationCompat.PRIORITY_HIGH
        NotificationPriority.HIGH -> NotificationCompat.PRIORITY_HIGH
        NotificationPriority.NORMAL -> NotificationCompat.PRIORITY_DEFAULT
        NotificationPriority.LOW -> NotificationCompat.PRIORITY_LOW
    }

    companion object {
        const val EXTRA_NOTIFICATION_ROUTE = "com.example.extra.NOTIFICATION_ROUTE"
        const val EXTRA_NOTIFICATION_ACTION = "com.example.extra.NOTIFICATION_ACTION"
        const val EXTRA_NOTIFICATION_HISTORY_ID = "com.example.extra.NOTIFICATION_HISTORY_ID"
        const val ACTION_RETRY_FAILED_BIN = "com.example.action.RETRY_FAILED_BIN"

        const val ID_STORAGE_LOW = 2101
        const val ID_STORAGE_CRITICAL = 2102
        const val ID_STORAGE_FULL = 2103
        const val ID_STORAGE_RECOVERED = 2104
        const val ID_STORAGE_LARGE_FILES = 2105

        const val ID_CLEANUP_BASE = 2200

        const val ID_TRASH_PENDING = 2301
        const val ID_TRASH_FAILED = 2302
        const val ID_TRASH_COMPLETE = 2303
        const val ID_TRASH_PERMISSION = 2304

        const val ID_FILE_OP_ONGOING = 2401
        const val ID_FILE_OP_RESULT = 2402

        const val ID_VAULT_AUTO_LOCK = 2501
        const val ID_VAULT_SECURITY = 2502
        const val ID_VAULT_AUTH = 2503
        const val ID_VAULT_RECOVERY = 2504

        const val ID_MEDIA_PLAYBACK = 2601

        const val ID_BG_TASK_ONGOING = 2701
        const val ID_BG_TASK_RESULT = 2702

        const val ID_SYSTEM_UPDATE = 2801

        private const val SUMMARY_ID_BASE = 2900
    }
}
