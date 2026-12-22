package com.example

import com.example.ui.components.CapsuleGestureConfig
import com.example.ui.components.CapsuleGestureMath
import com.example.ui.components.CapsuleGestureSession
import com.example.ui.components.CapsuleGestureState
import com.example.ui.components.GestureReleaseResult
import com.example.ui.components.MoveOutcome
import com.example.ui.components.TabSlotBounds
import com.example.ui.components.TouchCaptureMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exhaustive JVM unit tests for the direct touch-tracking Floating Capsule Navigation Engine:
 * - Immediate pointer capture when touching anywhere within the selection disc
 * - Direct 1:1 tracking (`currentIndicatorX = initialIndicatorX + pointerDeltaX`) with boundary clamping
 * - Non-uniform measured TabSlotBounds nearest-item detection
 * - Continuous multi-destination movement across all 5 destinations in both directions
 * - Release-between-icons nearest snap resolution
 * - Vertical conflict cancellation, interrupted gesture recovery, duplicate pointer rejection, and normal taps
 */
class CapsuleGestureEngineTest {

    private val config = CapsuleGestureConfig(
        discTouchMarginDp = 8f,
        dragCommitThresholdDp = 4f,
        verticalConflictThresholdDp = 14f,
        tapSlopDp = 12f,
        verticalDominanceRatio = 1.4f
    )

    // 5 uniform tabs of 60px each across 300px container
    private val uniformBounds = List(5) { idx ->
        TabSlotBounds(leftPx = idx * 60f, widthPx = 60f)
    }
    private val indicatorWidth = 60f
    private val minX = 0f
    private val maxX = 240f

    // --- DIRECT POSITION MATH & BOUNDARY CLAMPING ---

    @Test
    fun `direct indicator position follows pointerDeltaX 1-to-1 and clamps to capsule bounds`() {
        assertEquals(0f, CapsuleGestureMath.computeDirectIndicatorX(0f, -25f, minX, maxX), 0.001f)
        assertEquals(12.5f, CapsuleGestureMath.computeDirectIndicatorX(0f, 12.5f, minX, maxX), 0.001f)
        assertEquals(95f, CapsuleGestureMath.computeDirectIndicatorX(0f, 95f, minX, maxX), 0.001f)
        assertEquals(240f, CapsuleGestureMath.computeDirectIndicatorX(0f, 320f, minX, maxX), 0.001f)
        assertEquals(180f, CapsuleGestureMath.computeDirectIndicatorX(240f, -60f, minX, maxX), 0.001f)
        assertEquals(0f, CapsuleGestureMath.computeDirectIndicatorX(240f, -310f, minX, maxX), 0.001f)
    }

    @Test
    fun `nearest tab index uses measured non-uniform bounds rather than equal spacing`() {
        val unevenBounds = listOf(
            TabSlotBounds(leftPx = 0f, widthPx = 40f),   // center = 20
            TabSlotBounds(leftPx = 40f, widthPx = 80f),  // center = 80
            TabSlotBounds(leftPx = 120f, widthPx = 50f), // center = 145
            TabSlotBounds(leftPx = 170f, widthPx = 90f), // center = 215
            TabSlotBounds(leftPx = 260f, widthPx = 60f)  // center = 290
        )
        assertEquals(0, CapsuleGestureMath.findNearestTabIndex(45f, unevenBounds))
        assertEquals(1, CapsuleGestureMath.findNearestTabIndex(55f, unevenBounds))
        assertEquals(2, CapsuleGestureMath.findNearestTabIndex(135f, unevenBounds))
        assertEquals(3, CapsuleGestureMath.findNearestTabIndex(200f, unevenBounds))
        assertEquals(4, CapsuleGestureMath.findNearestTabIndex(260f, unevenBounds))
    }

    @Test
    fun `disc touch target accepts center and edge grabs while rejecting distant tabs`() {
        val discX = 120f // Tab 2 (120..180)
        assertTrue(CapsuleGestureMath.isInsideIndicatorTouchTarget(150f, discX, indicatorWidth, 8f))
        assertTrue(CapsuleGestureMath.isInsideIndicatorTouchTarget(120f, discX, indicatorWidth, 8f))
        assertTrue(CapsuleGestureMath.isInsideIndicatorTouchTarget(180f, discX, indicatorWidth, 8f))
        assertTrue(CapsuleGestureMath.isInsideIndicatorTouchTarget(113f, discX, indicatorWidth, 8f))
        assertTrue(CapsuleGestureMath.isInsideIndicatorTouchTarget(187f, discX, indicatorWidth, 8f))
        assertFalse(CapsuleGestureMath.isInsideIndicatorTouchTarget(30f, discX, indicatorWidth, 8f))
        assertFalse(CapsuleGestureMath.isInsideIndicatorTouchTarget(270f, discX, indicatorWidth, 8f))
    }

