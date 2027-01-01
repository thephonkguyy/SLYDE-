package com.example

import com.example.ui.screens.PlaybackSpeedGestureStateMachine
import com.example.ui.screens.SpeedGestureEffect
import com.example.ui.screens.SpeedGestureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSpeedGestureStateMachineTest {

    @Test
    fun `long press activates 2x with zero finger movement and restores on release`() {
        val sm = PlaybackSpeedGestureStateMachine(lockThresholdPx = 80f, unlockThresholdPx = 60f)
        assertEquals(SpeedGestureState.IDLE, sm.state)

        sm.onPointerDown(pointerId = 1L, x = 500f, y = 400f)
        val activate = sm.onLongPressRecognized(pointerId = 1L)
        assertTrue(activate is SpeedGestureEffect.Activate2x)
        assertEquals(SpeedGestureState.HOLDING_2X, sm.state)
        assertTrue(sm.is2xActive)
        assertTrue(sm.consumedCurrentGesture)
        assertTrue(sm.shouldBlockOtherGestures)

        val release = sm.onPointerUp(pointerId = 1L)
        assertEquals(SpeedGestureEffect.RestoreNormal, release)
        assertEquals(SpeedGestureState.IDLE, sm.state)
        assertFalse(sm.is2xActive)
    }

    @Test
    fun `swipe down while holding locks 2x and keeps playing after release`() {
        val sm = PlaybackSpeedGestureStateMachine(lockThresholdPx = 80f, unlockThresholdPx = 60f)
        sm.onPointerDown(1L, 500f, 400f)
        sm.onLongPressRecognized(1L)

        val lock = sm.onPointerMove(1L, 504f, 500f)
        assertTrue(lock is SpeedGestureEffect.Lock2x)
        assertEquals(SpeedGestureState.LOCKED_2X, sm.state)
        assertTrue(sm.isLockedVisual)

        val up = sm.onPointerUp(1L)
        assertEquals(SpeedGestureEffect.None, up)
        assertEquals(SpeedGestureState.LOCKED_2X, sm.state)
        assertTrue(sm.is2xActive)
    }

    @Test
    fun `same hold swipe down then swipe up cancels lock and restores normal speed on release`() {
        val sm = PlaybackSpeedGestureStateMachine(lockThresholdPx = 80f, unlockThresholdPx = 60f)
        sm.onPointerDown(1L, 500f, 400f)
        sm.onLongPressRecognized(1L)

        // Slide down to lock
        assertTrue(sm.onPointerMove(1L, 502f, 510f) is SpeedGestureEffect.Lock2x)
        assertEquals(SpeedGestureState.LOCKED_2X, sm.state)

        // Change mind WITHOUT lifting finger: slide back upward
        val unlocking = sm.onPointerMove(1L, 500f, 430f)
        assertTrue(unlocking is SpeedGestureEffect.EnteringUnlock)
        assertEquals(SpeedGestureState.UNLOCKING, sm.state)
        assertFalse(sm.isLockedVisual)

        // Release finger -> restores normal speed
        val restored = sm.onPointerUp(1L)
        assertEquals(SpeedGestureEffect.RestoreNormal, restored)
        assertEquals(SpeedGestureState.IDLE, sm.state)
        assertFalse(sm.is2xActive)
    }

    @Test
    fun `same hold down up down re-locks cleanly before release`() {
        val sm = PlaybackSpeedGestureStateMachine(lockThresholdPx = 80f, unlockThresholdPx = 60f)
        sm.onPointerDown(1L, 500f, 400f)
        sm.onLongPressRecognized(1L)

        assertTrue(sm.onPointerMove(1L, 500f, 500f) is SpeedGestureEffect.Lock2x)
        assertTrue(sm.onPointerMove(1L, 500f, 420f) is SpeedGestureEffect.EnteringUnlock)
        assertTrue(sm.onPointerMove(1L, 500f, 515f) is SpeedGestureEffect.Lock2x)
        assertEquals(SpeedGestureState.LOCKED_2X, sm.state)

        assertEquals(SpeedGestureEffect.None, sm.onPointerUp(1L))
        assertEquals(SpeedGestureState.LOCKED_2X, sm.state)
    }

    @Test
    fun `new gesture swipe upward unlocks existing locked 2x`() {
        val sm = PlaybackSpeedGestureStateMachine(lockThresholdPx = 80f, unlockThresholdPx = 60f)
        sm.onPointerDown(1L, 500f, 400f)
        sm.onLongPressRecognized(1L)
        sm.onPointerMove(1L, 500f, 500f)
        sm.onPointerUp(1L)
        assertEquals(SpeedGestureState.LOCKED_2X, sm.state)

        // Brand-new gesture swiping upward
        sm.onPointerDown(2L, 500f, 600f)
        assertEquals(SpeedGestureEffect.None, sm.onLongPressRecognized(2L)) // must not re-trigger hold
        assertTrue(sm.onPointerMove(2L, 500f, 520f) is SpeedGestureEffect.EnteringUnlock)
        assertEquals(SpeedGestureEffect.RestoreNormal, sm.onPointerUp(2L))
        assertEquals(SpeedGestureState.IDLE, sm.state)
    }

    @Test
    fun `cancellation and multitouch never leave temporary 2x stuck`() {
        val sm = PlaybackSpeedGestureStateMachine(lockThresholdPx = 80f, unlockThresholdPx = 60f)
        sm.onPointerDown(1L, 500f, 400f)
        sm.onLongPressRecognized(1L)
        assertEquals(SpeedGestureState.HOLDING_2X, sm.state)

        assertEquals(SpeedGestureEffect.RestoreNormal, sm.onCancel(forceUnlockIfLocked = false))
        assertEquals(SpeedGestureState.IDLE, sm.state)
        assertFalse(sm.isPointerActive)
    }

    @Test
    fun `mismatched pointer ids are ignored safely`() {
        val sm = PlaybackSpeedGestureStateMachine()
        sm.onPointerDown(1L, 200f, 200f)
        assertEquals(SpeedGestureEffect.None, sm.onLongPressRecognized(99L))
        assertEquals(SpeedGestureState.IDLE, sm.state)
        sm.onLongPressRecognized(1L)
        assertEquals(SpeedGestureEffect.None, sm.onPointerUp(99L))
        assertEquals(SpeedGestureState.HOLDING_2X, sm.state)
    }
}
