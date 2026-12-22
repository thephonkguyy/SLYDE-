package com.example.ui.components

import kotlin.math.abs

/**
 * Explicit lifecycle states for the floating capsule navigation direct touch tracking engine.
 */
enum class CapsuleGestureState {
    IDLE,
    DRAGGING,
    SETTLING,
    COMPLETED,
    CANCELLED
}

/**
 * Active pointer capture mode inside the navigation capsule.
 */
enum class TouchCaptureMode {
    NONE,
    DISC_DRAG,
    TAB_TAP
}

/**
 * Measured horizontal layout bounds of a navigation tab slot inside the capsule container.
 */
data class TabSlotBounds(
    val leftPx: Float,
    val widthPx: Float
) {
    val rightPx: Float get() = leftPx + widthPx
    val centerPx: Float get() = leftPx + widthPx / 2f
}

/**
 * Configurable touch-target, conflict-safety, and release-spring parameters
 * for direct finger tracking of the selection indicator.
 */
data class CapsuleGestureConfig(
    val discTouchMarginDp: Float = 8f,
    val dragCommitThresholdDp: Float = 4f,
    val verticalConflictThresholdDp: Float = 14f,
    val tapSlopDp: Float = 12f,
    val verticalDominanceRatio: Float = 1.4f,
    val releaseSpringDampingRatio: Float = 0.66f,
    val releaseSpringStiffness: Float = 360f
)

/**
 * Outcome emitted on every pointer move while tracked by [CapsuleGestureSession].
 */
sealed class MoveOutcome {
    data class DirectTrack(
        val indicatorX: Float,
        val nearestIndex: Int,
        val shouldConsume: Boolean
    ) : MoveOutcome()

    data object TapPending : MoveOutcome()
    data object Cancelled : MoveOutcome()
    data object Ignored : MoveOutcome()
}

/**
 * Pure, physical coordinate-space math helpers for direct finger tracking.
 *
 * Coordinate convention (left-to-right tabs: HOME -> IMAGES -> VIDEOS -> FILES -> SETTINGS):
 * - pointerDeltaX = currentPointerX - initialPointerX
 * - currentIndicatorX = (initialIndicatorX + pointerDeltaX).coerceIn(minX, maxX)
 * - Positive pointerDeltaX moves the disc RIGHT (toward higher indices: HOME -> SETTINGS)
 * - Negative pointerDeltaX moves the disc LEFT (toward lower indices: SETTINGS -> HOME)
 */
object CapsuleGestureMath {

    fun clampIndicatorX(rawX: Float, minX: Float, maxX: Float): Float {
        if (maxX <= minX) return minX
        return rawX.coerceIn(minX, maxX)
    }

    /**
     * Direct 1:1 finger tracking calculation clamped to the capsule's valid horizontal bounds.
     */
    fun computeDirectIndicatorX(
        initialIndicatorX: Float,
        pointerDeltaX: Float,
        minX: Float,
        maxX: Float
    ): Float {
        return clampIndicatorX(initialIndicatorX + pointerDeltaX, minX, maxX)
    }

    /**
     * Computes the exact indicator X coordinate that aligns the indicator center
     * with the measured center of [tabIndex].
     */
    fun indicatorXForTab(
        tabIndex: Int,
        tabBounds: List<TabSlotBounds>,
        indicatorWidthPx: Float,
        minX: Float,
        maxX: Float
    ): Float {
        if (tabBounds.isEmpty()) return minX
        val slot = tabBounds[tabIndex.coerceIn(0, tabBounds.lastIndex)]
        val centeredLeft = slot.centerPx - indicatorWidthPx / 2f
        return clampIndicatorX(centeredLeft, minX, maxX)
    }

