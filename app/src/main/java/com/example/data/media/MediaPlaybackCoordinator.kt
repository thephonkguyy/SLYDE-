package com.example.data.media

import java.lang.ref.WeakReference

/**
 * Coordinates single-owner media playback across SYLDE's Audio and Video players so two
 * ExoPlayer instances never output audio or control the MediaStyle notification simultaneously.
 */
object MediaPlaybackCoordinator {

    enum class Owner {
        NONE,
        AUDIO,
        VIDEO
    }

    @Volatile
    var activeOwner: Owner = Owner.NONE
        private set

    private var audioPauseCallback: WeakReference<() -> Unit>? = null
    private var videoPauseCallback: WeakReference<() -> Unit>? = null

    fun registerAudioPauseHandler(handler: () -> Unit) {
        audioPauseCallback = WeakReference(handler)
    }

    fun registerVideoPauseHandler(handler: () -> Unit) {
        videoPauseCallback = WeakReference(handler)
    }

    fun clearVideoPauseHandler() {
        videoPauseCallback = null
        if (activeOwner == Owner.VIDEO) {
            activeOwner = Owner.NONE
        }
    }

    /**
     * Claims authoritative playback ownership for [owner], immediately pausing the opposing
     * player if it is active so only one audio stream plays at any moment.
     */
    fun claimOwnership(owner: Owner) {
        if (activeOwner == owner) return
        when (owner) {
            Owner.VIDEO -> {
                audioPauseCallback?.get()?.invoke()
            }
            Owner.AUDIO -> {
                videoPauseCallback?.get()?.invoke()
            }
            Owner.NONE -> Unit
        }
        activeOwner = owner
    }

    fun releaseOwnership(owner: Owner) {
        if (activeOwner == owner) {
            activeOwner = Owner.NONE
        }
    }

    internal fun resetForTests() {
        activeOwner = Owner.NONE
        audioPauseCallback = null
        videoPauseCallback = null
    }
}
