package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Velocity
import com.example.data.system.DisplayRefreshRateHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Configuration governing the scroll-triggered symmetrical liquid-morph navigation transition.
 *
 * Defaults tune the animation to feel calm, physically cohesive, and responsive:
 * - Downward scroll beyond [collapseThresholdPx] begins compressing toward `1.0f`.
 * - Upward scroll beyond [expandThresholdPx] immediately restores toward `0.0f`.
 * - Idle pause of [idleRestoreDelayMs] (within the 250–400 ms sweet spot) restores smoothly.
 */
data class LiquidMorphConfig(
    val collapseThresholdPx: Float = 22f,
    val expandThresholdPx: Float = 14f,
    val velocityCollapseThresholdPxPerSec: Float = 160f,
    val velocityExpandThresholdPxPerSec: Float = 120f,
    val idleRestoreDelayMs: Long = 320L,
    val dragPauseSafetyDelayMs: Long = 460L,
    val collapseDurationMs: Int = 380,
    val expandDurationMs: Int = 420,
    val minCollapseDurationMs: Int = 250,
    val arcHeightDp: Float = 3.2f,
    val anchorPulseScale: Float = 0.045f,
    val compressedTouchThreshold: Float = 0.15f
)

/**
 * Pure Kotlin scroll-gesture state tracker used by [LiquidMorphController] and unit tests.
 * Uses strict vertical direction tracking so tiny jitters and horizontal gestures never trigger morphing.
 */
class LiquidMorphScrollTracker(
    private val config: LiquidMorphConfig = LiquidMorphConfig()
) {
    var accumulatedDownPx: Float = 0f
        private set

    var accumulatedUpPx: Float = 0f
        private set

    var isCollapsedRequested: Boolean = false
        private set

    var lastVelocityYPxPerSec: Float = 0f
        private set

    sealed interface ScrollAction {
        data object None : ScrollAction
        data class Collapse(val speedFactor: Float) : ScrollAction
        data object Expand : ScrollAction
    }

    /**
     * Evaluates a consumed vertical scroll delta from [NestedScrollConnection.onPostScroll].
     * In Compose, negative `consumedY` means the user scrolled **down** through content;
     * positive `consumedY` means the user scrolled **up** toward the top.
     */
    fun onVerticalScrollConsumed(
        consumedY: Float,
        source: NestedScrollSource
    ): ScrollAction {
        if (!consumedY.isFinite() || abs(consumedY) < 0.5f) {
            return ScrollAction.None
        }

        return if (consumedY < 0f) {
            // Downward content scroll
            accumulatedUpPx = 0f
            accumulatedDownPx += abs(consumedY)
            if (accumulatedDownPx >= config.collapseThresholdPx) {
                isCollapsedRequested = true
                val speedFactor = if (source == NestedScrollSource.SideEffect) {
                    1.25f
                } else {
                    (abs(consumedY) / 48f).coerceIn(0.6f, 1.5f)
                }
                ScrollAction.Collapse(speedFactor = speedFactor)
            } else {
                ScrollAction.None
            }
        } else {
            // Upward content scroll
            accumulatedDownPx = 0f
            accumulatedUpPx += consumedY
            if (accumulatedUpPx >= config.expandThresholdPx || isCollapsedRequested) {
                if (accumulatedUpPx >= config.expandThresholdPx) {
                    isCollapsedRequested = false
                    ScrollAction.Expand
                } else {
                    ScrollAction.None
                }
            } else {
                ScrollAction.None
            }
        }
    }

    /**
     * Evaluates vertical fling velocity when a pointer lifts or a fling settles.
     * Negative velocity means continuing downward; positive velocity means flicking upward.
     */
    fun onVerticalFlingVelocity(velocityY: Float): ScrollAction {
        if (!velocityY.isFinite()) return ScrollAction.None
        lastVelocityYPxPerSec = velocityY
        return when {
            velocityY >= config.velocityExpandThresholdPxPerSec && isCollapsedRequested -> {
                resetAccumulators()
                isCollapsedRequested = false
                ScrollAction.Expand
            }
            velocityY <= -config.velocityCollapseThresholdPxPerSec -> {
                val speedFactor = (abs(velocityY) / 1400f).coerceIn(0.85f, 1.6f)
                isCollapsedRequested = true
                ScrollAction.Collapse(speedFactor = speedFactor)
            }
            else -> ScrollAction.None
        }
    }

    fun markExpanded() {
        isCollapsedRequested = false
        resetAccumulators()
    }

    private fun resetAccumulators() {
        accumulatedDownPx = 0f
        accumulatedUpPx = 0f
    }
}

/**
 * Coordinates the single shared normalized animation progress (`0f` = expanded 5-tab capsule +
 * separate Swipe button, `1f` = compressed Home droplet + Swipe droplet) across all screens.
 *
 * Reversing expansion drives the exact same [progress] value back toward `0f` so left and right
 * sides remain 100% synchronized and mid-flight interruptions never jump or snap.
 */
