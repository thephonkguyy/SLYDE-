package com.example.data.media

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.UniversalFilesApp
import com.example.notifications.NotificationCategory
import com.example.notifications.SlydeNotificationManager
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.lang.ref.WeakReference

@OptIn(UnstableApi::class)
class SyldeAudioService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var attachedVideoSession: MediaSession? = null

    private val idleCleanupListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            maybeDismissWhenIdle()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            maybeDismissWhenIdle()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
            }
        }
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val base = super.onConnect(session, controller)
            val updatedCommands = base.availableSessionCommands.buildUpon()
                .add(SessionCommand(ACTION_SET_OUTPUT_DEVICE, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(updatedCommands)
                .setAvailablePlayerCommands(base.availablePlayerCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_SET_OUTPUT_DEVICE) {
                val deviceId = args.getInt(EXTRA_DEVICE_ID, -1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    val target = if (deviceId >= 0) {
                        audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.id == deviceId }
                    } else null
                    player?.setPreferredAudioDevice(target)
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeServiceRef = WeakReference(this)
        (applicationContext as? UniversalFilesApp)?.notificationManager?.createChannels()
        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NotificationCategory.MEDIA_PLAYBACK.channelId)
            .setNotificationId(SlydeNotificationManager.ID_MEDIA_PLAYBACK)
            .build()
        provider.setSmallIcon(R.drawable.ic_stat_slyde)
        setMediaNotificationProvider(provider)

        val exoPlayer = MediaDecoderModule.createAudioPlayer(this)
        exoPlayer.addListener(idleCleanupListener)
        player = exoPlayer

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setId(AUDIO_SESSION_ID)
            .setCallback(sessionCallback)
            .setSessionActivity(buildSessionActivityIntent(openAudioPlayer = true))
            .build()

        // If a video session registered just before the service finished creating, attach it now.
        pendingVideoSession?.get()?.let { pending ->
            pendingVideoSession = null
            attachVideoSessionInternal(pending)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_ATTACH_VIDEO_SESSION) {
            pendingVideoSession?.get()?.let { pending ->
                pendingVideoSession = null
                attachVideoSessionInternal(pending)
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return attachedVideoSession ?: mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val activeVideo = attachedVideoSession
        val videoPlaying = activeVideo != null &&
            activeVideo.player.playWhenReady &&
            activeVideo.player.playbackState != Player.STATE_ENDED
        val p = player
        val audioPlaying = p != null &&
            p.playWhenReady &&
            p.mediaItemCount > 0 &&
            p.playbackState != Player.STATE_ENDED
        if (!videoPlaying && !audioPlaying) {
            dismissNotificationAndStop()
        }
    }

    private fun attachVideoSessionInternal(videoSession: MediaSession) {
        val previous = attachedVideoSession
        if (previous === videoSession) return
        // Ensure audio player pauses so only one media session outputs audio at any time.
        player?.let { audioPlayer ->
            if (audioPlayer.isPlaying || audioPlayer.playWhenReady) {
                audioPlayer.pause()
            }
        }
        previous?.let { old ->
            runCatching { removeSession(old) }
        }
        attachedVideoSession = videoSession
        runCatching {
            addSession(videoSession)
            onUpdateNotification(videoSession, videoSession.player.playWhenReady)
        }.onFailure { err ->
            Log.w(TAG, "Failed attaching video MediaSession", err)
        }
    }

    private fun detachVideoSessionInternal(videoSession: MediaSession) {
        if (attachedVideoSession === videoSession) {
            attachedVideoSession = null
        }
        runCatching { removeSession(videoSession) }
        maybeDismissWhenIdle()
    }

    private fun maybeDismissWhenIdle() {
        val activeVideo = attachedVideoSession
        if (activeVideo != null && activeVideo.player.mediaItemCount > 0) return
        val p = player
        if (p == null || (p.mediaItemCount == 0 && p.playbackState == Player.STATE_IDLE)) {
            runCatching {
                stopForeground(STOP_FOREGROUND_REMOVE)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(SlydeNotificationManager.ID_MEDIA_PLAYBACK)
            }
        }
    }

    private fun dismissNotificationAndStop() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(SlydeNotificationManager.ID_MEDIA_PLAYBACK)
        }
        stopSelf()
    }

    override fun onDestroy() {
        if (activeServiceRef?.get() === this) {
            activeServiceRef = null
        }
        attachedVideoSession?.let { video ->
            runCatching { removeSession(video) }
        }
        attachedVideoSession = null
        player?.removeListener(idleCleanupListener)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        MediaPlaybackCoordinator.releaseOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
        super.onDestroy()
    }

    private fun buildSessionActivityIntent(openAudioPlayer: Boolean): PendingIntent {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(
                if (openAudioPlayer) EXTRA_OPEN_AUDIO_PLAYER else EXTRA_OPEN_VIDEO_PLAYER,
                true
            )
        }
        return PendingIntent.getActivity(
            this,
            if (openAudioPlayer) 1001 else 1002,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val TAG = "SyldeAudioService"
        const val AUDIO_SESSION_ID = "sylde_audio_session"
        const val VIDEO_SESSION_ID = "sylde_video_session"
        const val EXTRA_OPEN_AUDIO_PLAYER = "com.example.extra.OPEN_AUDIO_PLAYER"
        const val EXTRA_OPEN_VIDEO_PLAYER = "com.example.extra.OPEN_VIDEO_PLAYER"
        const val ACTION_SET_OUTPUT_DEVICE = "com.example.action.SET_OUTPUT_DEVICE"
        const val ACTION_ATTACH_VIDEO_SESSION = "com.example.action.ATTACH_VIDEO_SESSION"
        const val EXTRA_DEVICE_ID = "device_id"

        @Volatile
        private var activeServiceRef: WeakReference<SyldeAudioService>? = null

        @Volatile
        private var pendingVideoSession: WeakReference<MediaSession>? = null

        fun buildVideoSessionActivity(context: Context): PendingIntent {
            val launchIntent = Intent(context.applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_VIDEO_PLAYER, true)
            }
            return PendingIntent.getActivity(
                context.applicationContext,
                1002,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /**
         * Registers the active video player's [MediaSession] with the single authoritative
         * [SyldeAudioService] so Android promotes it to a foreground `mediaPlayback` service
         * with full MediaStyle notification, lock-screen, and Bluetooth headset controls.
         */
        fun attachVideoSession(context: Context, session: MediaSession, shouldStartService: Boolean) {
            val service = activeServiceRef?.get()
            if (service != null) {
                service.attachVideoSessionInternal(session)
                return
            }
            pendingVideoSession = WeakReference(session)
            if (!shouldStartService) return
            runCatching {
                val intent = Intent(context.applicationContext, SyldeAudioService::class.java).apply {
                    action = ACTION_ATTACH_VIDEO_SESSION
                }
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }.onFailure { err ->
                // Safe in Robolectric or background-restricted states
                Log.w(TAG, "Unable to start foreground service for video session", err)
            }
        }

        /**
         * Updates notification state when video playback starts/pauses or metadata changes.
         */
        fun notifyVideoSessionUpdated(session: MediaSession, startForegroundIfPlaying: Boolean) {
            val service = activeServiceRef?.get() ?: return
            if (service.attachedVideoSession === session) {
                runCatching {
                    service.onUpdateNotification(session, startForegroundIfPlaying)
                }
            }
        }

        /**
         * Detaches the video [MediaSession] and removes its notification cleanly when exiting
         * the video player or stopping playback.
         */
        fun detachVideoSession(session: MediaSession) {
            if (pendingVideoSession?.get() === session) {
                pendingVideoSession = null
            }
            val service = activeServiceRef?.get() ?: return
            service.detachVideoSessionInternal(session)
        }
    }
}