    /**
     * Returns the index of the measured navigation item whose center is closest
     * to [indicatorCenterX]. Does not assume equal slot spacing.
     */
    fun findNearestTabIndex(
        indicatorCenterX: Float,
        tabBounds: List<TabSlotBounds>
    ): Int {
        if (tabBounds.isEmpty()) return 0
        var nearestIndex = 0
        var minDistance = Float.MAX_VALUE
        for (index in tabBounds.indices) {
            val distance = abs(tabBounds[index].centerPx - indicatorCenterX)
            if (distance < minDistance) {
                minDistance = distance
                nearestIndex = index
            }
        }
        return nearestIndex
    }

    /**
     * Continuous fractional index in [0f .. lastIndex] for inspection and diagnostics.
     */
    fun computeInterpolatedTabIndex(
        indicatorCenterX: Float,
        tabBounds: List<TabSlotBounds>
    ): Float {
        if (tabBounds.size <= 1) return 0f
        if (indicatorCenterX <= tabBounds.first().centerPx) return 0f
        if (indicatorCenterX >= tabBounds.last().centerPx) return tabBounds.lastIndex.toFloat()
        for (i in 0 until tabBounds.lastIndex) {
            val startCenter = tabBounds[i].centerPx
            val endCenter = tabBounds[i + 1].centerPx
            if (indicatorCenterX in startCenter..endCenter) {
                val span = (endCenter - startCenter).coerceAtLeast(1f)
                return i + ((indicatorCenterX - startCenter) / span).coerceIn(0f, 1f)
            }
        }
        return findNearestTabIndex(indicatorCenterX, tabBounds).toFloat()
    }

    /**
     * Resolves which tab occupies [x] based on measured slot boundaries.
     */
    fun findTabAtX(x: Float, tabBounds: List<TabSlotBounds>): Int {
        if (tabBounds.isEmpty()) return 0
        for (index in tabBounds.indices) {
            val slot = tabBounds[index]
            if (x >= slot.leftPx && x <= slot.rightPx) {
                return index
            }
        }
        return findNearestTabIndex(x, tabBounds)
    }

    /**
     * Hit-tests whether a touch down falls anywhere within the transparent selection disc's
     * touch target (including an optional ergonomic edge margin).
     */
    fun isInsideIndicatorTouchTarget(
        pointerX: Float,
        indicatorX: Float,
        indicatorWidthPx: Float,
        extraPaddingPx: Float = 0f
    ): Boolean {
        val effectiveWidth = indicatorWidthPx.coerceAtLeast(1f)
        val start = indicatorX - extraPaddingPx
        val end = indicatorX + effectiveWidth + extraPaddingPx
        return pointerX in start..end
    }
}

/**
 * Result of finishing an active pointer interaction in [CapsuleGestureSession].
 */
sealed class GestureReleaseResult {
    data class Tap(val tabIndex: Int, val isSameTab: Boolean) : GestureReleaseResult()
    data class DragSnap(
        val startIndex: Int,
        val targetIndex: Int,
        val releaseIndicatorX: Float,
        val targetIndicatorX: Float
    ) : GestureReleaseResult()

    data object Ignored : GestureReleaseResult()
}

/**
 * Pure Kotlin state machine enforcing:
 * - Immediate pointer capture and direct dragging when touching the selection disc
 * - Single active pointer ownership (rejects competing secondary fingers)
 * - Continuous position tracking clamped to measured capsule bounds
 * - Vertical scroll conflict protection before drag commitment
 * - Normal tap recognition on navigation icons outside the disc
 * - Clean cancellation and reset on interrupted gestures
 */