    // --- DIRECT TRACKING LIFECYCLE & CONTINUOUS ALL-5-TABS MOVEMENT ---

    @Test
    fun `touching disc captures pointer immediately and moves continuously across all 5 destinations`() {
        val session = CapsuleGestureSession(config)

        // Start on HOME (index 0, indicator at x = 0..60), grab slightly off-center at x = 48
        assertTrue(
            session.beginGesture(
                pointerId = 1L,
                x = 48f,
                y = 26f,
                currentSelectedIndex = 0,
                currentVisualIndicatorX = 0f,
                indicatorWidthPx = indicatorWidth,
                tabBounds = uniformBounds,
                minIndicatorX = minX,
                maxIndicatorX = maxX,
                discTouchMarginPx = 8f
            )
        )
        assertEquals(TouchCaptureMode.DISC_DRAG, session.touchMode)
        assertEquals(CapsuleGestureState.DRAGGING, session.state)

        // Move slowly (+2px) -> follows immediately with zero dead-zone lag
        val slowStep = session.onMove(1L, 50f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f)
        assertTrue(slowStep is MoveOutcome.DirectTrack)
        slowStep as MoveOutcome.DirectTrack
        assertEquals(2f, slowStep.indicatorX, 0.001f)
        assertEquals(0, slowStep.nearestIndex)

        // Pass continuously through IMAGES (1), VIDEOS (2), FILES (3), SETTINGS (4)
        val atImages = session.onMove(1L, 108f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f) as MoveOutcome.DirectTrack
        assertEquals(60f, atImages.indicatorX, 0.001f)
        assertEquals(1, atImages.nearestIndex)

        val atVideos = session.onMove(1L, 168f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f) as MoveOutcome.DirectTrack
        assertEquals(120f, atVideos.indicatorX, 0.001f)
        assertEquals(2, atVideos.nearestIndex)

        val atFiles = session.onMove(1L, 228f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f) as MoveOutcome.DirectTrack
        assertEquals(180f, atFiles.indicatorX, 0.001f)
        assertEquals(3, atFiles.nearestIndex)

        val atSettings = session.onMove(1L, 288f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f) as MoveOutcome.DirectTrack
        assertEquals(240f, atSettings.indicatorX, 0.001f)
        assertEquals(4, atSettings.nearestIndex)

        val release = session.onRelease(1L, 288f, indicatorWidth, uniformBounds, minX, maxX, false)
        assertEquals(
            GestureReleaseResult.DragSnap(
                startIndex = 0,
                targetIndex = 4,
                releaseIndicatorX = 240f,
                targetIndicatorX = 240f
            ),
            release
        )
        assertEquals(CapsuleGestureState.SETTLING, session.state)
        session.markSettled()
        assertEquals(CapsuleGestureState.IDLE, session.state)
    }

    @Test
    fun `dragging in opposite direction from SETTINGS to HOME passes continuously through all items`() {
        val session = CapsuleGestureSession(config)
        assertTrue(session.beginGesture(2L, 260f, 26f, 4, 240f, indicatorWidth, uniformBounds, minX, maxX, 8f))

        val toFiles = session.onMove(2L, 200f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f) as MoveOutcome.DirectTrack
        assertEquals(180f, toFiles.indicatorX, 0.001f)
        assertEquals(3, toFiles.nearestIndex)

        val toVideos = session.onMove(2L, 140f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f) as MoveOutcome.DirectTrack
        assertEquals(120f, toVideos.indicatorX, 0.001f)
        assertEquals(2, toVideos.nearestIndex)

        val toImages = session.onMove(2L, 80f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f) as MoveOutcome.DirectTrack
        assertEquals(60f, toImages.indicatorX, 0.001f)
        assertEquals(1, toImages.nearestIndex)

        val toHome = session.onMove(2L, 20f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f) as MoveOutcome.DirectTrack
        assertEquals(0f, toHome.indicatorX, 0.001f)
        assertEquals(0, toHome.nearestIndex)

        val release = session.onRelease(2L, 20f, indicatorWidth, uniformBounds, minX, maxX, false)
        assertEquals(GestureReleaseResult.DragSnap(4, 0, 0f, 0f), release)
    }