@Stable
class LiquidMorphController(
    private val scope: CoroutineScope,
    val config: LiquidMorphConfig = LiquidMorphConfig()
) {
    private val progressAnimatable = Animatable(0f)
    private val tracker = LiquidMorphScrollTracker(config)

    private var morphJob: Job? = null
    private var idleRestoreJob: Job? = null
    private var frameProbeJob: Job? = null
    private var isEnabled: Boolean = true
    private var isAnimationsEnabled: Boolean = true
    private var currentTarget: Float = 0f

    /**
     * Real frame-timing diagnostics recorder active strictly while morph motion runs.
     */
    val frameMetrics: LiquidMorphFrameMetrics = LiquidMorphFrameMetrics()

    // Calm, controlled non-bouncing curves matched symmetrically for both sides
    private val collapseEase = CubicBezierEasing(0.28f, 0.0f, 0.18f, 1.0f)
    private val expandEase = CubicBezierEasing(0.18f, 0.88f, 0.24f, 1.0f)

    /**
     * Normalized progress in `[0f..1f]`.
     * Read inside `graphicsLayer` or `DrawScope` blocks to avoid recomposing on every frame.
     */
    val progress: Float
        get() = progressAnimatable.value.coerceIn(0f, 1f)

    /**
     * Normalized instantaneous motion energy in `[0f..1f]` derived from the shared timeline's
     * real velocity (`progress/sec`). Drives synchronized refraction & Fresnel shimmer continuously.
     */
    val motionEnergy: Float
        get() = (abs(progressAnimatable.velocity.safeFinite(0f)) / 3.2f).coerceIn(0f, 1f)

    /**
     * True strictly while any visual morph is active (`progress > 0.0005f`).
     * Resting frames (`0f`) bypass the morph contour layer entirely for zero extra overhead.
     */
    val isMorphing: Boolean by derivedStateOf {
        progressAnimatable.value > 0.0005f
    }

    /**
     * When true, only Home and Swipe accept touch events; absorbed/shrinking tabs cannot intercept.
     */
    val isCompressedInteractive: Boolean by derivedStateOf {
        progressAnimatable.value >= config.compressedTouchThreshold
    }

    fun updateTargetRefreshRate(refreshRateHz: Float) {
        frameMetrics.setTargetRefreshRate(refreshRateHz)
    }

    /**
     * Nested scroll observer attached once above the screen container (e.g., `NavHost`).
     * Handles lists, grids, nested scrolling containers, flings, and horizontal gesture rejection.
     */
    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (!isEnabled) return Offset.Zero
            // Ignore horizontal-dominant gestures cleanly
            if (abs(consumed.x) > abs(consumed.y) * 1.25f) {
                return Offset.Zero
            }
            if (abs(consumed.y) < 0.5f) {
                return Offset.Zero
            }

            when (val action = tracker.onVerticalScrollConsumed(consumed.y, source)) {
                is LiquidMorphScrollTracker.ScrollAction.Collapse -> {
                    animateToCollapsed(speedFactor = action.speedFactor)
                    scheduleIdleRestore(delayMs = config.dragPauseSafetyDelayMs)
                }
                LiquidMorphScrollTracker.ScrollAction.Expand -> {
                    cancelIdleRestore()
                    animateToExpanded()
                }
                LiquidMorphScrollTracker.ScrollAction.None -> {
                    if (tracker.isCollapsedRequested && consumed.y < 0f) {
                        // Keep compressed while user continues scrolling downward
                        scheduleIdleRestore(delayMs = config.dragPauseSafetyDelayMs)
                    }
                }
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (!isEnabled) return Velocity.Zero
            when (val action = tracker.onVerticalFlingVelocity(consumed.y)) {
                is LiquidMorphScrollTracker.ScrollAction.Collapse -> {
                    animateToCollapsed(speedFactor = action.speedFactor)
                    scheduleIdleRestore(delayMs = config.idleRestoreDelayMs)
                }
                LiquidMorphScrollTracker.ScrollAction.Expand -> {
                    cancelIdleRestore()
                    animateToExpanded()
                }
                LiquidMorphScrollTracker.ScrollAction.None -> {
                    // Always guarantee restoration once scrolling goes idle
                    if (tracker.isCollapsedRequested || progressAnimatable.value > 0.001f || currentTarget > 0.001f) {
                        scheduleIdleRestore(delayMs = config.idleRestoreDelayMs)
                    }
                }
            }
            return Velocity.Zero
        }
    }

    fun updateFlags(enabled: Boolean, animationsEnabled: Boolean) {
        this.isEnabled = enabled
        this.isAnimationsEnabled = animationsEnabled
        if (!enabled) {
            resetToExpanded(immediate = true)
        }
    }

    /**
     * Smoothly drives compression toward `1.0f` without restarting if already moving to `1.0f`.
     * Preserves wall-clock duration identically across 60 Hz, 90 Hz, and 120 Hz displays.
     */
    fun animateToCollapsed(speedFactor: Float = 1f) {
        if (!isEnabled) return
        if (currentTarget == 1f && (morphJob?.isActive == true || progressAnimatable.value >= 0.9995f)) {
            return
        }
        currentTarget = 1f
        val remaining = (1f - progressAnimatable.value).coerceIn(0f, 1f)
        if (remaining <= 0.0005f) {
            morphJob?.cancel()
            stopFrameProbe()
            return
        }
        val scaledDuration = if (isAnimationsEnabled) {
            val base = (config.collapseDurationMs / speedFactor.coerceIn(0.8f, 1.5f)).toInt()
            (base * (0.35f + 0.65f * remaining)).toInt()
                .coerceIn(config.minCollapseDurationMs / 2, config.collapseDurationMs)
        } else {
            0
        }
        morphJob?.cancel()
        morphJob = scope.launch {
            if (scaledDuration == 0) {
                progressAnimatable.snapTo(1f)
            } else {
                startFrameProbe()
                try {
                    progressAnimatable.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = scaledDuration, easing = collapseEase)
                    )
                } finally {
                    stopFrameProbe()
                }
            }
        }
    }

    /**
     * Smoothly reverses the shared progress back to `0.0f` from its current value
     * with immediate response and zero snapping.
     */
    fun animateToExpanded() {
        tracker.markExpanded()
        if (currentTarget == 0f && (morphJob?.isActive == true || progressAnimatable.value <= 0.0005f)) {
            return
        }
        currentTarget = 0f
        val remaining = progressAnimatable.value.coerceIn(0f, 1f)
        if (remaining <= 0.0005f) {
            morphJob?.cancel()
            stopFrameProbe()
            return
        }
        val scaledDuration = if (isAnimationsEnabled) {
            (config.expandDurationMs * (0.35f + 0.65f * remaining)).toInt()
                .coerceIn(140, config.expandDurationMs)
        } else {
            0
        }
        morphJob?.cancel()
        morphJob = scope.launch {
            if (scaledDuration == 0) {
                progressAnimatable.snapTo(0f)
            } else {
                startFrameProbe()
                try {
                    progressAnimatable.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = scaledDuration, easing = expandEase)
                    )
                } finally {
                    stopFrameProbe()
                }
            }
        }
    }

    /**
     * Restores the bar cleanly (used on route transitions, tab switches, or teardown).
     */
    fun resetToExpanded(immediate: Boolean = false) {
        cancelIdleRestore()
        tracker.markExpanded()
        currentTarget = 0f
        morphJob?.cancel()
        stopFrameProbe()
        if (immediate || !isAnimationsEnabled) {
            morphJob = scope.launch {
                progressAnimatable.snapTo(0f)
            }
        } else {
            animateToExpanded()
        }
    }

    internal suspend fun snapProgressForTest(value: Float) {
        cancelIdleRestore()
        morphJob?.cancel()
        stopFrameProbe()
        val clamped = value.coerceIn(0f, 1f)
        currentTarget = clamped
        if (clamped <= 0.0005f) {
            tracker.markExpanded()
        }
        progressAnimatable.snapTo(clamped)
    }

    private fun startFrameProbe() {
        frameProbeJob?.cancel()
        frameMetrics.beginSession()
        frameProbeJob = scope.launch {
            while (true) {
                val frameNanos = withFrameNanos { it }
                frameMetrics.recordFrameNanos(frameNanos)
            }
        }
    }

    private fun stopFrameProbe() {
        frameProbeJob?.cancel()
        frameProbeJob = null
    }

    private fun scheduleIdleRestore(delayMs: Long) {
        idleRestoreJob?.cancel()
        idleRestoreJob = scope.launch {
            delay(delayMs.coerceIn(200L, 600L))
            animateToExpanded()
        }
    }

    private fun cancelIdleRestore() {
        idleRestoreJob?.cancel()
        idleRestoreJob = null
    }

    internal fun dispose() {
        stopFrameProbe()
        idleRestoreJob?.cancel()
        morphJob?.cancel()
    }
}

