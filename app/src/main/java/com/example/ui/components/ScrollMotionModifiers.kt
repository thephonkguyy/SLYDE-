package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Provides the user's global animation / reduced-motion preference to scroll motion
 * and scrollbar fade modifiers without threading parameters through every screen.
 */
val LocalAnimationsEnabled = staticCompositionLocalOf { true }

/**
 * Single source of truth for SLYDE's Classic Scroll System.
 * Keeps every list, grid, row, and sheet calm, responsive, and free of exaggerated
 * scaling, bounce, wobbling, rotation, or jarring jumps.
 */
object ClassicScrollDefaults {
    const val HARD_MAX_SCALE = 1.022f
    const val LIST_MAX_SCALE = 1.014f
    const val HORIZONTAL_MAX_SCALE = 1.018f
    const val GRID_MAX_SCALE = 1.014f
    const val EDGE_REVEAL_MIN_ALPHA = 0.90f
    const val EDGE_REVEAL_ZONE_FRACTION = 0.14f
    val LIST_MAX_SHIFT = 1.5.dp
    val HORIZONTAL_MAX_SHIFT = 2.dp
    val GRID_MAX_SHIFT = 1.2.dp
}

/**
 * Computes a calm, classic focus-scale curve (`1.00f..1.022f`) centered on the viewport's
 * active viewing zone. Smoothly returns items to `1.00f` as they leave focus or when idle.
 * Works symmetrically across left-to-right, right-to-left, top-to-bottom, and bottom-to-top scrolling.
 */
internal fun computeDynamicScale(
    itemStart: Float,
    itemSize: Float,
    viewportStart: Float,
    viewportSize: Float,
    maxScale: Float = ClassicScrollDefaults.LIST_MAX_SCALE,
    amplitudeScale: Float = 1f,
    focalFraction: Float = 0.50f
): Float {
    if (viewportSize <= 0f || itemSize <= 0f || amplitudeScale <= 0f) return 1f
    val clampedMax = maxScale.coerceIn(1f, ClassicScrollDefaults.HARD_MAX_SCALE)
    val delta = (clampedMax - 1f) * amplitudeScale.coerceIn(0f, 1f)
    val itemCenter = itemStart + itemSize * 0.5f
    val focalPoint = viewportStart + viewportSize * focalFraction.coerceIn(0.25f, 0.75f)
    val falloffRadius = max(viewportSize * 0.46f, itemSize * 1.15f)
    val normalizedDist = (abs(itemCenter - focalPoint) / falloffRadius).coerceIn(0f, 1f)
    val bell = 0.5f * (1f + cos(normalizedDist * PI.toFloat()))
    return (1f + delta * bell).coerceIn(1f, ClassicScrollDefaults.HARD_MAX_SCALE)
}

/**
 * Computes a very gentle positional offset along the active scroll axis so items
 * settle smoothly without wobbling, stretching, or layout jitter.
 */
internal fun computeDirectionalTranslation(
    itemStart: Float,
    itemSize: Float,
    viewportStart: Float,
    viewportSize: Float,
    maxShiftPx: Float,
    amplitudeScale: Float = 1f
): Float {
    if (viewportSize <= 0f || itemSize <= 0f || maxShiftPx <= 0f || amplitudeScale <= 0f) return 0f
    val itemCenter = itemStart + itemSize * 0.5f
    val viewportCenter = viewportStart + viewportSize * 0.5f
    val normalized = ((itemCenter - viewportCenter) / (viewportSize * 0.65f)).coerceIn(-1f, 1f)
    return normalized * maxShiftPx * amplitudeScale.coerceIn(0f, 1f)
}

/**
 * Zero-allocation subtle fade-in (`0.90f..1.00f`) for items newly entering the viewport edge.
 * Never flickers already-visible items or settled thumbnails.
 */
internal fun computeEdgeRevealAlpha(
    itemStart: Float,
    itemSize: Float,
    viewportStart: Float,
    viewportSize: Float,
    amplitudeScale: Float = 1f
): Float {
    if (viewportSize <= 0f || itemSize <= 0f || amplitudeScale <= 0f) return 1f
    val viewportEnd = viewportStart + viewportSize
    val edgeZone = (viewportSize * ClassicScrollDefaults.EDGE_REVEAL_ZONE_FRACTION).coerceAtLeast(1f)
    val distFromLeading = (itemStart + itemSize - viewportStart).coerceAtLeast(0f)
    val distFromTrailing = (viewportEnd - itemStart).coerceAtLeast(0f)
    val edgeFraction = (minOf(distFromLeading, distFromTrailing) / edgeZone).coerceIn(0f, 1f)
    val minAlpha = 1f - (1f - ClassicScrollDefaults.EDGE_REVEAL_MIN_ALPHA) * amplitudeScale.coerceIn(0f, 1f)
    return minAlpha + (1f - minAlpha) * edgeFraction
}

