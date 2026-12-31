package com.example.data.installer

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Periodic background update checker using WorkManager.
 * Checks GitHub Releases at most once every 12 hours when connected and battery is not low.
 * Never downloads or installs APKs automatically in the background.
 */
class AppUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val manager = AppUpdateManager(applicationContext)
        if (!manager.shouldRunAutoCheck()) {
            return Result.success()
        }
        return try {
            manager.checkForUpdates(manual = false)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object AppUpdateScheduler {
    const val UNIQUE_WORK_NAME = "slyde_periodic_github_update_check"

    fun syncSchedule(context: Context, enabled: Boolean = true) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            wm.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<AppUpdateWorker>(
            GithubUpdateConfig.BACKGROUND_CHECK_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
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