@Composable
fun rememberLiquidMorphController(
    enabled: Boolean = true,
    animationsEnabled: Boolean = true,
    config: LiquidMorphConfig = LiquidMorphConfig()
): LiquidMorphController {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activeHz = remember(context) {
        DisplayRefreshRateHelper.queryDisplayInfo(context).activeHz
    }
    val controller = remember(scope, config) {
        LiquidMorphController(scope = scope, config = config)
    }
    controller.updateTargetRefreshRate(activeHz)
    controller.updateFlags(enabled = enabled, animationsEnabled = animationsEnabled)
    DisposableEffect(controller) {
        onDispose {
            controller.dispose()
        }
    }
    return controller
}

/**
 * Snapshot of measured Row geometry in Row-local pixel coordinates.
 */
data class LiquidMorphRowGeometry(
    val rowWidthPx: Float,
    val capsuleLeftPx: Float,
    val capsuleRightPx: Float,
    val capsuleHeightPx: Float,
    val swipeCenterX: Float,
    val swipeRadiusPx: Float,
    val tabCentersInRowPx: List<Float>
) {
    val capsuleWidthPx: Float get() = (capsuleRightPx - capsuleLeftPx).coerceAtLeast(1f)
    val halfHeightPx: Float get() = (capsuleHeightPx * 0.5f).coerceAtLeast(1f)
    val centerY: Float get() = capsuleHeightPx * 0.5f
    val compressedAnchorRadiusPx: Float get() = minOf(halfHeightPx, swipeRadiusPx).coerceAtLeast(1f)
    val homeCenterX: Float get() = tabCentersInRowPx.firstOrNull() ?: (capsuleLeftPx + compressedAnchorRadiusPx)
    // Mirror the left compressed anchor flush with capsuleLeftPx just like Swipe is flush with the right edge,
    // so both circles sit at equal screen margins with identical diameters.
    val leftAnchorCenterX: Float get() = capsuleLeftPx + compressedAnchorRadiusPx
    val rightAnchorCenterX: Float get() = swipeCenterX
}

/**
 * Symmetrical per-tab visual transform derived from the single shared `progress ∈ [0f, 1f]`.
 */
data class TabMorphTransform(
    val translationX: Float,
    val translationY: Float,
    val scale: Float,
    val alpha: Float,
    val travelFraction: Float
)

