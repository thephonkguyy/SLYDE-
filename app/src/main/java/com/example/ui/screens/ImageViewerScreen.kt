package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.components.LiquidGlassLensIconButton
import com.example.ui.components.LiquidGlassMediaPanel
import com.example.ui.components.LocalSlydeMotion
import com.example.ui.components.recordLiquidGlassBackdrop
import com.example.ui.components.rememberLiquidGlassMediaBackdrop
import com.example.ui.theme.AccentDanger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Exact measured on-screen thumbnail geometry in root coordinates plus its corner radius.
 */
data class ThumbnailTargetBounds(
    val rectInRoot: Rect,
    val cornerRadiusPx: Float = 0f
)

/**
 * Result of computing the exact return-to-thumbnail transform in viewer-local coordinates.
 */
internal data class ThumbnailReturnGeometry(
    val renderedWidthPx: Float,
    val renderedHeightPx: Float,
    val targetTranslationX: Float,
    val targetTranslationY: Float,
    val targetScale: Float,
    val targetClipWidthPx: Float,
    val targetClipHeightPx: Float,
    val targetCornerRadiusPx: Float
)

/**
 * Computes the exact uniform Cover-crop scale, viewer-local center translation, and
 * rounded-rect clip dimensions so any portrait, landscape, square, or rotated photo
 * returns to the exact pixel bounds of its source thumbnail without black bars,
 * stretching, snapping, or wrong coordinates.
 */
internal fun computeThumbnailReturnGeometry(
    containerWidthPx: Float,
    containerHeightPx: Float,
    containerOriginInRoot: Offset,
    imageAspectRatio: Float?,
    rotationDegrees: Float,
    fillScreenMode: Boolean,
    targetRectInRoot: Rect,
    targetCornerRadiusPx: Float
): ThumbnailReturnGeometry {
    val safeContainerW = containerWidthPx.coerceAtLeast(1f)
    val safeContainerH = containerHeightPx.coerceAtLeast(1f)

    val normRot = ((rotationDegrees % 360f) + 360f) % 360f
    val swapped = abs(normRot - 90f) < 1f || abs(normRot - 270f) < 1f
    val rawAspect = imageAspectRatio?.takeIf { it.isFinite() && it > 0.05f }

    val (fitW, fitH) = if (fillScreenMode || rawAspect == null) {
        safeContainerW to safeContainerH
    } else {
        val containerAspect = safeContainerW / safeContainerH
        if (rawAspect >= containerAspect) {
            safeContainerW to (safeContainerW / rawAspect).coerceAtLeast(1f)
        } else {
            (safeContainerH * rawAspect).coerceAtLeast(1f) to safeContainerH
        }
    }
    // ZoomableImagePage fits the unrotated image inside the container and then rotates around center.
    val (renderedW, renderedH) = if (swapped && !fillScreenMode && rawAspect != null) {
        fitH to fitW
    } else {
        fitW to fitH
    }

    val localTargetCenterX = (targetRectInRoot.center.x - containerOriginInRoot.x)
    val localTargetCenterY = (targetRectInRoot.center.y - containerOriginInRoot.y)

    val targetW = targetRectInRoot.width.coerceAtLeast(1f)
    val targetH = targetRectInRoot.height.coerceAtLeast(1f)
    val scaleXToCover = targetW / renderedW
    val scaleYToCover = targetH / renderedH
    val targetScale = max(scaleXToCover, scaleYToCover).coerceIn(0.04f, 4f)

    return ThumbnailReturnGeometry(
        renderedWidthPx = renderedW,
        renderedHeightPx = renderedH,
        targetTranslationX = localTargetCenterX - (safeContainerW * 0.5f),
        targetTranslationY = localTargetCenterY - (safeContainerH * 0.5f),
        targetScale = targetScale,
        targetClipWidthPx = targetW,
        targetClipHeightPx = targetH,
        targetCornerRadiusPx = targetCornerRadiusPx.coerceAtLeast(0f)
    )
}

internal fun lerpFloat(start: Float, stop: Float, fraction: Float): Float {
    return start + (stop - start) * fraction
}

internal data class PinchZoomTransform(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float
)

/**
 * Computes a NaN/Infinity-safe pinch-zoom and pan transform clamped within container bounds.
 * Guards against Offset.Unspecified (Float.NaN) centroids emitted during pointer lift/transition
 * which previously caused Kotlin's coerceIn to propagate NaN to graphicsLayer translationX/Y
 * and render the image completely black.
 */
internal fun computePinchZoomTransform(
    currentScale: Float,
    currentOffsetX: Float,
    currentOffsetY: Float,
    zoomChange: Float,
    panChange: Offset,
    centroid: Offset,
    containerWidthPx: Float,
    containerHeightPx: Float,
    minScale: Float = 1f,
    maxScale: Float = 5f
): PinchZoomTransform {
    val safeScale = if (currentScale.isFinite()) currentScale.coerceIn(minScale, maxScale) else 1f
    val safeOffsetX = if (currentOffsetX.isFinite()) currentOffsetX else 0f
    val safeOffsetY = if (currentOffsetY.isFinite()) currentOffsetY else 0f
    val safeZoom = if (zoomChange.isFinite() && zoomChange > 0f) zoomChange else 1f
    val safePanX = if (panChange.x.isFinite()) panChange.x else 0f
    val safePanY = if (panChange.y.isFinite()) panChange.y else 0f
    val safeW = if (containerWidthPx.isFinite() && containerWidthPx > 0f) containerWidthPx else 0f
    val safeH = if (containerHeightPx.isFinite() && containerHeightPx > 0f) containerHeightPx else 0f

    val newScale = (safeScale * safeZoom).coerceIn(minScale, maxScale)
    if (newScale <= 1.01f || safeW <= 0f || safeH <= 0f) {
        return PinchZoomTransform(scale = 1f, offsetX = 0f, offsetY = 0f)
    }

    val maxOffsetX = ((safeW * (newScale - 1f)) * 0.5f).coerceAtLeast(0f)
    val maxOffsetY = ((safeH * (newScale - 1f)) * 0.5f).coerceAtLeast(0f)

    val centerRelX = if (centroid.x.isFinite()) (centroid.x - safeW * 0.5f) else 0f
    val centerRelY = if (centroid.y.isFinite()) (centroid.y - safeH * 0.5f) else 0f
    val scaleFactor = if (safeScale > 0.001f) newScale / safeScale else 1f

    val rawX = (safeOffsetX - centerRelX) * scaleFactor + centerRelX + safePanX
    val rawY = (safeOffsetY - centerRelY) * scaleFactor + centerRelY + safePanY

    val finalX = if (rawX.isFinite()) rawX.coerceIn(-maxOffsetX, maxOffsetX) else 0f
    val finalY = if (rawY.isFinite()) rawY.coerceIn(-maxOffsetY, maxOffsetY) else 0f
    return PinchZoomTransform(scale = newScale, offsetX = finalX, offsetY = finalY)
}

