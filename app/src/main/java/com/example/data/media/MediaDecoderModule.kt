package com.example.data.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

/**
 * Modular decoder & ExoPlayer factory for SLYDE's Universal Media Player.
 * Centralizes renderer selection, decoder fallback, audio attributes, and buffering
 * so additional extension decoders (e.g., FFmpeg/FLAC/AV1) can be plugged in cleanly.
 */
object MediaDecoderModule {

    @OptIn(UnstableApi::class)
    fun createRenderersFactory(
        context: Context,
        preferExtensionDecoders: Boolean = true
    ): RenderersFactory {
        val mode = if (preferExtensionDecoders) {
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
        } else {
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
        }
        return DefaultRenderersFactory(context.applicationContext)
            .setExtensionRendererMode(mode)
            .setEnableDecoderFallback(true)
    }

    @OptIn(UnstableApi::class)
    fun createVideoPlayer(context: Context): ExoPlayer {
        val trackSelector = DefaultTrackSelector(context.applicationContext)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context.applicationContext, createRenderersFactory(context))
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
            .build()
    }

    @OptIn(UnstableApi::class)
    fun createInstantVideoPlayer(context: Context): ExoPlayer {
        val trackSelector = DefaultTrackSelector(context.applicationContext)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(5_000, 25_000, 250, 1_000)
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context.applicationContext, createRenderersFactory(context))
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
            .build()
    }

    @OptIn(UnstableApi::class)
    fun createAudioPlayer(context: Context): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(context.applicationContext, createRenderersFactory(context))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
}