/**
 * Continuous SDF / metaball shape descriptors shared identically by the API 33+ AGSL shader
 * and the API 24–32 Canvas cubic-Bézier liquid contour fallback.
 */
data class LiquidMorphContourState(
    val progress: Float,
    // Left anchor rounded pill (Home) -> exact circle at p = 1
    val leftCapsuleMinX: Float,
    val leftCapsuleMaxX: Float,
    val leftCapsuleRadius: Float,
    // Left retreating droplet (Gallery + Player merging into Home)
    val leftLobeCenterX: Float,
    val leftLobeRadius: Float,
    // Right advancing rounded pill (Explorer + Settings flowing across gap into Swipe)
    val rightCapsuleMinX: Float,
    val rightCapsuleMaxX: Float,
    val rightCapsuleRadius: Float,
    // Right stationary anchor circle (Swipe Cleaner)
    val rightAnchorCenterX: Float,
    val rightAnchorRadius: Float,
    // Smooth-minimum blend radii (surface-tension liquid necks)
    val kCenterNeckPx: Float,
    val kLeftMergePx: Float,
    val kRightBridgePx: Float,
    // Subtle symmetrical anchor absorption pulse
    val anchorPulseScale: Float
)

/**
 * Pure, allocation-free math & geometry engine guaranteeing 100% left-right symmetry
 * across every frame of collapse (`0 -> 1`) and expansion (`1 -> 0`).
 */
object LiquidMorphMath {

    fun clamp01(value: Float): Float = value.safeFinite(0f).coerceIn(0f, 1f)

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun lerp(start: Float, stop: Float, fraction: Float): Float {
        return start + (stop - start) * fraction
    }

    /**
     * Exact symmetrical travel fraction shared by:
     * - Pair A (indices 1 & 4: Gallery on left, Settings on right)
     * - Pair B (indices 2 & 3: Player on left, Explorer on right)
     */
    fun pairNearTravel(progress: Float): Float = smoothstep(0.00f, 0.72f, clamp01(progress))
    fun pairFarTravel(progress: Float): Float = smoothstep(0.05f, 0.84f, clamp01(progress))

    /**
     * Symmetrical scale curve for a given tab index (`0` = Home, `1..2` = left group, `3..4` = right group).
     */
    fun tabScale(index: Int, progress: Float, config: LiquidMorphConfig = LiquidMorphConfig()): Float {
        val p = clamp01(progress)
        return when (index) {
            0 -> 1f + anchorPulse(p, config)
            1, 4 -> lerp(1f, 0.32f, pairNearTravel(p))
            2, 3 -> lerp(1f, 0.26f, pairFarTravel(p))
            else -> 1f
        }
    }

    /**
     * Symmetrical opacity curve for a given tab index.
     * Home (`0`) remains 100% opaque and recognizable throughout the entire animation.
     */
    fun tabAlpha(index: Int, progress: Float): Float {
        val p = clamp01(progress)
        return when (index) {
            0 -> 1f
            1, 4 -> 1f - smoothstep(0.24f, 0.68f, p)
            2, 3 -> 1f - smoothstep(0.32f, 0.80f, p)
            else -> 1f
        }
    }

    /**
     * Subtle symmetrical absorption swell on both stationary anchors (Home & Swipe)
     * as the incoming droplets merge into them.
     */
    fun anchorPulse(progress: Float, config: LiquidMorphConfig = LiquidMorphConfig()): Float {
        val p = clamp01(progress)
        val wave = smoothstep(0.42f, 0.98f, p)
        return sin(wave * PI).toFloat() * config.anchorPulseScale
    }

    /**
     * Computes exact per-tab translation, curved trajectory arc, scale, and alpha.
     * - Index 0 (Home): glides horizontally along `dy = 0` from its slot center to `leftAnchorCenterX`
     *   so it remains dead-center inside the circular Home droplet at `p = 1` and returns cleanly at `p = 0`.
     * - Indices 1, 2 (Gallery, Player): flow LEFT into Home along mirrored curves.
     * - Indices 3, 4 (Explorer, Settings): flow RIGHT into the separate Swipe button along mirrored curves.
     */
    fun computeTabTransform(
        index: Int,
        progress: Float,
        geometry: LiquidMorphRowGeometry,
        arcHeightPx: Float,
        config: LiquidMorphConfig = LiquidMorphConfig()
    ): TabMorphTransform {
        val p = clamp01(progress)
        if (p <= 0.0001f || index !in geometry.tabCentersInRowPx.indices) {
            return TabMorphTransform(
                translationX = 0f,
                translationY = 0f,
                scale = 1f + if (index == 0) anchorPulse(p, config) else 0f,
                alpha = 1f,
                travelFraction = 0f
            )
        }

        val startCenterX = geometry.tabCentersInRowPx[index]
        if (index == 0) {
            val anchorTravel = smoothstep(0.00f, 0.84f, p)
            val dx = (geometry.leftAnchorCenterX - startCenterX) * anchorTravel
            return TabMorphTransform(
                translationX = dx,
                translationY = 0f,
                scale = 1f + anchorPulse(p, config),
                alpha = 1f,
                travelFraction = anchorTravel
            )
        }

        val isLeftGroup = index == 1 || index == 2
        val targetCenterX = if (isLeftGroup) geometry.leftAnchorCenterX else geometry.rightAnchorCenterX
        val isNearPair = index == 1 || index == 4

        val travel = if (isNearPair) pairNearTravel(p) else pairFarTravel(p)
        // Subtle mirrored vertical arc: Pair A (Gallery/Settings) arches gently upward,
        // Pair B (Player/Explorer) arches gently downward — mathematically mirror-symmetric!
        val arcSign = if (isNearPair) -1f else 1f
        val dy = arcSign * arcHeightPx * sin(travel * PI).toFloat()
        val dx = (targetCenterX - startCenterX) * travel

        return TabMorphTransform(
            translationX = dx,
            translationY = dy,
            scale = tabScale(index, p, config),
            alpha = tabAlpha(index, p),
            travelFraction = travel
        )
    }