internal fun isValidThumbnailTarget(
    target: ThumbnailTargetBounds?,
    containerWidthPx: Float,
    containerHeightPx: Float,
    containerOriginInRoot: Offset = Offset.Zero
): Boolean {
    if (target == null) return false
    if (!containerWidthPx.isFinite() || !containerHeightPx.isFinite()) return false
    if (containerWidthPx <= 0f || containerHeightPx <= 0f) return false
    val r = target.rectInRoot
    if (!r.left.isFinite() || !r.top.isFinite() || !r.right.isFinite() || !r.bottom.isFinite()) return false
    if (r.width <= 8f || r.height <= 8f) return false
    if (!containerOriginInRoot.x.isFinite() || !containerOriginInRoot.y.isFinite()) return false
    val cLeft = containerOriginInRoot.x
    val cTop = containerOriginInRoot.y
    val cRight = cLeft + containerWidthPx
    val cBottom = cTop + containerHeightPx
    // Reject completely off-screen or bogus coordinates so we fade gracefully instead of flying off-screen.
    return r.right > cLeft && r.left < cRight && r.bottom > cTop && r.top < cBottom
}

internal class CenteredRoundedRectShape(
    private val widthPxProvider: () -> Float,
    private val heightPxProvider: () -> Float,
    private val cornerRadiusPxProvider: () -> Float
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = widthPxProvider().coerceIn(0f, size.width)
        val h = heightPxProvider().coerceIn(0f, size.height)
        val left = (size.width - w) * 0.5f
        val top = (size.height - h) * 0.5f
        val radius = cornerRadiusPxProvider().coerceIn(0f, min(w, h) * 0.5f)
        return Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = left + w,
                bottom = top + h,
                cornerRadius = CornerRadius(radius, radius)
            )
        )
    }
}

internal val ReturnToThumbnailEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
internal val ExternalViewerEnterEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
internal const val MEDIA_OPEN_DURATION_MS = 260
internal const val MEDIA_CLOSE_DURATION_MS = 230
internal const val MEDIA_FADE_DURATION_MS = 175

