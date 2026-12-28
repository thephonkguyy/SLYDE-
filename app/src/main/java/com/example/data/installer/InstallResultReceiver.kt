package com.example.data.installer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Structured event emitted by Android's PackageInstaller session commit callback.
 */
data class InstallSessionEvent(
    val sessionId: Int,
    val status: Int,
    val packageName: String?,
    val message: String?,
    val confirmationIntent: Intent?
)

/**
 * Process-local event bus bridging [InstallResultReceiver] to [PackageInstallManager] so session
 * callbacks arriving while Android's confirmation activity is in the foreground are never dropped.
 */
object PackageInstallEvents {
    private val _events = MutableSharedFlow<InstallSessionEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<InstallSessionEvent> = _events.asSharedFlow()

    fun emit(event: InstallSessionEvent) {
        _events.tryEmit(event)
    }
}

/**
 * Non-exported receiver invoked by Android's [PackageInstaller] when a commit completes, fails,
 * cancels, or requires user confirmation via the native system installer dialog.
 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_COMMIT_RESULT) return
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val packageName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && confirmIntent != null) {
            confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(confirmIntent) }
        }

        PackageInstallEvents.emit(
            InstallSessionEvent(
                sessionId = sessionId,
                status = status,
                packageName = packageName,
                message = message,
                confirmationIntent = confirmIntent
            )
        )
    }

    companion object {
        const val ACTION_INSTALL_COMMIT_RESULT = "com.example.action.PACKAGE_INSTALL_COMMIT_RESULT"
    }
}