    /**
     * Writes the unified 4-shape liquid-droplet contour into a pre-allocated [MutableLiquidMorphContour]
     * with ZERO heap allocations — ideal for 90/120 Hz draw passes.
     */
    fun writeContourState(
        out: MutableLiquidMorphContour,
        progress: Float,
        geometry: LiquidMorphRowGeometry,
        densityPxPerDp: Float,
        config: LiquidMorphConfig = LiquidMorphConfig()
    ) {
        val p = clamp01(progress)
        val halfH = geometry.halfHeightPx
        val capLeft = geometry.capsuleLeftPx
        val capRight = geometry.capsuleRightPx
        val capMid = (capLeft + capRight) * 0.5f
        val leftAnchor = geometry.leftAnchorCenterX
        val rightAnchor = geometry.rightAnchorCenterX
        val swipeR = geometry.swipeRadiusPx.coerceAtLeast(1f)
        val targetAnchorR = geometry.compressedAnchorRadiusPx
        val pulse = anchorPulse(p, config)

        // Shared mirror-symmetric retraction & radius curves so left and right deform identically
        val centerWaist = sin(smoothstep(0.0f, 0.90f, p) * PI).toFloat()
        val radiusSettle = smoothstep(0.20f, 0.94f, p)
        val waistScale = 1f - 0.03f * centerWaist
        val outerRetract = smoothstep(0.00f, 0.80f, p)
        val innerRetract = smoothstep(0.00f, 0.84f, p)

        val sharedBodyR = lerp(halfH, targetAnchorR, radiusSettle) * waistScale
        val anchorRRight = lerp(swipeR, targetAnchorR, radiusSettle)

        // Left anchor capsule outer edges retract symmetrically into circular Home droplet
        val leftOuterEdge = lerp(capLeft, leftAnchor - sharedBodyR, outerRetract)
        val leftInnerEdge = lerp(capMid + halfH * 0.22f, leftAnchor + sharedBodyR, innerRetract)
        val leftMinX = leftOuterEdge + sharedBodyR
        val leftMaxX = (leftInnerEdge - sharedBodyR).coerceAtLeast(leftMinX)

        // Left retreating lobe carrying Gallery + Player into Home; shrinks cleanly to 0 before p = 1
        // so the settled Home contour is a mathematically pure circle with zero residual oval bulge.
        val playerStart = geometry.tabCentersInRowPx.getOrElse(2) { capMid }
        val leftLobeX = lerp(playerStart, leftAnchor, smoothstep(0.02f, 0.84f, p))
        val leftLobeFade = 1f - smoothstep(0.76f, 0.96f, p)
        val leftLobeR = (sharedBodyR * lerp(0.90f, 0.42f, smoothstep(0.18f, 0.88f, p)) * leftLobeFade)
            .coerceAtLeast(0f)

        // Right advancing lobe outer edges flow symmetrically across gap into Swipe circle
        val rightInnerEdge = lerp(capMid - halfH * 0.22f, rightAnchor - sharedBodyR, innerRetract)
        val rightOuterEdge = lerp(capRight, rightAnchor + sharedBodyR, outerRetract)
        val rightMinX = (rightInnerEdge + sharedBodyR).coerceAtMost(rightAnchor)
        val rightMaxX = (rightOuterEdge - sharedBodyR).coerceAtLeast(rightMinX)

        // Smooth-minimum (smin) liquid neck blend radii — matched symmetrically and clamped to 0 by p = 0.96
        // so both settled anchors render as pure, identical circles.
        val kCenter = (18f * densityPxPerDp) * (1f - smoothstep(0.02f, 0.44f, p))
        val bodyMergeEnvelope = smoothstep(0.04f, 0.28f, p) * (1f - smoothstep(0.70f, 0.96f, p))
        val bodyMergeK = (14f * densityPxPerDp) * bodyMergeEnvelope
        val pulseFactor = (1f + pulse * 0.45f).coerceAtMost(1.035f)
        val settled = p >= 0.96f

        out.progress = p
        out.leftCapsuleMinX = if (settled) leftAnchor else leftMinX
        out.leftCapsuleMaxX = if (settled) leftAnchor else leftMaxX
        out.leftCapsuleRadius = (if (settled) targetAnchorR else sharedBodyR) * pulseFactor
        out.leftLobeCenterX = if (settled) leftAnchor else leftLobeX
        out.leftLobeRadius = if (settled) 0f else leftLobeR
        out.rightCapsuleMinX = if (settled) rightAnchor else rightMinX
        out.rightCapsuleMaxX = if (settled) rightAnchor else rightMaxX
        out.rightCapsuleRadius = (if (settled) targetAnchorR else sharedBodyR) * pulseFactor
        out.rightAnchorCenterX = rightAnchor
        out.rightAnchorRadius = (if (settled) targetAnchorR else anchorRRight) * pulseFactor
        out.kCenterNeckPx = if (settled) 0f else kCenter.coerceAtLeast(0f)
        out.kLeftMergePx = if (settled) 0f else bodyMergeK.coerceAtLeast(0f)
        out.kRightBridgePx = if (settled) 0f else bodyMergeK.coerceAtLeast(0f)
        out.anchorPulseScale = 1f + pulse
    }