/**
 * Premium iOS-inspired edge-to-edge photo viewer with continuous horizontal swipe navigation,
 * direct finger-following swipe-down-to-dismiss (straight down, diagonal down-left & down-right),
 * natural pinch & double-tap zoom gestures, centered zooming, bounded panning,
 * minimal floating chrome, and Private Vault Lock integration.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageViewerScreen(
    items: List<FileItem>,
    initialIndex: Int,
    favoriteUris: Set<String> = emptySet(),
    onPickAnotherFile: () -> Unit = {},
    onBack: () -> Unit,
    onToggleFavorite: (FileItem) -> Unit = {},
    onShare: (FileItem) -> Unit,
    onDelete: (FileItem) -> Unit = {},
    onRename: (FileItem) -> Unit = {},
    onInfo: (FileItem) -> Unit,
    instantMode: Boolean = false,
    isExternal: Boolean = false,
    onSaveExternal: ((FileItem) -> Unit)? = null,
    onAddToVault: ((FileItem) -> Unit)? = null,
    onIndexChanged: ((Int) -> Unit)? = null,
    onGetThumbnailBounds: ((String) -> Rect?)? = null,
    onResolveThumbnailTarget: (suspend (String) -> ThumbnailTargetBounds?)? = null,
    onHiddenThumbnailKeyChanged: ((String?) -> Unit)? = null,
    onInteractiveDismiss: (() -> Unit)? = null,
    openingTarget: ThumbnailTargetBounds? = null,
    liquidGlassEnabled: Boolean = false
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val motion = LocalSlydeMotion.current
    val animationsEnabled = motion.effectiveAnimationsEnabled
    val defaultThumbCornerPx = with(density) { 14.dp.toPx() }
    val viewerBackdrop = rememberLiquidGlassMediaBackdrop(enabled = liquidGlassEnabled)

    val safeIndex = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = safeIndex, pageCount = { items.size.coerceAtLeast(1) })
    var showChrome by remember { mutableStateOf(true) }
    var rotationDegrees by remember(pagerState.currentPage) { mutableFloatStateOf(0f) }
    var isCurrentZoomed by remember(pagerState.currentPage) { mutableStateOf(false) }
    var fillScreenMode by remember { mutableStateOf(false) }
    var slideshowActive by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Measured intrinsic image aspect ratios (keyed by stableKey) from Coil onSuccess so
    // portrait, landscape, square, and EXIF-rotated photos return with exact geometry.
    val loadedAspectRatios = remember { mutableStateMapOf<String, Float>() }

    // Direct Finger-Following Dismiss & Shared Opening/Closing Transition State
    val shouldRunThumbOpen = openingTarget != null && !isExternal && !instantMode && animationsEnabled
    val shouldRunFadeOpen = openingTarget == null && !instantMode && animationsEnabled
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var exitTargetScale by remember { mutableFloatStateOf(if (shouldRunFadeOpen) 0.965f else 1f) }
    var exitTargetAlpha by remember { mutableFloatStateOf(if (shouldRunThumbOpen || shouldRunFadeOpen) 0f else 1f) }
    var exitImageAlpha by remember { mutableFloatStateOf(if (shouldRunThumbOpen || shouldRunFadeOpen) 0f else 1f) }
    var openChromeAlpha by remember { mutableFloatStateOf(if (shouldRunThumbOpen || shouldRunFadeOpen) 0f else 1f) }
    var exitClipWidthUnscaled by remember { mutableFloatStateOf(0f) }
    var exitClipHeightUnscaled by remember { mutableFloatStateOf(0f) }
    var exitCornerRadiusUnscaled by remember { mutableFloatStateOf(0f) }
    var useCustomReturnClip by remember { mutableStateOf(false) }
    var isDismissDragging by remember { mutableStateOf(false) }
    var isAnimatingOpen by remember { mutableStateOf(shouldRunThumbOpen || shouldRunFadeOpen) }
    var hasStartedOpenAnim by remember { mutableStateOf(false) }
    var isAnimatingDismiss by remember { mutableStateOf(false) }
    var openAnimJob by remember { mutableStateOf<Job?>(null) }
    var dismissAnimJob by remember { mutableStateOf<Job?>(null) }
    var containerWidth by remember { mutableIntStateOf(0) }
    var containerHeight by remember { mutableIntStateOf(0) }
    var containerOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    val latestOnHiddenChanged by rememberUpdatedState(onHiddenThumbnailKeyChanged)
    val latestOnResolveTarget by rememberUpdatedState(onResolveThumbnailTarget)
    val latestOnGetBounds by rememberUpdatedState(onGetThumbnailBounds)
    val latestOnInteractiveDismiss by rememberUpdatedState(onInteractiveDismiss)
    val latestOnBack by rememberUpdatedState(onBack)
    val latestItems by rememberUpdatedState(items)

    // Smooth opening animation: exact thumbnail -> fullscreen, OR clean fast fade/scale-in when
    // no source thumbnail exists (e.g., externally shared files).
    LaunchedEffect(containerWidth, containerHeight, hasStartedOpenAnim) {
        if (hasStartedOpenAnim || !isAnimatingOpen) return@LaunchedEffect
        if (shouldRunThumbOpen && (containerWidth <= 0 || containerHeight <= 0)) return@LaunchedEffect
        hasStartedOpenAnim = true
        val openingItem = latestItems.getOrNull(safeIndex)
        val openingKey = openingItem?.stableKey
        val activeW = containerWidth.toFloat()
        val activeH = containerHeight.toFloat()
        val activeOrigin = containerOriginInRoot
        val validThumb = shouldRunThumbOpen && isValidThumbnailTarget(openingTarget, activeW, activeH, activeOrigin)

        openAnimJob?.cancel()
        openAnimJob = scope.launch {
            if (validThumb && openingKey != null) {
                val metaAspect = if (openingItem.width > 0 && openingItem.height > 0) {
                    openingItem.width.toFloat() / openingItem.height.toFloat()
                } else null
                val geom = computeThumbnailReturnGeometry(
                    containerWidthPx = activeW,
                    containerHeightPx = activeH,
                    containerOriginInRoot = activeOrigin,
                    imageAspectRatio = loadedAspectRatios[openingKey] ?: metaAspect,
                    rotationDegrees = 0f,
                    fillScreenMode = fillScreenMode,
                    targetRectInRoot = openingTarget.rectInRoot,
                    targetCornerRadiusPx = openingTarget.cornerRadiusPx
                )
                val endClipW = geom.renderedWidthPx
                val endClipH = geom.renderedHeightPx
                val startScale = geom.targetScale.coerceAtLeast(0.04f)

                latestOnHiddenChanged?.invoke(openingKey)
                dragOffsetX = geom.targetTranslationX
                dragOffsetY = geom.targetTranslationY
                exitTargetScale = startScale
                exitClipWidthUnscaled = geom.targetClipWidthPx / startScale
                exitClipHeightUnscaled = geom.targetClipHeightPx / startScale
                exitCornerRadiusUnscaled = geom.targetCornerRadiusPx / startScale
                useCustomReturnClip = true
                exitTargetAlpha = 0f
                exitImageAlpha = 1f
                openChromeAlpha = 0f

                val driver = Animatable(0f)
                driver.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MEDIA_OPEN_DURATION_MS,
                        easing = ReturnToThumbnailEasing
                    )
                ) {
                    val t = value
                    val curScale = lerpFloat(startScale, 1f, t).coerceAtLeast(0.04f)
                    val curClipW = lerpFloat(geom.targetClipWidthPx, endClipW, t)
                    val curClipH = lerpFloat(geom.targetClipHeightPx, endClipH, t)
                    val curCorner = lerpFloat(geom.targetCornerRadiusPx, 0f, t)

                    dragOffsetX = lerpFloat(geom.targetTranslationX, 0f, t)
                    dragOffsetY = lerpFloat(geom.targetTranslationY, 0f, t)
                    exitTargetScale = curScale
                    exitClipWidthUnscaled = curClipW / curScale
                    exitClipHeightUnscaled = curClipH / curScale
                    exitCornerRadiusUnscaled = curCorner / curScale
                    exitTargetAlpha = (t * 1.3f).coerceIn(0f, 1f)
                    openChromeAlpha = ((t - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    exitImageAlpha = 1f
                }
            } else {
                // External or off-screen launch: fast, crisp fade + subtle scale-in (never invent coordinates).
                useCustomReturnClip = false
                dragOffsetX = 0f
                dragOffsetY = 0f
                val driver = Animatable(0f)
                driver.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MEDIA_FADE_DURATION_MS,
                        easing = ExternalViewerEnterEasing
                    )
                ) {
                    val t = value
                    exitTargetScale = lerpFloat(0.965f, 1f, t)
                    exitTargetAlpha = t
                    exitImageAlpha = t
                    openChromeAlpha = t
                }
            }
            dragOffsetX = 0f
            dragOffsetY = 0f
            exitTargetScale = 1f
            exitTargetAlpha = 1f
            exitImageAlpha = 1f
            openChromeAlpha = 1f
            useCustomReturnClip = false
            isAnimatingOpen = false
            latestOnHiddenChanged?.invoke(null)
        }
    }

    fun triggerAnimatedClose() {
        if (isAnimatingDismiss) return
        val itemToClose = latestItems.getOrNull(pagerState.currentPage.coerceIn(0, (latestItems.size - 1).coerceAtLeast(0)))
        if (itemToClose == null || isExternal || instantMode || !animationsEnabled) {
            openAnimJob?.cancel()
            dismissAnimJob?.cancel()
            latestOnHiddenChanged?.invoke(null)
            latestOnBack()
            return
        }

        val startX = dragOffsetX
        val startY = dragOffsetY
        val startScale = exitTargetScale.coerceAtLeast(0.04f)
        val startBackdrop = exitTargetAlpha.coerceIn(0f, 1f)
        val startImageAlpha = exitImageAlpha.coerceIn(0f, 1f)
        val activeContainerW = containerWidth.toFloat()
        val activeContainerH = containerHeight.toFloat()
        val activeOrigin = containerOriginInRoot
        val dismissingKey = itemToClose.stableKey
        val metaAspect = if (itemToClose.width > 0 && itemToClose.height > 0) {
            itemToClose.width.toFloat() / itemToClose.height.toFloat()
        } else null
        val activeAspect = loadedAspectRatios[dismissingKey] ?: metaAspect
        val activeRot = rotationDegrees
        val activeFill = fillScreenMode
        val zoomedAtClose = isCurrentZoomed

        openAnimJob?.cancel()
        openAnimJob = null
        dismissAnimJob?.cancel()
        isAnimatingOpen = false
        isAnimatingDismiss = true

        dismissAnimJob = scope.launch {
            val resolvedTarget = if (!zoomedAtClose) {
                val resolver = latestOnResolveTarget
                if (resolver != null) {
                    resolver.invoke(dismissingKey)
                } else {
                    latestOnGetBounds?.invoke(dismissingKey)?.let {
                        ThumbnailTargetBounds(rectInRoot = it, cornerRadiusPx = defaultThumbCornerPx)
                    }
                }
            } else null

            val hasValidThumb = !zoomedAtClose &&
                isValidThumbnailTarget(resolvedTarget, activeContainerW, activeContainerH, activeOrigin)

            val driver = Animatable(0f)
            if (hasValidThumb && resolvedTarget != null) {
                latestOnHiddenChanged?.invoke(dismissingKey)
                val geom = computeThumbnailReturnGeometry(
                    containerWidthPx = activeContainerW,
                    containerHeightPx = activeContainerH,
                    containerOriginInRoot = activeOrigin,
                    imageAspectRatio = activeAspect,
                    rotationDegrees = activeRot,
                    fillScreenMode = activeFill,
                    targetRectInRoot = resolvedTarget.rectInRoot,
                    targetCornerRadiusPx = resolvedTarget.cornerRadiusPx
                )
                val startClipWOnScreen = geom.renderedWidthPx * startScale
                val startClipHOnScreen = geom.renderedHeightPx * startScale

                exitClipWidthUnscaled = (startClipWOnScreen / startScale).coerceAtLeast(1f)
                exitClipHeightUnscaled = (startClipHOnScreen / startScale).coerceAtLeast(1f)
                exitCornerRadiusUnscaled = 0f
                useCustomReturnClip = true

                driver.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MEDIA_CLOSE_DURATION_MS,
                        easing = ReturnToThumbnailEasing
                    )
                ) {
                    val t = value
                    val curScale = lerpFloat(startScale, geom.targetScale, t).coerceAtLeast(0.04f)
                    val curClipWOnScreen = lerpFloat(startClipWOnScreen, geom.targetClipWidthPx, t)
                    val curClipHOnScreen = lerpFloat(startClipHOnScreen, geom.targetClipHeightPx, t)
                    val curCornerOnScreen = lerpFloat(0f, geom.targetCornerRadiusPx, t)

                    dragOffsetX = lerpFloat(startX, geom.targetTranslationX, t)
                    dragOffsetY = lerpFloat(startY, geom.targetTranslationY, t)
                    exitTargetScale = curScale
                    exitClipWidthUnscaled = curClipWOnScreen / curScale
                    exitClipHeightUnscaled = curClipHOnScreen / curScale
                    exitCornerRadiusUnscaled = curCornerOnScreen / curScale
                    exitTargetAlpha = lerpFloat(startBackdrop, 0f, (t * 1.45f).coerceIn(0f, 1f))
                    exitImageAlpha = 1f
                }
            } else {
                useCustomReturnClip = false
                driver.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MEDIA_FADE_DURATION_MS,
                        easing = FastOutLinearInEasing
                    )
                ) {
                    val t = value
                    exitTargetScale = lerpFloat(startScale, (startScale * 0.94f).coerceAtLeast(0.5f), t)
                    exitTargetAlpha = lerpFloat(startBackdrop, 0f, t)
                    exitImageAlpha = lerpFloat(startImageAlpha, 0f, t)
                }
            }
            latestOnHiddenChanged?.invoke(null)
            (latestOnInteractiveDismiss ?: latestOnBack).invoke()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            openAnimJob?.cancel()
            openAnimJob = null
            dismissAnimJob?.cancel()
            dismissAnimJob = null
            latestOnHiddenChanged?.invoke(null)
        }
    }

    BackHandler(onBack = { triggerAnimatedClose() })

    val isDismissActive = isDismissDragging || isAnimatingDismiss || dragOffsetY > 0.5f || abs(dragOffsetX) > 0.5f
    val dragDistance = sqrt(dragOffsetX * dragOffsetX + dragOffsetY * dragOffsetY)

    // Progressive scale and alpha calculations as user drags straight down or diagonally
    val dismissProgress = (maxOf(dragOffsetY.coerceAtLeast(0f), dragDistance * 0.65f) / 480f).coerceIn(0f, 1f)
    val photoScale = if (isAnimatingDismiss || isAnimatingOpen) {
        exitTargetScale
    } else if (isDismissActive) {
        (1f - (dismissProgress * 0.34f)).coerceIn(0.66f, 1f)
    } else 1f
    val photoAlpha = if (isAnimatingDismiss || isAnimatingOpen) exitImageAlpha else 1f
    val backdropAlpha = if (isAnimatingDismiss || isAnimatingOpen) {
        exitTargetAlpha
    } else if (isDismissActive) {
        (1f - (dismissProgress * 1.25f)).coerceIn(0f, 1f)
    } else 1f
    val chromeAlpha = if (isAnimatingDismiss) {
        0f
    } else if (isAnimatingOpen) {
        openChromeAlpha
    } else if (isDismissActive) {
        (1f - (dismissProgress * 2.6f)).coerceIn(0f, 1f)
    } else 1f

    val returnClipShape = remember {
        CenteredRoundedRectShape(
            widthPxProvider = { exitClipWidthUnscaled },
            heightPxProvider = { exitClipHeightUnscaled },
            cornerRadiusPxProvider = { exitCornerRadiusUnscaled }
        )
    }

    LaunchedEffect(pagerState.currentPage, items.size) {
        if (items.isNotEmpty() && pagerState.currentPage >= items.size) {
            pagerState.scrollToPage(items.lastIndex)
        }
        onIndexChanged?.invoke(pagerState.currentPage.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
    }

    val currentItem = items.getOrNull(pagerState.currentPage.coerceIn(0, (items.size - 1).coerceAtLeast(0))) ?: return
    val isVaultPreview = currentItem.path?.contains("sylde_vault_tmp") == true ||
        currentItem.uri.toString().contains("sylde_vault_tmp")
    val isFavorite = !isVaultPreview && (currentItem.uri.toString() in favoriteUris)

    // Slideshow auto-advance loop
    LaunchedEffect(slideshowActive, items.size) {
        if (slideshowActive && items.size > 1) {
            while (slideshowActive) {
                delay(3500L)
                val nextPage = (pagerState.currentPage + 1) % items.size
                pagerState.animateScrollToPage(nextPage)
            }
        }
    }

    val dismissThresholdPx = with(density) { 108.dp.toPx() }
    val touchSlop = viewConfig.touchSlop

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                containerOriginInRoot = coords.positionInRoot()
            }
            .onSizeChanged {
                containerWidth = it.width
                containerHeight = it.height
            }
            .background(Color.Black.copy(alpha = backdropAlpha))
            .testTag("image_viewer_screen")
    ) {
        // Backdrop recorder wraps the transformed pager at 1:1 root coordinates so zoomed, rotated,
        // or swiped photos refract live through the floating Liquid Glass toolbars.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .let { base ->
                    if (liquidGlassEnabled) base.recordLiquidGlassBackdrop(viewerBackdrop) else base
                }
        ) {
        // Continuous Horizontal Photo Pager with Zero-Delay Finger-Following Dismiss Tracking
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin.Center
                    translationX = dragOffsetX
                    translationY = dragOffsetY
                    scaleX = photoScale
                    scaleY = photoScale
                    alpha = photoAlpha
                    if (useCustomReturnClip && exitClipWidthUnscaled > 1f && exitClipHeightUnscaled > 1f) {
                        shape = returnClipShape
                        clip = true
                    } else {
                        clip = false
                    }
                }
                .pointerInput(isCurrentZoomed, pagerState.currentPage, isAnimatingDismiss, currentItem.stableKey) {
                    // Downward dismissal must NOT activate while zoomed in or already animating out
                    if (isCurrentZoomed || isAnimatingDismiss) return@pointerInput

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var isDismiss = false
                        var accumulatedX = 0f
                        var accumulatedY = 0f
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        while (true) {
                            val event = awaitPointerEvent()
                            // Multi-touch detected (pinch-to-zoom) -> immediately yield!
                            if (event.changes.count { it.pressed } >= 2) {
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break // Released

                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            accumulatedX += dx
                            accumulatedY += dy

                            if (!isDismiss) {
                                val absX = abs(accumulatedX)
                                val dist = sqrt(accumulatedX * accumulatedX + accumulatedY * accumulatedY)

                                if (dist > touchSlop) {
                                    // Accept all three dismiss directions:
                                    // 1. Straight DOWN: accumulatedY > 0, absX small
                                    // 2. Diagonally DOWN-LEFT: accumulatedY > 0, accumulatedX < 0
                                    // 3. Diagonally DOWN-RIGHT: accumulatedY > 0, accumulatedX > 0
                                    if (accumulatedY > touchSlop * 0.5f && accumulatedY > absX * 0.36f) {
                                        dismissAnimJob?.cancel()
                                        dismissAnimJob = null
                                        isDismiss = true
                                        isDismissDragging = true
                                        dragOffsetX = accumulatedX
                                        dragOffsetY = accumulatedY
                                        latestOnHiddenChanged?.invoke(currentItem.stableKey)
                                        change.consume()
                                    } else {
                                        // Horizontal swipe (HorizontalPager) or upward drag -> yield immediately
                                        break
                                    }
                                }
                            } else {
                                change.consume()
                                // Direct synchronous finger-following update (no coroutine lag)
                                dragOffsetX += dx
                                dragOffsetY += dy
                            }
                        }

                        if (isDismiss) {
                            val velocity = velocityTracker.calculateVelocity()
                            val startX = dragOffsetX
                            val startY = dragOffsetY
                            val startProgress = (maxOf(startY.coerceAtLeast(0f), sqrt(startX * startX + startY * startY) * 0.65f) / 480f).coerceIn(0f, 1f)
                            val startScale = (1f - (startProgress * 0.34f)).coerceIn(0.66f, 1f)
                            val startBackdrop = (1f - (startProgress * 1.25f)).coerceIn(0f, 1f)
                            val exceededDistance = startY > dismissThresholdPx
                            val exceededVelocity = startY > (dismissThresholdPx * 0.35f) && velocity.y > 700f

                            isDismissDragging = false
                            if (exceededDistance || exceededVelocity) {
                                val dismissingKey = currentItem.stableKey
                                val metaAspect = if (currentItem.width > 0 && currentItem.height > 0) {
                                    currentItem.width.toFloat() / currentItem.height.toFloat()
                                } else null
                                val activeAspect = loadedAspectRatios[dismissingKey] ?: metaAspect
                                val activeRot = rotationDegrees
                                val activeFill = fillScreenMode
                                val activeContainerW = containerWidth.toFloat()
                                val activeContainerH = containerHeight.toFloat()
                                val activeOrigin = containerOriginInRoot

                                isAnimatingDismiss = true
                                exitTargetScale = startScale
                                exitTargetAlpha = startBackdrop
                                exitImageAlpha = 1f
                                latestOnHiddenChanged?.invoke(dismissingKey)

                                dismissAnimJob?.cancel()
                                dismissAnimJob = scope.launch {
                                    val resolver = latestOnResolveTarget
                                    val resolvedTarget = if (resolver != null) {
                                        resolver.invoke(dismissingKey)
                                    } else {
                                        latestOnGetBounds?.invoke(dismissingKey)?.let {
                                            ThumbnailTargetBounds(rectInRoot = it, cornerRadiusPx = defaultThumbCornerPx)
                                        }
                                    }
                                    val hasThumb = isValidThumbnailTarget(
                                        target = resolvedTarget,
                                        containerWidthPx = activeContainerW,
                                        containerHeightPx = activeContainerH,
                                        containerOriginInRoot = activeOrigin
                                    )

                                    val driver = Animatable(0f)
                                    val safeResolvedTarget = resolvedTarget
                                    if (hasThumb && safeResolvedTarget != null) {
                                        val geom = computeThumbnailReturnGeometry(
                                            containerWidthPx = activeContainerW,
                                            containerHeightPx = activeContainerH,
                                            containerOriginInRoot = activeOrigin,
                                            imageAspectRatio = activeAspect,
                                            rotationDegrees = activeRot,
                                            fillScreenMode = activeFill,
                                            targetRectInRoot = safeResolvedTarget.rectInRoot,
                                            targetCornerRadiusPx = safeResolvedTarget.cornerRadiusPx
                                        )
                                        val startClipWOnScreen = geom.renderedWidthPx * startScale
                                        val startClipHOnScreen = geom.renderedHeightPx * startScale

                                        exitClipWidthUnscaled = (startClipWOnScreen / startScale).coerceAtLeast(1f)
                                        exitClipHeightUnscaled = (startClipHOnScreen / startScale).coerceAtLeast(1f)
                                        exitCornerRadiusUnscaled = 0f
                                        useCustomReturnClip = true

                                        driver.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(
                                                durationMillis = 240,
                                                easing = ReturnToThumbnailEasing
                                            )
                                        ) {
                                            val t = value
                                            val curScale = lerpFloat(startScale, geom.targetScale, t).coerceAtLeast(0.04f)
                                            val curClipWOnScreen = lerpFloat(startClipWOnScreen, geom.targetClipWidthPx, t)
                                            val curClipHOnScreen = lerpFloat(startClipHOnScreen, geom.targetClipHeightPx, t)
                                            val curCornerOnScreen = lerpFloat(0f, geom.targetCornerRadiusPx, t)

                                            dragOffsetX = lerpFloat(startX, geom.targetTranslationX, t)
                                            dragOffsetY = lerpFloat(startY, geom.targetTranslationY, t)
                                            exitTargetScale = curScale
                                            exitClipWidthUnscaled = curClipWOnScreen / curScale
                                            exitClipHeightUnscaled = curClipHOnScreen / curScale
                                            exitCornerRadiusUnscaled = curCornerOnScreen / curScale
                                            exitTargetAlpha = lerpFloat(startBackdrop, 0f, (t * 1.45f).coerceIn(0f, 1f))
                                            exitImageAlpha = 1f
                                        }
                                    } else {
                                        // Graceful scale-and-fade fallback if original item was removed or unavailable
                                        useCustomReturnClip = false
                                        val endX = startX + (velocity.x * 0.12f)
                                        val endY = startY + max(activeContainerH * 0.18f, 160f)
                                        val endScale = (startScale * 0.78f).coerceIn(0.45f, 0.88f)
                                        driver.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(
                                                durationMillis = 200,
                                                easing = FastOutLinearInEasing
                                            )
                                        ) {
                                            val t = value
                                            dragOffsetX = lerpFloat(startX, endX, t)
                                            dragOffsetY = lerpFloat(startY, endY, t)
                                            exitTargetScale = lerpFloat(startScale, endScale, t)
                                            exitTargetAlpha = lerpFloat(startBackdrop, 0f, t)
                                            exitImageAlpha = lerpFloat(1f, 0f, t)
                                        }
                                    }
                                    // Clear hidden thumbnail only at handoff so gallery reveals seamlessly with zero flicker
                                    latestOnHiddenChanged?.invoke(null)
                                    (latestOnInteractiveDismiss ?: latestOnBack).invoke()
                                }
                            } else {
                                // Insufficient drag -> smooth spring back without excessive bounce
                                dismissAnimJob?.cancel()
                                useCustomReturnClip = false
                                dismissAnimJob = scope.launch {
                                    val driver = Animatable(0f)
                                    val springSpec = spring<Float>(dampingRatio = 0.88f, stiffness = 460f)
                                    driver.animateTo(1f, springSpec) {
                                        val t = value
                                        dragOffsetX = lerpFloat(startX, 0f, t)
                                        dragOffsetY = lerpFloat(startY, 0f, t)
                                    }
                                    dragOffsetX = 0f
                                    dragOffsetY = 0f
                                    latestOnHiddenChanged?.invoke(null)
                                }
                            }
                        }
                    }
                }
        ) {
            HorizontalPager(
                state = pagerState,
                key = { page -> items[page].stableKey },
                userScrollEnabled = !isCurrentZoomed && !isDismissDragging && !isAnimatingDismiss,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = items[page]
                val isCurrent = page == pagerState.currentPage
                ZoomableImagePage(
                    item = item,
                    isCurrentPage = isCurrent,
                    targetRotationDegrees = if (isCurrent) rotationDegrees else 0f,
                    contentScale = if (fillScreenMode) ContentScale.Crop else ContentScale.Fit,
                    instantMode = instantMode,
                    onTap = { if (!isAnimatingDismiss) showChrome = !showChrome },
                    onZoomChanged = { zoomed ->
                        if (isCurrent) isCurrentZoomed = zoomed
                    },
                    onIntrinsicAspectRatio = { ratio ->
                        if (ratio.isFinite() && ratio > 0.05f) {
                            loadedAspectRatios[item.stableKey] = ratio
                        }
                    }
                )
            }
        }
        }

        // Slideshow badge indicator when chrome is hidden
        if (slideshowActive && !showChrome) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(14.dp)
            ) {
                Text(
                    text = "Slideshow • ${pagerState.currentPage + 1}/${items.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        val chromeMotion = com.example.ui.components.LocalSlydeMotion.current
        // Minimal Floating Top Toolbar
        AnimatedVisibility(
            visible = showChrome,
            enter = if (chromeMotion.effectiveAnimationsEnabled) {
                fadeIn(tween(chromeMotion.scaledDuration(190), easing = com.example.ui.components.SlydeEasing.EmphasizedDecelerate)) +
                    slideInVertically(tween(chromeMotion.scaledDuration(210), easing = com.example.ui.components.SlydeEasing.EmphasizedDecelerate)) { -it / 2 }
            } else androidx.compose.animation.EnterTransition.None,
            exit = if (chromeMotion.effectiveAnimationsEnabled) {
                fadeOut(tween(chromeMotion.scaledDuration(165), easing = com.example.ui.components.SlydeEasing.EmphasizedAccelerate)) +
                    slideOutVertically(tween(chromeMotion.scaledDuration(185), easing = com.example.ui.components.SlydeEasing.EmphasizedAccelerate)) { -it / 2 }
            } else androidx.compose.animation.ExitTransition.None,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer { alpha = chromeAlpha }
        ) {
            LiquidGlassMediaPanel(
                liquidGlassEnabled = liquidGlassEnabled,
                backdrop = viewerBackdrop,
                shape = RoundedCornerShape(26.dp),
                cornerRadius = 26.dp,
                normalColor = Color(0xE6101216),
                normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                normalShadowElevation = 10.dp,
                glassShadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassLensIconButton(
                        onClick = { triggerAnimatedClose() },
                        liquidGlassEnabled = liquidGlassEnabled,
                        backdrop = viewerBackdrop,
                        modifier = Modifier.testTag("image_viewer_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Close viewer",
                            tint = Color.White
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = currentItem.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val extBadge = currentItem.extension.uppercase().ifEmpty { "IMG" }
                        Text(
                            text = buildString {
                                append(extBadge)
                                if (items.size > 1) append(" • ${pagerState.currentPage + 1} / ${items.size}")
                                if (currentItem.sizeBytes > 0) append(" • ${FileFormatUtils.formatBytes(currentItem.sizeBytes)}")
                                if (currentItem.resolutionLabel.isNotEmpty()) append(" • ${currentItem.resolutionLabel}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LiquidGlassLensIconButton(
                        onClick = { onInfo(currentItem) },
                        liquidGlassEnabled = liquidGlassEnabled,
                        backdrop = viewerBackdrop,
                        modifier = Modifier.testTag("image_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "Image details",
                            tint = Color.White
                        )
                    }
                    Box {
                        LiquidGlassLensIconButton(
                            onClick = { showMoreMenu = true },
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = viewerBackdrop,
                            isActive = showMoreMenu,
                            modifier = Modifier.testTag("image_more_options")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More options",
                                tint = Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            modifier = Modifier.background(Color(0xFF1E1E24))
                        ) {
                            if (!isExternal) {
                                DropdownMenuItem(
                                    text = { Text("Open another file", color = Color.White) },
                                    leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = Color.White) },
                                    onClick = {
                                        showMoreMenu = false
                                        onPickAnotherFile()
                                    }
                                )
                            }
                            if (items.size > 1) {
                                DropdownMenuItem(
                                    text = { Text(if (slideshowActive) "Stop Slideshow" else "Start Slideshow", color = Color.White) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (slideshowActive) Icons.Rounded.PauseCircleOutline else Icons.Outlined.Slideshow,
                                            contentDescription = null,
                                            tint = Color.White
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        slideshowActive = !slideshowActive
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Rotate 90°", color = Color.White) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null, tint = Color.White) },
                                onClick = {
                                    showMoreMenu = false
                                    rotationDegrees += 90f
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (fillScreenMode) "Fit to Screen" else "Fill Screen", color = Color.White) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (fillScreenMode) Icons.Outlined.FitScreen else Icons.Rounded.CropFree,
                                        contentDescription = null,
                                        tint = Color.White
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    fillScreenMode = !fillScreenMode
                                }
                            )
                            if (!isExternal && !isVaultPreview) {
                                DropdownMenuItem(
                                    text = { Text("Rename", color = Color.White) },
                                    leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null, tint = Color.White) },
                                    onClick = {
                                        showMoreMenu = false
                                        onRename(currentItem)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Single Premium Floating Bottom Capsule Toolbar
        AnimatedVisibility(
            visible = showChrome,
            enter = if (chromeMotion.effectiveAnimationsEnabled) {
                fadeIn(tween(chromeMotion.scaledDuration(190), easing = com.example.ui.components.SlydeEasing.EmphasizedDecelerate)) +
                    slideInVertically(tween(chromeMotion.scaledDuration(210), easing = com.example.ui.components.SlydeEasing.EmphasizedDecelerate)) { it / 2 }
            } else androidx.compose.animation.EnterTransition.None,
            exit = if (chromeMotion.effectiveAnimationsEnabled) {
                fadeOut(tween(chromeMotion.scaledDuration(165), easing = com.example.ui.components.SlydeEasing.EmphasizedAccelerate)) +
                    slideOutVertically(tween(chromeMotion.scaledDuration(185), easing = com.example.ui.components.SlydeEasing.EmphasizedAccelerate)) { it / 2 }
            } else androidx.compose.animation.ExitTransition.None,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { alpha = chromeAlpha }
        ) {
            LiquidGlassMediaPanel(
                liquidGlassEnabled = liquidGlassEnabled,
                backdrop = viewerBackdrop,
                shape = RoundedCornerShape(32.dp),
                cornerRadius = 32.dp,
                normalColor = Color(0xE6101216),
                normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                normalShadowElevation = 14.dp,
                glassShadowElevation = 16.dp,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Share Action
                    LiquidGlassLensIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onShare(currentItem)
                        },
                        liquidGlassEnabled = liquidGlassEnabled,
                        backdrop = viewerBackdrop,
                        modifier = Modifier.testTag("image_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = "Share",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 2. Favorite Action (hidden in vault preview)
                    if (!isVaultPreview) {
                        LiquidGlassLensIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleFavorite(currentItem)
                            },
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = viewerBackdrop,
                            isActive = isFavorite,
                            accentColor = AccentDanger,
                            modifier = Modifier.testTag("viewer_favorite_button")
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                                tint = if (isFavorite) AccentDanger else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // 3. Rotate 90° Action
                    LiquidGlassLensIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            rotationDegrees += 90f
                        },
                        liquidGlassEnabled = liquidGlassEnabled,
                        backdrop = viewerBackdrop,
                        modifier = Modifier.testTag("image_rotate_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                            contentDescription = "Rotate",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 4. Fullscreen / Fit-Fill Screen Action
                    LiquidGlassLensIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fillScreenMode = !fillScreenMode
                        },
                        liquidGlassEnabled = liquidGlassEnabled,
                        backdrop = viewerBackdrop,
                        isActive = fillScreenMode,
                        modifier = Modifier.testTag("image_fit_fill_button")
                    ) {
                        Icon(
                            imageVector = if (fillScreenMode) Icons.Outlined.FitScreen else Icons.Rounded.CropFree,
                            contentDescription = if (fillScreenMode) "Fit to screen" else "Crop to fill screen",
                            tint = if (fillScreenMode) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 5. Lock in Private Vault Action
                    onAddToVault?.let { vaultAction ->
                        LiquidGlassLensIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vaultAction(currentItem)
                            },
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = viewerBackdrop,
                            modifier = Modifier.testTag("image_vault_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = "Lock in Private Vault",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // 6. Delete Action (hidden in vault preview)
                    if (!isVaultPreview) {
                        LiquidGlassLensIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDelete(currentItem)
                            },
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = viewerBackdrop,
                            accentColor = AccentDanger,
                            modifier = Modifier.testTag("image_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete",
                                tint = AccentDanger,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Optional External Save action (if opened via Android Share / Open With)
                    if (isExternal && onSaveExternal != null) {
                        LiquidGlassLensIconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSaveExternal(currentItem)
                            },
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = viewerBackdrop,
                            modifier = Modifier.testTag("external_save_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Save to device",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Edge-to-edge zoomable image page supporting pinch-to-zoom,
 * double-tap zoom toggle, bounded panning when zoomed in,
 * and passing zoom status to coordinate smoothly with HorizontalPager.
 */
