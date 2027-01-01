package com.example.ui.screens

import kotlin.math.abs

/**
 * Explicit state machine for SYLDE's media player press-and-hold 2× playback gesture.
 *
 * Supports:
 * - Immediate 2× activation upon long-press recognition (zero finger movement required).
 * - Swiping downward while holding to lock 2× playback.
 * - Releasing after lock keeps 2× active until unlocked by swiping upward.
 * - Full reversibility inside the same continuous hold: press & hold -> swipe down to lock ->
 *   change mind & swipe up before releasing -> enters [UNLOCKING] and restores normal speed on release
 *   (or allows swiping back down to re-lock before releasing).
 * - Safe cancellation on multitouch, lifecycle stop, video switch, or competing gestures.
 */
enum class SpeedGestureState {
    IDLE,
    HOLDING_2X,
    LOCKED_2X,
    UNLOCKING,
    RESTORING_NORMAL
}

sealed interface SpeedGestureEffect {
    data object None : SpeedGestureEffect
    data class Activate2x(val haptic: Boolean = true) : SpeedGestureEffect
    data class Lock2x(val haptic: Boolean = true) : SpeedGestureEffect
    data class EnteringUnlock(val haptic: Boolean = true) : SpeedGestureEffect
    data object RestoreNormal : SpeedGestureEffect
}