    /**
     * Convenience snapshot version for unit tests and inspection.
     */
    fun computeContourState(
        progress: Float,
        geometry: LiquidMorphRowGeometry,
        densityPxPerDp: Float,
        config: LiquidMorphConfig = LiquidMorphConfig()
    ): LiquidMorphContourState {
        val m = MutableLiquidMorphContour()
        writeContourState(m, progress, geometry, densityPxPerDp, config)
        return LiquidMorphContourState(
            progress = m.progress,
            leftCapsuleMinX = m.leftCapsuleMinX,
            leftCapsuleMaxX = m.leftCapsuleMaxX,
            leftCapsuleRadius = m.leftCapsuleRadius,
            leftLobeCenterX = m.leftLobeCenterX,
            leftLobeRadius = m.leftLobeRadius,
            rightCapsuleMinX = m.rightCapsuleMinX,
            rightCapsuleMaxX = m.rightCapsuleMaxX,
            rightCapsuleRadius = m.rightCapsuleRadius,
            rightAnchorCenterX = m.rightAnchorCenterX,
            rightAnchorRadius = m.rightAnchorRadius,
            kCenterNeckPx = m.kCenterNeckPx,
            kLeftMergePx = m.kLeftMergePx,
            kRightBridgePx = m.kRightBridgePx,
            anchorPulseScale = m.anchorPulseScale
        )
    }

    /**
     * Exact polynomial smooth-minimum used identically in the AGSL shader and CPU tests.
     */
    fun smin(a: Float, b: Float, k: Float): Float {
        if (k <= 0.0001f) return min(a, b)
        val h = max(k - abs(a - b), 0f) / k
        return min(a, b) - h * h * k * 0.25f
    }

    private fun sdHorizontalCapsule(px: Float, py: Float, minX: Float, maxX: Float, cy: Float, r: Float): Float {
        val clampedX = px.coerceIn(minX, maxX)
        val dx = px - clampedX
        val dy = py - cy
        return sqrt(dx * dx + dy * dy) - r
    }

    /**
     * Evaluates the exact signed distance at any Row-local point `(px, py)` (negative = inside glass).
     */
    fun evaluateContourSdf(
        px: Float,
        py: Float,
        centerY: Float,
        state: LiquidMorphContourState
    ): Float {
        val dLeftAnchor = sdHorizontalCapsule(px, py, state.leftCapsuleMinX, state.leftCapsuleMaxX, centerY, state.leftCapsuleRadius)
        val dLeftLobe = sdHorizontalCapsule(px, py, state.leftLobeCenterX, state.leftLobeCenterX, centerY, state.leftLobeRadius)
        val dLeft = smin(dLeftAnchor, dLeftLobe, state.kLeftMergePx)

        val dRightLobe = sdHorizontalCapsule(px, py, state.rightCapsuleMinX, state.rightCapsuleMaxX, centerY, state.rightCapsuleRadius)
        val dRightAnchor = sdHorizontalCapsule(px, py, state.rightAnchorCenterX, state.rightAnchorCenterX, centerY, state.rightAnchorRadius)
        val dRight = smin(dRightLobe, dRightAnchor, state.kRightBridgePx)

        return smin(dLeft, dRight, state.kCenterNeckPx)
    }

    fun evaluateContourSdfMutable(
        px: Float,
        py: Float,
        centerY: Float,
        state: MutableLiquidMorphContour
    ): Float {
        val dLeftAnchor = sdHorizontalCapsule(px, py, state.leftCapsuleMinX, state.leftCapsuleMaxX, centerY, state.leftCapsuleRadius)
        val dLeftLobe = sdHorizontalCapsule(px, py, state.leftLobeCenterX, state.leftLobeCenterX, centerY, state.leftLobeRadius)
        val dLeft = smin(dLeftAnchor, dLeftLobe, state.kLeftMergePx)

        val dRightLobe = sdHorizontalCapsule(px, py, state.rightCapsuleMinX, state.rightCapsuleMaxX, centerY, state.rightCapsuleRadius)
        val dRightAnchor = sdHorizontalCapsule(px, py, state.rightAnchorCenterX, state.rightAnchorCenterX, centerY, state.rightAnchorRadius)
        val dRight = smin(dRightLobe, dRightAnchor, state.kRightBridgePx)

        return smin(dLeft, dRight, state.kCenterNeckPx)
    }