class CapsuleGestureSession(
    private val config: CapsuleGestureConfig = CapsuleGestureConfig()
) {
    var state: CapsuleGestureState = CapsuleGestureState.IDLE
        private set

    var touchMode: TouchCaptureMode = TouchCaptureMode.NONE
        private set

    var activePointerId: Long? = null
        private set

    var startIndex: Int = 0
        private set

    var downTabIndex: Int = 0
        private set

    var initialPointerX: Float = 0f
        private set

    var initialPointerY: Float = 0f
        private set

    var initialIndicatorX: Float = 0f
        private set

    var currentIndicatorX: Float = 0f
        private set

    var liveNearestIndex: Int = 0
        private set

    var hasCommittedDrag: Boolean = false
        private set

    var maxHorizontalTravelPx: Float = 0f
        private set

    fun beginGesture(
        pointerId: Long,
        x: Float,
        y: Float,
        currentSelectedIndex: Int,
        currentVisualIndicatorX: Float,
        indicatorWidthPx: Float,
        tabBounds: List<TabSlotBounds>,
        minIndicatorX: Float,
        maxIndicatorX: Float,
        discTouchMarginPx: Float
    ): Boolean {
        if (activePointerId != null && activePointerId != pointerId) {
            return false
        }
        if (state == CapsuleGestureState.DRAGGING) {
            return false
        }

        val lastIndex = (tabBounds.size - 1).coerceAtLeast(0)
        val clampedStart = currentSelectedIndex.coerceIn(0, lastIndex)
        val clampedVisualX = CapsuleGestureMath.clampIndicatorX(
            currentVisualIndicatorX,
            minIndicatorX,
            maxIndicatorX
        )

        val touchedDisc = CapsuleGestureMath.isInsideIndicatorTouchTarget(
            pointerX = x,
            indicatorX = clampedVisualX,
            indicatorWidthPx = indicatorWidthPx,
            extraPaddingPx = discTouchMarginPx
        )

        activePointerId = pointerId
        initialPointerX = x
        initialPointerY = y
        initialIndicatorX = clampedVisualX
        currentIndicatorX = clampedVisualX
        startIndex = clampedStart
        downTabIndex = CapsuleGestureMath.findTabAtX(x, tabBounds)
        hasCommittedDrag = false
        maxHorizontalTravelPx = 0f

        if (touchedDisc) {
            touchMode = TouchCaptureMode.DISC_DRAG
            state = CapsuleGestureState.DRAGGING
            liveNearestIndex = CapsuleGestureMath.findNearestTabIndex(
                indicatorCenterX = clampedVisualX + indicatorWidthPx / 2f,
                tabBounds = tabBounds
            )
        } else {
            touchMode = TouchCaptureMode.TAB_TAP
            state = CapsuleGestureState.IDLE
            liveNearestIndex = clampedStart
        }

        return true
    }

    fun onMove(
        pointerId: Long,
        x: Float,
        y: Float,
        indicatorWidthPx: Float,
        tabBounds: List<TabSlotBounds>,
        minIndicatorX: Float,
        maxIndicatorX: Float,
        dragCommitThresholdPx: Float,
        verticalConflictThresholdPx: Float,
        tapSlopPx: Float
    ): MoveOutcome {
        if (pointerId != activePointerId) {
            return MoveOutcome.Ignored
        }

        val deltaX = x - initialPointerX
        val deltaY = y - initialPointerY

        return when (touchMode) {
            TouchCaptureMode.DISC_DRAG -> {
                val absX = abs(deltaX)
                val absY = abs(deltaY)
                if (absX > maxHorizontalTravelPx) {
                    maxHorizontalTravelPx = absX
                }

                if (!hasCommittedDrag) {
                    if (absY >= verticalConflictThresholdPx &&
                        absY > absX * config.verticalDominanceRatio
                    ) {
                        cancelActiveGesture()
                        return MoveOutcome.Cancelled
                    }
                    if (maxHorizontalTravelPx >= dragCommitThresholdPx) {
                        hasCommittedDrag = true
                    }
                }

                val nextX = CapsuleGestureMath.computeDirectIndicatorX(
                    initialIndicatorX = initialIndicatorX,
                    pointerDeltaX = deltaX,
                    minX = minIndicatorX,
                    maxX = maxIndicatorX
                )
                currentIndicatorX = nextX
                val nearest = CapsuleGestureMath.findNearestTabIndex(
                    indicatorCenterX = nextX + indicatorWidthPx / 2f,
                    tabBounds = tabBounds
                )
                liveNearestIndex = nearest

                MoveOutcome.DirectTrack(
                    indicatorX = nextX,
                    nearestIndex = nearest,
                    shouldConsume = hasCommittedDrag || absX >= 1f
                )
            }

            TouchCaptureMode.TAB_TAP -> {
                if (abs(deltaX) > tapSlopPx || abs(deltaY) > tapSlopPx) {
                    cancelActiveGesture()
                    MoveOutcome.Cancelled
                } else {
                    MoveOutcome.TapPending
                }
            }

            TouchCaptureMode.NONE -> MoveOutcome.Ignored
        }
    }

    fun onRelease(
        pointerId: Long,
        x: Float,
        indicatorWidthPx: Float,
        tabBounds: List<TabSlotBounds>,
        minIndicatorX: Float,
        maxIndicatorX: Float,
        isConsumed: Boolean
    ): GestureReleaseResult {
        if (pointerId != activePointerId) {
            return GestureReleaseResult.Ignored
        }

        val capturedMode = touchMode
        val capturedStart = startIndex
        val capturedDownTab = downTabIndex
        val committed = hasCommittedDrag
        val maxTravel = maxHorizontalTravelPx
        val deltaX = x - initialPointerX

        activePointerId = null
        touchMode = TouchCaptureMode.NONE
        hasCommittedDrag = false
        maxHorizontalTravelPx = 0f

        return when (capturedMode) {
            TouchCaptureMode.TAB_TAP -> {
                if (isConsumed) {
                    state = CapsuleGestureState.CANCELLED
                    GestureReleaseResult.Ignored
                } else {
                    state = CapsuleGestureState.SETTLING
                    GestureReleaseResult.Tap(
                        tabIndex = capturedDownTab,
                        isSameTab = capturedDownTab == capturedStart
                    )
                }
            }

            TouchCaptureMode.DISC_DRAG -> {
                if (!committed && isConsumed) {
                    state = CapsuleGestureState.CANCELLED
                    return GestureReleaseResult.Ignored
                }

                // Pure stationary touch on the disc without dragging -> keep current tab
                if (!committed && maxTravel < 2f) {
                    state = CapsuleGestureState.SETTLING
                    return GestureReleaseResult.Tap(
                        tabIndex = capturedStart,
                        isSameTab = true
                    )
                }

                val releaseX = CapsuleGestureMath.computeDirectIndicatorX(
                    initialIndicatorX = initialIndicatorX,
                    pointerDeltaX = deltaX,
                    minX = minIndicatorX,
                    maxX = maxIndicatorX
                )
                val targetIndex = CapsuleGestureMath.findNearestTabIndex(
                    indicatorCenterX = releaseX + indicatorWidthPx / 2f,
                    tabBounds = tabBounds
                )
                val targetX = CapsuleGestureMath.indicatorXForTab(
                    tabIndex = targetIndex,
                    tabBounds = tabBounds,
                    indicatorWidthPx = indicatorWidthPx,
                    minX = minIndicatorX,
                    maxX = maxIndicatorX
                )
                currentIndicatorX = releaseX
                liveNearestIndex = targetIndex
                state = CapsuleGestureState.SETTLING

                GestureReleaseResult.DragSnap(
                    startIndex = capturedStart,
                    targetIndex = targetIndex,
                    releaseIndicatorX = releaseX,
                    targetIndicatorX = targetX
                )
            }

            TouchCaptureMode.NONE -> GestureReleaseResult.Ignored
        }
    }

    fun cancelActiveGesture() {
        state = CapsuleGestureState.CANCELLED
        touchMode = TouchCaptureMode.NONE
        activePointerId = null
        hasCommittedDrag = false
        maxHorizontalTravelPx = 0f
    }

    fun markSettled() {
        if (state == CapsuleGestureState.SETTLING) {
            state = CapsuleGestureState.COMPLETED
        }
        state = CapsuleGestureState.IDLE
    }

    fun reset() {
        state = CapsuleGestureState.IDLE
        touchMode = TouchCaptureMode.NONE
        activePointerId = null
        hasCommittedDrag = false
        maxHorizontalTravelPx = 0f
    }
}