@Composable
private fun ZoomableImagePage(
    item: FileItem,
    isCurrentPage: Boolean,
    targetRotationDegrees: Float,
    contentScale: ContentScale,
    instantMode: Boolean = false,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onIntrinsicAspectRatio: ((Float) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Synchronous transform states prevent coroutine snapTo() races during rapid pinch/pan gestures
    var zoomScale by remember(item.stableKey) { mutableFloatStateOf(1f) }
    var panOffsetX by remember(item.stableKey) { mutableFloatStateOf(0f) }
    var panOffsetY by remember(item.stableKey) { mutableFloatStateOf(0f) }
    var zoomAnimJob by remember(item.stableKey) { mutableStateOf<Job?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var hasLoadedOnce by remember(item.stableKey) { mutableStateOf(false) }

    val animatedRotation by animateFloatAsState(
        targetValue = targetRotationDegrees,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "viewerRotation"
    )

    val isZoomed by remember { derivedStateOf { zoomScale > 1.02f } }
    LaunchedEffect(isZoomed) {
        onZoomChanged(isZoomed)
    }

    // Cancel any running zoom animation when disposed
    DisposableEffect(item.stableKey) {
        onDispose {
            zoomAnimJob?.cancel()
            zoomAnimJob = null
        }
    }

    // Always reset zoom & pan cleanly when navigating away from a photo
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && (zoomScale != 1f || panOffsetX != 0f || panOffsetY != 0f)) {
            zoomAnimJob?.cancel()
            zoomAnimJob = null
            zoomScale = 1f
            panOffsetX = 0f
            panOffsetY = 0f
            onZoomChanged(false)
        }
    }

    val resources = LocalResources.current
    val maxDecodePx = remember(resources) {
        val dm = resources.displayMetrics
        (maxOf(dm.widthPixels, dm.heightPixels) * 1.5f).toInt().coerceIn(1440, 3840)
    }

    val isVaultPreview = remember(item.path, item.uri) {
        item.path?.contains("sylde_vault_tmp") == true ||
            item.uri.toString().contains("sylde_vault_tmp")
    }

    // Strictly remembered ImageRequest so zoom, pan, rotation, and chrome toggles never recreate or reload the image.
    // allowHardware(false) avoids EGL/hardware-bitmap black frames when scaling up to 5x on external URIs & HEIC/WEBP.
    val imageRequest = remember(item.uri, item.stableKey, maxDecodePx, isVaultPreview, instantMode) {
        ImageRequest.Builder(context)
            .data(item.uri)
            .size(maxDecodePx)
            .allowHardware(false)
            .apply {
                if (isVaultPreview) {
                    diskCachePolicy(CachePolicy.DISABLED)
                    memoryCachePolicy(CachePolicy.DISABLED)
                } else {
                    diskCachePolicy(CachePolicy.ENABLED)
                    memoryCachePolicy(CachePolicy.ENABLED)
                    memoryCacheKey("viewer_${item.stableKey}")
                    placeholderMemoryCacheKey("thumb_${item.stableKey}")
                }
            }
            .precision(Precision.INEXACT)
            .crossfade(!instantMode)
            .build()
    }

    val painter = rememberAsyncImagePainter(
        model = imageRequest,
        contentScale = contentScale,
        filterQuality = FilterQuality.High,
        onSuccess = { success ->
            hasLoadedOnce = true
            val intrinsic = success.painter.intrinsicSize
            if (intrinsic.width > 0f && intrinsic.height > 0f &&
                intrinsic.width.isFinite() && intrinsic.height.isFinite()
            ) {
                onIntrinsicAspectRatio?.invoke(intrinsic.width / intrinsic.height)
            }
        }
    )
    val painterState = painter.state

    // Use a single cancellable animation driver for smooth double-tap zoom transitions
    fun animateTransformTo(targetScale: Float, targetX: Float, targetY: Float, stiffness: Float = 380f) {
        zoomAnimJob?.cancel()
        val startScale = if (zoomScale.isFinite()) zoomScale else 1f
        val startX = if (panOffsetX.isFinite()) panOffsetX else 0f
        val startY = if (panOffsetY.isFinite()) panOffsetY else 0f
        zoomAnimJob = scope.launch {
            val driver = Animatable(0f)
            driver.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = stiffness)) {
                val t = value
                val nextS = lerpFloat(startScale, targetScale, t)
                val nextX = lerpFloat(startX, targetX, t)
                val nextY = lerpFloat(startY, targetY, t)
                zoomScale = if (nextS.isFinite()) nextS.coerceIn(1f, 5f) else 1f
                panOffsetX = if (nextX.isFinite()) nextX else 0f
                panOffsetY = if (nextY.isFinite()) nextY else 0f
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(item.stableKey, containerSize) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tapOffset ->
                        if (zoomScale > 1.08f) {
                            animateTransformTo(1f, 0f, 0f, stiffness = 420f)
                        } else {
                            val targetScale = 2.75f
                            val w = containerSize.width.toFloat().coerceAtLeast(1f)
                            val h = containerSize.height.toFloat().coerceAtLeast(1f)
                            val maxOffsetX = ((w * (targetScale - 1f)) * 0.5f).coerceAtLeast(0f)
                            val maxOffsetY = ((h * (targetScale - 1f)) * 0.5f).coerceAtLeast(0f)
                            val tapX = if (tapOffset.x.isFinite()) tapOffset.x else w * 0.5f
                            val tapY = if (tapOffset.y.isFinite()) tapOffset.y else h * 0.5f
                            val targetX = ((w * 0.5f - tapX) * (targetScale - 1f)).coerceIn(-maxOffsetX, maxOffsetX)
                            val targetY = ((h * 0.5f - tapY) * (targetScale - 1f)).coerceIn(-maxOffsetY, maxOffsetY)
                            animateTransformTo(targetScale, targetX, targetY, stiffness = 380f)
                        }
                    }
                )
            }
            .pointerInput(item.stableKey, containerSize) {
                // Custom gesture handler:
                // - Multi-touch (pinch-zoom) ALWAYS works with NaN-safe centroid focal-point anchoring.
                // - Single-finger pan ONLY consumes events when zoomed in (scale > 1.01f).
                // - At 1x zoom, single-finger drags stay UNCONSUMED so HorizontalPager & swipe-down-to-dismiss never conflict!
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val currentScale = zoomScale
                        val shouldHandle = pressedCount >= 2 || currentScale > 1.01f
                        if (shouldHandle) {
                            zoomAnimJob?.cancel()
                            zoomAnimJob = null
                            val zoomChange = if (pressedCount >= 2) event.calculateZoom() else 1f
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val next = computePinchZoomTransform(
                                currentScale = currentScale,
                                currentOffsetX = panOffsetX,
                                currentOffsetY = panOffsetY,
                                zoomChange = zoomChange,
                                panChange = panChange,
                                centroid = centroid,
                                containerWidthPx = containerSize.width.toFloat(),
                                containerHeightPx = containerSize.height.toFloat(),
                                minScale = 1f,
                                maxScale = 5f
                            )
                            zoomScale = next.scale
                            panOffsetX = next.offsetX
                            panOffsetY = next.offsetY
                            event.changes.forEach { if (it.pressed) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    // Snap cleanly back to identity if user released just above 1x
                    if (zoomScale in 1.001f..1.04f) {
                        animateTransformTo(1f, 0f, 0f, stiffness = 460f)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Keep the Image renderer mounted permanently so scale/pan/rotation/chrome updates never reload or flash black
        Image(
            painter = painter,
            contentDescription = item.name,
            contentScale = contentScale,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val safeS = if (zoomScale.isFinite()) zoomScale.coerceIn(1f, 5f) else 1f
                    val safeX = if (panOffsetX.isFinite()) panOffsetX else 0f
                    val safeY = if (panOffsetY.isFinite()) panOffsetY else 0f
                    transformOrigin = TransformOrigin.Center
                    scaleX = safeS
                    scaleY = safeS
                    translationX = safeX
                    translationY = safeY
                    rotationZ = animatedRotation
                }
        )

        if (!hasLoadedOnce && painterState is AsyncImagePainter.State.Loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp)
                )
            }
        } else if (!hasLoadedOnce && painterState is AsyncImagePainter.State.Error) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.BrokenImage,
                    contentDescription = "Unable to load image",
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "Unable to decode .${item.extension.ifEmpty { "image" }} file",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.80f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