    /**
     * Builds a smooth, zero-allocation reusable cubic/quadratic water-droplet [Path] matching
     * [evaluateContourSdf] for API 24–32 Canvas optics, RenderEffect blur clipping, and drop shadows.
     *
     * Reuses [outPath] and [sampleYs] across frames so zero heap churn occurs at 120 Hz.
     */
    fun buildLiquidContourPath(
        outPath: Path,
        state: LiquidMorphContourState,
        rowWidthPx: Float,
        capsuleHeightPx: Float,
        sampleYs: FloatArray
    ) {
        val m = MutableLiquidMorphContour().apply {
            progress = state.progress
            leftCapsuleMinX = state.leftCapsuleMinX
            leftCapsuleMaxX = state.leftCapsuleMaxX
            leftCapsuleRadius = state.leftCapsuleRadius
            leftLobeCenterX = state.leftLobeCenterX
            leftLobeRadius = state.leftLobeRadius
            rightCapsuleMinX = state.rightCapsuleMinX
            rightCapsuleMaxX = state.rightCapsuleMaxX
            rightCapsuleRadius = state.rightCapsuleRadius
            rightAnchorCenterX = state.rightAnchorCenterX
            rightAnchorRadius = state.rightAnchorRadius
            kCenterNeckPx = state.kCenterNeckPx
            kLeftMergePx = state.kLeftMergePx
            kRightBridgePx = state.kRightBridgePx
            anchorPulseScale = state.anchorPulseScale
        }
        buildLiquidContourPathMutable(outPath, m, rowWidthPx, capsuleHeightPx, sampleYs)
    }

    /**
     * Allocation-free variant accepting [MutableLiquidMorphContour] directly for 90/120 Hz loops.
     */
    fun buildLiquidContourPathMutable(
        outPath: Path,
        state: MutableLiquidMorphContour,
        rowWidthPx: Float,
        capsuleHeightPx: Float,
        sampleYs: FloatArray
    ) {
        outPath.reset()
        val cy = capsuleHeightPx * 0.5f

        // Emit mathematically exact circles once the droplets have separated and settled,
        // avoiding any polygonal faceting on Canvas fallbacks or drop-shadow passes.
        val separatedCircles = state.kCenterNeckPx <= 0.01f &&
            state.kLeftMergePx <= 0.01f &&
            state.kRightBridgePx <= 0.01f &&
            state.leftLobeRadius <= 0.01f &&
            abs(state.leftCapsuleMaxX - state.leftCapsuleMinX) <= 0.25f &&
            abs(state.rightCapsuleMaxX - state.rightCapsuleMinX) <= 0.25f
        if (separatedCircles) {
            val lr = state.leftCapsuleRadius.coerceAtLeast(1f)
            val lcx = (state.leftCapsuleMinX + state.leftCapsuleMaxX) * 0.5f
            outPath.addOval(Rect(lcx - lr, cy - lr, lcx + lr, cy + lr))
            val rr = max(state.rightAnchorRadius, state.rightCapsuleRadius).coerceAtLeast(1f)
            val rcx = state.rightAnchorCenterX
            outPath.addOval(Rect(rcx - rr, cy - rr, rcx + rr, cy + rr))
            return
        }

        val maxSpan = max(rowWidthPx, 1f)
        val maxStepCount = (sampleYs.size - 1).coerceAtLeast(16)

        // Helper: find vertical half-thickness at column x via binary probe of exact SDF
        fun sampleTopEdge(x: Float): Float {
            if (evaluateContourSdfMutable(x, cy, cy, state) > 0f) return -1f
            var lo = 0f
            var hi = cy
            repeat(8) {
                val mid = (lo + hi) * 0.5f
                if (evaluateContourSdfMutable(x, mid, cy, state) <= 0f) {
                    hi = mid
                } else {
                    lo = mid
                }
            }
            return (lo + hi) * 0.5f
        }

        // Sweep horizontally to emit each connected liquid droplet contour cleanly
        val stepPx = maxSpan / maxStepCount.toFloat()
        var i = 0
        while (i <= maxStepCount) {
            val x = min(i * stepPx, maxSpan)
            val y = sampleTopEdge(x)
            sampleYs[i] = y
            i++
        }

        var idx = 0
        while (idx <= maxStepCount) {
            // Skip empty outside regions
            while (idx <= maxStepCount && sampleYs[idx] < 0f) idx++
            if (idx > maxStepCount) break
            val startIdx = idx
            while (idx <= maxStepCount && sampleYs[idx] >= 0f) idx++
            val endIdx = idx - 1
            if (endIdx <= startIdx) continue

            // Refine exact left & right rounded poles so circles/caps stay razor-smooth
            val roughLeft = startIdx * stepPx
            var loL = (roughLeft - stepPx).coerceAtLeast(0f)
            var hiL = roughLeft
            repeat(7) {
                val mid = (loL + hiL) * 0.5f
                if (evaluateContourSdfMutable(mid, cy, cy, state) <= 0f) hiL = mid else loL = mid
            }
            val exactLeft = (loL + hiL) * 0.5f

            val roughRight = min(endIdx * stepPx, maxSpan)
            var loR = roughRight
            var hiR = (roughRight + stepPx).coerceAtMost(maxSpan)
            repeat(7) {
                val mid = (loR + hiR) * 0.5f
                if (evaluateContourSdfMutable(mid, cy, cy, state) <= 0f) loR = mid else hiR = mid
            }
            val exactRight = (loR + hiR) * 0.5f

            outPath.moveTo(exactLeft, cy)
            // Upper profile (left -> right)
            var j = startIdx
            while (j <= endIdx) {
                val x = min(j * stepPx, maxSpan)
                val y = sampleYs[j]
                if (j == startIdx) {
                    outPath.quadraticTo(exactLeft, y + (cy - y) * 0.35f, x, y)
                } else {
                    val prevX = min((j - 1) * stepPx, maxSpan)
                    val prevY = sampleYs[j - 1]
                    outPath.quadraticTo(prevX, prevY, (prevX + x) * 0.5f, (prevY + y) * 0.5f)
                }
                j++
            }
            val lastTopY = sampleYs[endIdx]
            outPath.quadraticTo(exactRight, lastTopY + (cy - lastTopY) * 0.35f, exactRight, cy)

            // Lower mirrored profile (right -> left)
            val lastBotY = capsuleHeightPx - lastTopY
            outPath.quadraticTo(exactRight, cy + (lastBotY - cy) * 0.65f, min(endIdx * stepPx, maxSpan), lastBotY)
            j = endIdx - 1
            while (j >= startIdx) {
                val x = min(j * stepPx, maxSpan)
                val y = capsuleHeightPx - sampleYs[j]
                val nextX = min((j + 1) * stepPx, maxSpan)
                val nextY = capsuleHeightPx - sampleYs[j + 1]
                outPath.quadraticTo(nextX, nextY, (nextX + x) * 0.5f, (nextY + y) * 0.5f)
                j--
            }
            val firstBotY = capsuleHeightPx - sampleYs[startIdx]
            outPath.quadraticTo(exactLeft, cy + (firstBotY - cy) * 0.65f, exactLeft, cy)
            outPath.close()
        }
    }