/**
 * Computes a normalized scroll fraction (`0f..1f`) suitable for a slim scrollbar thumb.
 */
internal fun computeScrollFraction(
    firstVisibleIndex: Int,
    firstVisibleOffsetPx: Int,
    totalItems: Int,
    visibleItemsCount: Int,
    averageItemSpanPx: Float
): Float {
    if (totalItems <= 0 || visibleItemsCount <= 0) return 0f
    val scrollableItems = (totalItems - visibleItemsCount).coerceAtLeast(0)
    if (scrollableItems == 0) return 0f
    val subIndex = if (averageItemSpanPx > 1f) {
        (firstVisibleOffsetPx / averageItemSpanPx).coerceIn(0f, 1f)
    } else {
        0f
    }
    return ((firstVisibleIndex + subIndex) / scrollableItems.toFloat()).coerceIn(0f, 1f)
}

/**
 * Classic GPU-only scroll motion modifier for [LazyColumn] and [LazyRow] items.
 * Reads [LazyListState.layoutInfo] strictly inside [graphicsLayer] so scrolling causes
 * zero recompositions and runs smoothly at 60/90/120 Hz.
 */
fun Modifier.slydeListItemMotion(
    state: LazyListState,
    itemKey: Any,
    isHorizontal: Boolean = false,
    enabled: Boolean = true,
    maxScale: Float = if (isHorizontal) ClassicScrollDefaults.HORIZONTAL_MAX_SCALE else ClassicScrollDefaults.LIST_MAX_SCALE,
    maxShiftDp: Dp = if (isHorizontal) ClassicScrollDefaults.HORIZONTAL_MAX_SHIFT else ClassicScrollDefaults.LIST_MAX_SHIFT
): Modifier = composed {
    val motion = LocalSlydeMotion.current
    val animationsEnabled = enabled && LocalAnimationsEnabled.current && motion.effectiveAnimationsEnabled
    if (!animationsEnabled || motion.scrollAmplitudeScale <= 0f) return@composed this

    val safeMaxScale = maxScale.coerceAtMost(ClassicScrollDefaults.HARD_MAX_SCALE)
    val safeMaxShiftDp = maxShiftDp.coerceAtMost(2.dp)
    val maxShiftPx = with(LocalDensity.current) { safeMaxShiftDp.toPx() }
    val amplitude = motion.scrollAmplitudeScale

    this.graphicsLayer {
        val layoutInfo = state.layoutInfo
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == itemKey }
            ?: return@graphicsLayer
        val vpStart = layoutInfo.viewportStartOffset.toFloat()
        val vpSize = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
        if (vpSize <= 0f) return@graphicsLayer

        val scrolling = state.isScrollInProgress
        val itemStart = itemInfo.offset.toFloat()
        val itemSize = itemInfo.size.toFloat()

        val scale = if (scrolling) {
            computeDynamicScale(
                itemStart = itemStart,
                itemSize = itemSize,
                viewportStart = vpStart,
                viewportSize = vpSize,
                maxScale = safeMaxScale,
                amplitudeScale = amplitude,
                focalFraction = 0.50f
            )
        } else {
            1f
        }
        val shift = if (scrolling) {
            computeDirectionalTranslation(
                itemStart = itemStart,
                itemSize = itemSize,
                viewportStart = vpStart,
                viewportSize = vpSize,
                maxShiftPx = maxShiftPx,
                amplitudeScale = amplitude
            )
        } else {
            0f
        }
        val itemAlpha = if (scrolling) {
            computeEdgeRevealAlpha(
                itemStart = itemStart,
                itemSize = itemSize,
                viewportStart = vpStart,
                viewportSize = vpSize,
                amplitudeScale = amplitude
            )
        } else {
            1f
        }

        transformOrigin = TransformOrigin.Center
        scaleX = scale
        scaleY = scale
        alpha = itemAlpha
        if (isHorizontal) {
            translationX = shift
            translationY = 0f
        } else {
            translationX = 0f
            translationY = shift
        }
    }
}

/**
 * Classic GPU-only scroll motion modifier for [LazyVerticalGrid] items.
 * Ultra-subtle focus scaling and gentle edge reveal keep large galleries calm and stable.
 */
