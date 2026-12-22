package com.example.data.media

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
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

@OptIn(UnstableApi::class)
class SyldeAudioService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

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
        (applicationContext as? UniversalFilesApp)?.notificationManager?.createChannels()
        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NotificationCategory.MEDIA_PLAYBACK.channelId)
            .setNotificationId(SlydeNotificationManager.ID_MEDIA_PLAYBACK)
            .build()
        provider.setSmallIcon(R.drawable.ic_stat_slyde)
        setMediaNotificationProvider(provider)

        val exoPlayer = MediaDecoderModule.createAudioPlayer(this)
        player = exoPlayer

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_AUDIO_PLAYER, true)
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setCallback(sessionCallback)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_AUDIO_PLAYER = "com.example.extra.OPEN_AUDIO_PLAYER"
        const val ACTION_SET_OUTPUT_DEVICE = "com.example.action.SET_OUTPUT_DEVICE"
        const val EXTRA_DEVICE_ID = "device_id"
    }
}