    /**
     * Checks whether a screen touch at Row-local `(x, y)` hits either the stationary Home
     * droplet or the stationary Swipe droplet while compressed.
     */
    fun hitTestCompressedAnchor(
        x: Float,
        y: Float,
        geometry: LiquidMorphRowGeometry,
        touchPaddingPx: Float
    ): CompressedAnchorHit {
        val anchorR = geometry.compressedAnchorRadiusPx
        val leftRect = Rect(
            left = geometry.leftAnchorCenterX - anchorR - touchPaddingPx,
            top = geometry.centerY - anchorR - touchPaddingPx,
            right = geometry.leftAnchorCenterX + anchorR + touchPaddingPx,
            bottom = geometry.centerY + anchorR + touchPaddingPx
        )
        if (leftRect.contains(Offset(x, y))) {
            return CompressedAnchorHit.HOME
        }
        val rightRect = Rect(
            left = geometry.rightAnchorCenterX - anchorR - touchPaddingPx,
            top = geometry.centerY - anchorR - touchPaddingPx,
            right = geometry.rightAnchorCenterX + anchorR + touchPaddingPx,
            bottom = geometry.centerY + anchorR + touchPaddingPx
        )
        if (rightRect.contains(Offset(x, y))) {
            return CompressedAnchorHit.SWIPE
        }
        return CompressedAnchorHit.NONE
    }
}

enum class CompressedAnchorHit {
    NONE,
    HOME,
    SWIPE
}

/**
 * Pre-allocated mutable contour holder eliminating per-frame data-class allocations at 90/120 Hz.
 */
class MutableLiquidMorphContour {
    var progress: Float = 0f
    var leftCapsuleMinX: Float = 0f
    var leftCapsuleMaxX: Float = 0f
    var leftCapsuleRadius: Float = 1f
    var leftLobeCenterX: Float = 0f
    var leftLobeRadius: Float = 1f
    var rightCapsuleMinX: Float = 0f
    var rightCapsuleMaxX: Float = 0f
    var rightCapsuleRadius: Float = 1f
    var rightAnchorCenterX: Float = 0f
    var rightAnchorRadius: Float = 1f
    var kCenterNeckPx: Float = 0f
    var kLeftMergePx: Float = 0f
    var kRightBridgePx: Float = 0f
    var anchorPulseScale: Float = 1f
}

/**
 * Single-build reusable path cache shared across shadow, blur-clip, and optical-body draw passes
 * so the SDF sweep runs **at most once per unique animation frame** (3x lower CPU cost at 120 Hz).
 */
class LiquidMorphPathCache(sampleResolution: Int = 129) {
    val path: Path = Path()
    val contour: MutableLiquidMorphContour = MutableLiquidMorphContour()
    private val sampleYs: FloatArray = FloatArray(sampleResolution.coerceAtLeast(65))

    private var lastProgress = -1f
    private var lastWidth = -1f
    private var lastHeight = -1f
    private var lastDensity = -1f
    private var lastCapsuleLeft = -1f
    private var lastSwipeCenter = -1f

    fun ensureBuilt(
        progress: Float,
        geometry: LiquidMorphRowGeometry,
        rowWidthPx: Float,
        densityPxPerDp: Float,
        config: LiquidMorphConfig = LiquidMorphConfig()
    ): Path {
        val p = LiquidMorphMath.clamp01(progress)
        val h = geometry.capsuleHeightPx
        val dirty = abs(p - lastProgress) > 0.0004f ||
            abs(rowWidthPx - lastWidth) > 0.5f ||
            abs(h - lastHeight) > 0.5f ||
            abs(densityPxPerDp - lastDensity) > 0.01f ||
            abs(geometry.capsuleLeftPx - lastCapsuleLeft) > 0.5f ||
            abs(geometry.swipeCenterX - lastSwipeCenter) > 0.5f
        if (dirty) {
            LiquidMorphMath.writeContourState(contour, p, geometry, densityPxPerDp, config)
            LiquidMorphMath.buildLiquidContourPathMutable(path, contour, rowWidthPx, h, sampleYs)
            lastProgress = p
            lastWidth = rowWidthPx
            lastHeight = h
            lastDensity = densityPxPerDp
            lastCapsuleLeft = geometry.capsuleLeftPx
            lastSwipeCenter = geometry.swipeCenterX
        }
        return path
    }
}