fun Modifier.slydeGridItemMotion(
    state: LazyGridState,
    itemKey: Any,
    enabled: Boolean = true,
    maxScale: Float = ClassicScrollDefaults.GRID_MAX_SCALE,
    maxShiftDp: Dp = ClassicScrollDefaults.GRID_MAX_SHIFT
): Modifier = composed {
    val motion = LocalSlydeMotion.current
    val animationsEnabled = enabled && LocalAnimationsEnabled.current && motion.effectiveAnimationsEnabled
    if (!animationsEnabled || motion.scrollAmplitudeScale <= 0f) return@composed this

    val safeMaxScale = maxScale.coerceAtMost(ClassicScrollDefaults.HARD_MAX_SCALE)
    val safeMaxShiftDp = maxShiftDp.coerceAtMost(1.5.dp)
    val maxShiftPx = with(LocalDensity.current) { safeMaxShiftDp.toPx() }
    val amplitude = motion.scrollAmplitudeScale

    this.graphicsLayer {
        val layoutInfo = state.layoutInfo
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == itemKey }
            ?: return@graphicsLayer
        val vpStart = layoutInfo.viewportStartOffset.toFloat()
        val vpSize = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
        if (vpSize <= 0f) return@graphicsLayer

        val scrolling = state.isScrollInProgress
        val itemStart = itemInfo.offset.y.toFloat()
        val itemSize = itemInfo.size.height.toFloat()

        val scale = if (scrolling) {
            computeDynamicScale(
                itemStart = itemStart,
                itemSize = itemSize,
                viewportStart = vpStart,
                viewportSize = vpSize,
                maxScale = safeMaxScale,
                amplitudeScale = amplitude,
                focalFraction = 0.50f
            )
        } else {
            1f
        }
        val shift = if (scrolling) {
            computeDirectionalTranslation(
                itemStart = itemStart,
                itemSize = itemSize,
                viewportStart = vpStart,
                viewportSize = vpSize,
                maxShiftPx = maxShiftPx,
                amplitudeScale = amplitude
            )
        } else {
            0f
        }
        val itemAlpha = if (scrolling) {
            computeEdgeRevealAlpha(
                itemStart = itemStart,
                itemSize = itemSize,
                viewportStart = vpStart,
                viewportSize = vpSize,
                amplitudeScale = amplitude
            )
        } else {
            1f
        }

        transformOrigin = TransformOrigin.Center
        scaleX = scale
        scaleY = scale
        alpha = itemAlpha
        translationX = 0f
        translationY = shift
    }
}

/**
 * Minimal, thin, rounded, draggable vertical scrollbar overlay for [LazyListState].
 * Appears only while scrolling or dragging and fades away automatically when idle.
 */
@Composable
fun SlydeVerticalScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    testTag: String = "vertical_scrollbar"
) {
    val scrollMetrics by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            val avgSpan = if (visible.isNotEmpty()) {
                visible.sumOf { it.size }.toFloat() / visible.size
            } else {
                1f
            }
            val canScroll = state.canScrollForward || state.canScrollBackward || total > visible.size
            val fraction = computeScrollFraction(
                firstVisibleIndex = state.firstVisibleItemIndex,
                firstVisibleOffsetPx = state.firstVisibleItemScrollOffset,
                totalItems = total,
                visibleItemsCount = visible.size.coerceAtLeast(1),
                averageItemSpanPx = avgSpan
            )
            ScrollbarMetrics(
                totalItems = total,
                visibleCount = visible.size.coerceAtLeast(1),
                fraction = fraction,
                canScroll = canScroll && total > visible.size
            )
        }
    }
    val scope = rememberCoroutineScope()
    SlydeScrollbarOverlay(
        metrics = scrollMetrics,
        isScrolling = state.isScrollInProgress,
        modifier = modifier.padding(contentPadding),
        testTag = testTag,
        onScrubToFraction = { frac ->
            val maxIndex = (scrollMetrics.totalItems - 1).coerceAtLeast(0)
            val target = (frac * maxIndex).roundToInt().coerceIn(0, maxIndex)
            scope.launch {
                state.scrollToItem(target)
            }
        }
    )
}

/**
 * Minimal, thin, rounded, draggable vertical scrollbar overlay for [LazyGridState].
 * Built for long media galleries and video/photo libraries.
 */