    @Test
    fun `releasing between two icons snaps to the nearest icon center`() {
        val session = CapsuleGestureSession(config)

        // Start on IMAGES (index 1, indicatorX = 60). Drag +24px (center at 114, closer to IMAGES center 90 than VIDEOS center 150)
        assertTrue(session.beginGesture(3L, 90f, 25f, 1, 60f, indicatorWidth, uniformBounds, minX, maxX, 8f))
        session.onMove(3L, 114f, 25f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f)
        val snapBack = session.onRelease(3L, 114f, indicatorWidth, uniformBounds, minX, maxX, false) as GestureReleaseResult.DragSnap
        assertEquals(1, snapBack.targetIndex)
        assertEquals(84f, snapBack.releaseIndicatorX, 0.001f)
        assertEquals(60f, snapBack.targetIndicatorX, 0.001f)
        session.markSettled()

        // Drag +38px (indicatorX = 98, center at 128, closer to VIDEOS center 150 than IMAGES center 90)
        assertTrue(session.beginGesture(4L, 90f, 25f, 1, 60f, indicatorWidth, uniformBounds, minX, maxX, 8f))
        session.onMove(4L, 128f, 25f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f)
        val snapForward = session.onRelease(4L, 128f, indicatorWidth, uniformBounds, minX, maxX, false) as GestureReleaseResult.DragSnap
        assertEquals(2, snapForward.targetIndex)
        assertEquals(98f, snapForward.releaseIndicatorX, 0.001f)
        assertEquals(120f, snapForward.targetIndicatorX, 0.001f)
    }

    @Test
    fun `dragging past commit threshold then returning to origin resolves DragSnap without firing tap`() {
        val session = CapsuleGestureSession(config)
        assertTrue(session.beginGesture(5L, 30f, 25f, 0, 0f, indicatorWidth, uniformBounds, minX, maxX, 8f))
        session.onMove(5L, 50f, 25f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f)
        session.onMove(5L, 30f, 25f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f)
        val release = session.onRelease(5L, 30f, indicatorWidth, uniformBounds, minX, maxX, false)
        assertTrue(release is GestureReleaseResult.DragSnap)
        release as GestureReleaseResult.DragSnap
        assertEquals(0, release.targetIndex)
    }

    @Test
    fun `tapping a different tab outside disc returns Tap`() {
        val session = CapsuleGestureSession(config)
        assertTrue(session.beginGesture(6L, 210f, 25f, 0, 0f, indicatorWidth, uniformBounds, minX, maxX, 8f))
        assertEquals(TouchCaptureMode.TAB_TAP, session.touchMode)
        assertEquals(CapsuleGestureState.IDLE, session.state)

        val pending = session.onMove(6L, 212f, 26f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f)
        assertEquals(MoveOutcome.TapPending, pending)

        val release = session.onRelease(6L, 212f, indicatorWidth, uniformBounds, minX, maxX, false)
        assertEquals(GestureReleaseResult.Tap(tabIndex = 3, isSameTab = false), release)
    }

    @Test
    fun `vertical scroll before horizontal commitment cancels cleanly`() {
        val session = CapsuleGestureSession(config)
        assertTrue(session.beginGesture(7L, 30f, 25f, 0, 0f, indicatorWidth, uniformBounds, minX, maxX, 8f))

        val outcome = session.onMove(7L, 32f, 50f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f)
        assertEquals(MoveOutcome.Cancelled, outcome)
        assertEquals(CapsuleGestureState.CANCELLED, session.state)
    }

    @Test
    fun `duplicate secondary pointer is rejected while active drag is in progress`() {
        val session = CapsuleGestureSession(config)
        assertTrue(session.beginGesture(10L, 30f, 25f, 0, 0f, indicatorWidth, uniformBounds, minX, maxX, 8f))
        assertFalse(session.beginGesture(11L, 150f, 25f, 0, 0f, indicatorWidth, uniformBounds, minX, maxX, 8f))
        assertEquals(MoveOutcome.Ignored, session.onMove(11L, 210f, 25f, indicatorWidth, uniformBounds, minX, maxX, 4f, 14f, 12f))
        assertEquals(GestureReleaseResult.Ignored, session.onRelease(11L, 210f, indicatorWidth, uniformBounds, minX, maxX, false))
    }
}