class PlaybackSpeedGestureStateMachine(
    private val lockThresholdPx: Float = 72f,
    private val unlockThresholdPx: Float = 56f,
    private val directionalRatio: Float = 1.15f
) {
    var state: SpeedGestureState = SpeedGestureState.IDLE
        private set

    /** True while an active finger gesture currently owns the speed interaction. */
    var isPointerActive: Boolean = false
        private set

    /** True if the current gesture triggered 2×/lock/unlock so tap handlers should ignore release. */
    var consumedCurrentGesture: Boolean = false
        private set

    private var startX: Float = 0f
    private var startY: Float = 0f
    private var peakLockY: Float = 0f
    private var enteredFromExistingLock: Boolean = false
    private var pointerIdActive: Long = Long.MIN_VALUE

    val is2xActive: Boolean
        get() = state == SpeedGestureState.HOLDING_2X ||
            state == SpeedGestureState.LOCKED_2X ||
            state == SpeedGestureState.UNLOCKING

    val isLockedVisual: Boolean
        get() = state == SpeedGestureState.LOCKED_2X

    val shouldBlockOtherGestures: Boolean
        get() = state == SpeedGestureState.HOLDING_2X ||
            state == SpeedGestureState.UNLOCKING ||
            (state == SpeedGestureState.LOCKED_2X && isPointerActive)

    fun onPointerDown(pointerId: Long, x: Float, y: Float) {
        pointerIdActive = pointerId
        isPointerActive = true
        consumedCurrentGesture = false
        startX = x
        startY = y
        peakLockY = y
        enteredFromExistingLock = (state == SpeedGestureState.LOCKED_2X)
    }

    /**
     * Called by an independent timer coroutine when the long-press threshold elapses without
     * requiring any finger movement.
     */
    fun onLongPressRecognized(pointerId: Long): SpeedGestureEffect {
        if (!isPointerActive || pointerId != pointerIdActive) return SpeedGestureEffect.None
        if (state != SpeedGestureState.IDLE) return SpeedGestureEffect.None
        state = SpeedGestureState.HOLDING_2X
        consumedCurrentGesture = true
        return SpeedGestureEffect.Activate2x(haptic = true)
    }

    /**
     * Processes pointer movement during an active press. Remains reversible while the pointer
     * is still down: user can hold -> swipe down (LOCKED_2X) -> swipe up (UNLOCKING) ->
     * even swipe back down (LOCKED_2X) before releasing.
     */
    fun onPointerMove(pointerId: Long, x: Float, y: Float): SpeedGestureEffect {
        if (!isPointerActive || pointerId != pointerIdActive) return SpeedGestureEffect.None
        val dx = x - startX
        val dy = y - startY

        return when (state) {
            SpeedGestureState.IDLE -> SpeedGestureEffect.None

            SpeedGestureState.HOLDING_2X -> {
                if (dy >= lockThresholdPx && abs(dy) > abs(dx) * directionalRatio) {
                    state = SpeedGestureState.LOCKED_2X
                    peakLockY = y
                    consumedCurrentGesture = true
                    SpeedGestureEffect.Lock2x(haptic = true)
                } else {
                    SpeedGestureEffect.None
                }
            }

            SpeedGestureState.LOCKED_2X -> {
                if (enteredFromExistingLock) {
                    // Started a brand-new gesture while already locked: track upward swipe from startY
                    if (dy <= -unlockThresholdPx && abs(dy) > abs(dx) * directionalRatio) {
                        state = SpeedGestureState.UNLOCKING
                        consumedCurrentGesture = true
                        SpeedGestureEffect.EnteringUnlock(haptic = true)
                    } else {
                        SpeedGestureEffect.None
                    }
                } else {
                    // Still inside the same continuous hold that just locked 2×!
                    if (y > peakLockY) {
                        peakLockY = y
                    }
                    val upDeltaFromPeak = y - peakLockY
                    val dxFromStart = x - startX
                    val dyFromPeak = abs(upDeltaFromPeak)
                    if (upDeltaFromPeak <= -unlockThresholdPx && dyFromPeak > abs(dxFromStart) * 0.7f) {
                        state = SpeedGestureState.UNLOCKING
                        consumedCurrentGesture = true
                        SpeedGestureEffect.EnteringUnlock(haptic = true)
                    } else {
                        SpeedGestureEffect.None
                    }
                }
            }

            SpeedGestureState.UNLOCKING -> {
                // Allow changing mind again in the same hold before release: pulling back down re-locks 2×
                if (!enteredFromExistingLock && y - startY >= lockThresholdPx && abs(y - startY) > abs(dx) * directionalRatio) {
                    state = SpeedGestureState.LOCKED_2X
                    peakLockY = y
                    SpeedGestureEffect.Lock2x(haptic = true)
                } else if (enteredFromExistingLock && dy > -unlockThresholdPx * 0.4f) {
                    state = SpeedGestureState.LOCKED_2X
                    SpeedGestureEffect.Lock2x(haptic = false)
                } else {
                    SpeedGestureEffect.None
                }
            }

            SpeedGestureState.RESTORING_NORMAL -> SpeedGestureEffect.None
        }
    }

    fun onPointerUp(pointerId: Long): SpeedGestureEffect {
        if (!isPointerActive || pointerId != pointerIdActive) return SpeedGestureEffect.None
        isPointerActive = false
        pointerIdActive = Long.MIN_VALUE
        enteredFromExistingLock = false

        return when (state) {
            SpeedGestureState.IDLE -> SpeedGestureEffect.None
            SpeedGestureState.HOLDING_2X,
            SpeedGestureState.UNLOCKING -> {
                state = SpeedGestureState.RESTORING_NORMAL
                state = SpeedGestureState.IDLE
                SpeedGestureEffect.RestoreNormal
            }
            SpeedGestureState.LOCKED_2X -> {
                // Stay locked after user releases finger
                SpeedGestureEffect.None
            }
            SpeedGestureState.RESTORING_NORMAL -> {
                state = SpeedGestureState.IDLE
                SpeedGestureEffect.None
            }
        }
    }

    /**
     * Cancels the current gesture safely (multitouch, lifecycle interruption, track change,
     * competing timeline drag). Never leaves temporary 2× stuck.
     */
    fun onCancel(forceUnlockIfLocked: Boolean = false): SpeedGestureEffect {
        val wasActive = state == SpeedGestureState.HOLDING_2X ||
            state == SpeedGestureState.UNLOCKING ||
            (forceUnlockIfLocked && state == SpeedGestureState.LOCKED_2X)
        isPointerActive = false
        pointerIdActive = Long.MIN_VALUE
        enteredFromExistingLock = false
        if (wasActive) {
            state = SpeedGestureState.RESTORING_NORMAL
            state = SpeedGestureState.IDLE
            return SpeedGestureEffect.RestoreNormal
        }
        return SpeedGestureEffect.None
    }

    fun manualUnlock(): SpeedGestureEffect {
        return onCancel(forceUnlockIfLocked = true)
    }

    fun clearConsumedTapFlag() {
        consumedCurrentGesture = false
    }
}