@Composable
fun SlydeGridScrollbar(
    state: LazyGridState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    testTag: String = "grid_scrollbar"
) {
    val scrollMetrics by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            val avgSpan = if (visible.isNotEmpty()) {
                visible.sumOf { it.size.height }.toFloat() / visible.size
            } else {
                1f
            }
            val canScroll = state.canScrollForward || state.canScrollBackward || total > visible.size
            val fraction = computeScrollFraction(
                firstVisibleIndex = state.firstVisibleItemIndex,
                firstVisibleOffsetPx = state.firstVisibleItemScrollOffset,
                totalItems = total,
                visibleItemsCount = visible.size.coerceAtLeast(1),
                averageItemSpanPx = avgSpan
            )
            ScrollbarMetrics(
                totalItems = total,
                visibleCount = visible.size.coerceAtLeast(1),
                fraction = fraction,
                canScroll = canScroll && total > visible.size
            )
        }
    }
    val scope = rememberCoroutineScope()
    SlydeScrollbarOverlay(
        metrics = scrollMetrics,
        isScrolling = state.isScrollInProgress,
        modifier = modifier.padding(contentPadding),
        testTag = testTag,
        onScrubToFraction = { frac ->
            val maxIndex = (scrollMetrics.totalItems - 1).coerceAtLeast(0)
            val target = (frac * maxIndex).roundToInt().coerceIn(0, maxIndex)
            scope.launch {
                state.scrollToItem(target)
            }
        }
    )
}

private data class ScrollbarMetrics(
    val totalItems: Int,
    val visibleCount: Int,
    val fraction: Float,
    val canScroll: Boolean
)

@Composable
private fun SlydeScrollbarOverlay(
    metrics: ScrollbarMetrics,
    isScrolling: Boolean,
    modifier: Modifier,
    testTag: String,
    onScrubToFraction: (Float) -> Unit
) {
    if (!metrics.canScroll) return

    val motion = LocalSlydeMotion.current
    val animationsEnabled = LocalAnimationsEnabled.current && motion.effectiveAnimationsEnabled
    val haptic = LocalHapticFeedback.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var showOverlay by remember { mutableStateOf(false) }

    LaunchedEffect(isScrolling, isDragging) {
        if (isScrolling || isDragging) {
            showOverlay = true
        } else if (showOverlay) {
            delay(1000L)
            showOverlay = false
        }
    }

    val targetAlpha = when {
        isDragging -> 1f
        showOverlay -> 0.85f
        else -> 0f
    }
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = if (animationsEnabled) {
            tween(durationMillis = motion.scaledDuration(if (isScrolling || isDragging) 120 else 300))
        } else {
            tween(0)
        },
        label = "scrollbarAlpha"
    )
    val thumbWidthDp = if (isDragging) 5.dp else 3.5.dp

    val activeFraction = if (isDragging) dragFraction else metrics.fraction
    val density = LocalDensity.current
    val accent = MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(32.dp)
            .semantics { contentDescription = "Scroll indicator" }
            .testTag(testTag),
        contentAlignment = Alignment.TopEnd
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val thumbHeightDp = remember(metrics.totalItems, metrics.visibleCount, maxHeight) {
            val ratio = (metrics.visibleCount.toFloat() / metrics.totalItems.coerceAtLeast(1).toFloat())
            (maxHeight * ratio).coerceIn(32.dp, 88.dp)
        }
        val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
        val maxOffsetPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
        val thumbOffsetPx = (activeFraction * maxOffsetPx).roundToInt()

        // Thin, rounded, theme-accent thumb (visible only while scrolling or dragging)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 3.dp)
                .offset { IntOffset(0, thumbOffsetPx) }
                .width(thumbWidthDp)
                .height(thumbHeightDp)
                .graphicsLayer { this.alpha = alpha }
                .clip(CircleShape)
                .background(accent)
        )

        // Invisible right-edge touch strip for easy dragging without blocking list taps
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .width(32.dp)
                .testTag("${testTag}_touch_strip")
                .pointerInput(metrics.totalItems, trackHeightPx, thumbHeightPx) {
                    detectTapGestures { offset ->
                        val frac = ((offset.y - thumbHeightPx * 0.5f) / maxOffsetPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        dragFraction = frac
                        showOverlay = true
                        onScrubToFraction(frac)
                    }
                }
                .pointerInput(metrics.totalItems, trackHeightPx, thumbHeightPx) {
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            showOverlay = true
                            if (motion.hapticsEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            val frac = ((startOffset.y - thumbHeightPx * 0.5f) / maxOffsetPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            dragFraction = frac
                            onScrubToFraction(frac)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val frac = ((change.position.y - thumbHeightPx * 0.5f) / maxOffsetPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            dragFraction = frac
                            onScrubToFraction(frac)
                        }
                    )
                }
        )
    }
}
