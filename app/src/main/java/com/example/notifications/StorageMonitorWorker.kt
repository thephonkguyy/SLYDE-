package com.example.notifications

import android.content.Context
import android.os.Environment
import android.os.StatFs
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.UniversalFilesApp
import java.util.concurrent.TimeUnit

class StorageMonitorWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? UniversalFilesApp ?: return Result.success()
        val prefs = app.notificationPreferences.getPreferences()
        if (!prefs.allNotificationsEnabled) {
            return Result.success()
        }

        return try {
            val dataDir = Environment.getDataDirectory()
            val stat = StatFs(dataDir.path)
            val totalBytes = stat.totalBytes
            val freeBytes = stat.availableBytes

            if (totalBytes > 0L) {
                app.notificationManager.evaluateStorage(
                    totalBytes = totalBytes,
                    freeBytes = freeBytes
                )
            }

            // Check real pending Trash items in Room.
            if (prefs.trashNotificationsEnabled && prefs.pendingDeletionReminders) {
                val pendingSwipe = app.repository.database.swipeDecisionDao().getAllSnapshot()
                    .filter { it.decision == "PENDING_DELETE" }
                val appTrash = app.repository.database.trashItemDao().getAll()
                val totalCount = pendingSwipe.size + appTrash.size
                val totalBytesPending = pendingSwipe.sumOf { it.sizeBytes } + appTrash.sumOf { it.sizeBytes }
                if (totalCount >= NotificationPolicies.PENDING_TRASH_LARGE_COUNT) {
                    app.notificationManager.notifyTrashPending(totalCount, totalBytesPending)
                }
            }

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object NotificationScheduler {
    private const val UNIQUE_WORK_NAME = "slyde_periodic_storage_monitor"

    fun syncSchedule(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            wm.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<StorageMonitorWorker>(12, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .build()
        wm.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
