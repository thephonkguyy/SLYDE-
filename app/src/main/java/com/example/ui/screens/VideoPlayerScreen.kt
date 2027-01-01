package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import com.example.ui.components.LiquidGlassSquashToggle
import com.example.ui.components.LocalSlydeMotion
import com.example.ui.components.SlydeAlertDialog
import com.example.ui.components.SlydeEasing
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.rememberAsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.media.MediaDecoderModule
import com.example.data.media.SubtitleCue
import com.example.data.media.SubtitleSyncParser
import com.example.model.AppSettings
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.PlaybackSource
import com.example.ui.components.LiquidGlassCircularControlButton
import com.example.ui.components.LiquidGlassLensIconButton
import com.example.ui.components.LiquidGlassMediaPanel
import com.example.ui.components.LiquidGlassPillActionChip
import com.example.ui.components.LocalSlydeMotion
import com.example.ui.components.recordLiquidGlassBackdrop
import com.example.ui.components.rememberLiquidGlassMediaBackdrop
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.ui.platform.LocalDensity
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaSession
import com.example.data.media.MediaPlaybackCoordinator
import com.example.data.media.SyldeAudioService
import com.example.data.media.VideoPlaylistForwardingPlayer
import com.example.data.media.VideoSessionMetadataBuilder
import com.example.ui.components.SyldeMediaSlider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure continuous accumulator update for vertical volume swipe gestures.
 * Eliminates the integer-truncation deadzone where small drag deltas get lost
 * between frames when reading back AudioManager's integer stream volume.
 */
data class VolumeStepResult(
    val nextAccumulator: Float,
    val streamVolume: Int,
    val displayFraction: Float
)

internal fun computeNextVolumeStep(
    currentAccumulator: Float,
    dragDeltaPx: Float,
    containerHeightPx: Float,
    maxVolume: Int,
    sensitivityMultiplier: Float = 1.0f
): VolumeStepResult {
    val safeMax = maxVolume.coerceAtLeast(1)
    val safeHeight = containerHeightPx.coerceAtLeast(1f) * 0.65f
    val normalizedDelta = (-dragDeltaPx / safeHeight) * sensitivityMultiplier
    val nextAcc = (currentAccumulator + normalizedDelta * safeMax).coerceIn(0f, safeMax.toFloat())
    val targetInt = nextAcc.roundToInt().coerceIn(0, safeMax)
    return VolumeStepResult(
        nextAccumulator = nextAcc,
        streamVolume = targetInt,
        displayFraction = (nextAcc / safeMax.toFloat()).coerceIn(0f, 1f)
    )
}

@UnstableApi
enum class VideoAspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT),
    CROP("Crop", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL)
}

enum class VideoReplayMode(val label: String) {
    PLAY_ONCE("Play once"),
    REPLAY("Replay"),
    CONTINUOUS_LOOP("Loop");

    fun next(): VideoReplayMode = when (this) {
        PLAY_ONCE -> REPLAY
        REPLAY -> CONTINUOUS_LOOP
        CONTINUOUS_LOOP -> PLAY_ONCE
    }

    val isLooping: Boolean get() = this == CONTINUOUS_LOOP
}

internal fun resolveExoRepeatMode(mode: VideoReplayMode): Int {
    return if (mode.isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
}

internal const val VIDEO_CONTROLS_AUTO_HIDE_MS = 3_000L

internal fun shouldAutoHideVideoControls(
    showControls: Boolean,
    isPlaying: Boolean,
    isDraggingTimeline: Boolean,
    isGestureDragging: Boolean,
    anyDialogOpen: Boolean,
    hasEnded: Boolean,
    hasError: Boolean,
    isInPipMode: Boolean
): Boolean {
    return showControls &&
        isPlaying &&
        !isDraggingTimeline &&
        !isGestureDragging &&
        !anyDialogOpen &&
        !hasEnded &&
        !hasError &&
        !isInPipMode
}

internal fun resolveHorizontalVideoSwipeTarget(
    totalDxPx: Float,
    thresholdPx: Float,
    currentIndex: Int,
    playlistSize: Int
): Int? {
    if (playlistSize <= 1 || thresholdPx <= 0f) return null
    return when {
        totalDxPx <= -thresholdPx && currentIndex < playlistSize - 1 -> currentIndex + 1
        totalDxPx >= thresholdPx && currentIndex > 0 -> currentIndex - 1
        else -> null
    }
}

internal fun shouldRestoreSavedPosition(savedPosMs: Long, durationMs: Long): Boolean {
    return savedPosMs > 3_000L && durationMs > 5_000L && savedPosMs < (durationMs - 1_500L)
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    item: FileItem,
    settings: AppSettings,
    playlistItems: List<FileItem> = listOf(item),
    onSelectItem: (FileItem) -> Unit = {},
    onPickAnotherFile: () -> Unit = {},
    onBack: () -> Unit,
    onOpenExternal: (FileItem) -> Unit,
    onShowInfo: (FileItem, Map<String, String>) -> Unit,
    loadSavedPosition: suspend (String) -> Long = { 0L },
    onSavePosition: (String, Long, Long) -> Unit = { _, _, _ -> },
    instantMode: Boolean = false,
    playbackSource: PlaybackSource = PlaybackSource.INTERNAL,
    codecWarning: String? = null,
    isActionBusy: Boolean = false,
    showBrowseButton: Boolean = true,
    onOpenInSlyde: (() -> Unit)? = null,
    onSaveExternal: (() -> Unit)? = null,
    onAddToVault: (() -> Unit)? = null,
    onShareExternal: (() -> Unit)? = null,
    openingTarget: ThumbnailTargetBounds? = null,
    onResolveThumbnailTarget: (suspend (String) -> ThumbnailTargetBounds?)? = null,
    onHiddenThumbnailKeyChanged: ((String?) -> Unit)? = null,
    onInteractiveDismiss: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val motion = LocalSlydeMotion.current
    val animationsEnabled = motion.effectiveAnimationsEnabled
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val showExternalActions = playbackSource == PlaybackSource.EXTERNAL
    val liquidGlassEnabled = settings.liquidGlassEnabled
    val videoBackdrop = rememberLiquidGlassMediaBackdrop(enabled = liquidGlassEnabled)

    val currentIndex = remember(playlistItems, item.uri) {
        playlistItems.indexOfFirst { it.uri == item.uri }.takeIf { it >= 0 } ?: 0
    }
    val hasPrev = playlistItems.size > 1 && currentIndex > 0
    val hasNext = playlistItems.size > 1 && currentIndex < playlistItems.lastIndex

    var userRequestedLandscape by remember { mutableStateOf<Boolean?>(if (instantMode) null else settings.autoRotateVideo) }
    var isLandscape by remember { mutableStateOf(if (instantMode) false else settings.autoRotateVideo) }
    var isFullscreen by remember { mutableStateOf(if (instantMode) false else settings.autoRotateVideo) }
    var showControls by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var hasEnded by remember(item.uri) { mutableStateOf(false) }
    var replayMode by remember { mutableStateOf(VideoReplayMode.PLAY_ONCE) }
    var positionMs by remember(item.uri) { mutableLongStateOf(0L) }
    var durationMs by remember(item.uri) { mutableLongStateOf(item.durationMillis.coerceAtLeast(1L)) }
    var playbackSpeed by remember { mutableFloatStateOf(settings.defaultPlaybackSpeed.coerceIn(0.25f, 4.0f)) }
    var aspectMode by remember { mutableStateOf(VideoAspectMode.FIT) }
    var allowBackgroundAudio by remember { mutableStateOf(settings.videoBackgroundAudio) }
    var isInPipMode by remember { mutableStateOf(false) }
    var videoZoomScale by remember(item.uri) { mutableFloatStateOf(1f) }
    var videoPanX by remember(item.uri) { mutableFloatStateOf(0f) }
    var videoPanY by remember(item.uri) { mutableFloatStateOf(0f) }
    var videoContainerSize by remember { mutableStateOf(IntSize.Zero) }
    var appliedSavedPosition by remember(item.uri) { mutableStateOf(false) }
    var pendingSavedPositionMs by remember(item.uri) { mutableLongStateOf(0L) }

    var errorMessage by remember(item.uri) { mutableStateOf<String?>(null) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var externalSubtitleCues by remember(item.uri) { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var externalSubtitleName by remember(item.uri) { mutableStateOf<String?>(null) }
    var subtitleOffsetMs by remember(item.uri) { mutableLongStateOf(0L) }
    var externalSubEnabled by remember(item.uri) { mutableStateOf(true) }

    var showSpeedDialog by remember { mutableStateOf(false) }
    var showAudioTrackDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }

    val speedGestureDensity = LocalDensity.current
    val speedGestureMachine = remember(speedGestureDensity) {
        PlaybackSpeedGestureStateMachine(
            lockThresholdPx = with(speedGestureDensity) { 42.dp.toPx() },
            unlockThresholdPx = with(speedGestureDensity) { 36.dp.toPx() },
            directionalRatio = 1.15f
        )
    }
    var speedGestureState by remember { mutableStateOf(SpeedGestureState.IDLE) }
    var is2xTemporaryActive by remember { mutableStateOf(false) }
    var is2xLockedActive by remember { mutableStateOf(false) }
    var speedBefore2x by remember { mutableFloatStateOf(1.0f) }
    var isDraggingTimeline by remember { mutableStateOf(false) }
    var dragPreviewPositionMs by remember { mutableLongStateOf(0L) }
    var controlsInteractionTick by remember { mutableIntStateOf(0) }
    var videoSizeWidth by remember(item.uri) { mutableIntStateOf(item.width) }
    var videoSizeHeight by remember(item.uri) { mutableIntStateOf(item.height) }
    var isHorizontalSwiping by remember { mutableStateOf(false) }
    val swipeOffsetX = remember { Animatable(0f) }

    val bumpControlsTimer: () -> Unit = {
        showControls = true
        controlsInteractionTick++
    }

    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudFraction by remember { mutableFloatStateOf(0f) }
    var gestureIsBrightness by remember { mutableStateOf(true) }
    var isGestureDragging by remember { mutableStateOf(false) }

    var currentBrightness by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it in 0f..1f } ?: 0.5f
        )
    }

    val supportsPip = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    var videoContainerOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var firstFrameRendered by remember(item.uri) { mutableStateOf(false) }

    // Shared opening & closing thumbnail transition state
    val shouldRunThumbOpen = openingTarget != null && !showExternalActions && !instantMode && animationsEnabled
    val shouldRunFadeOpen = openingTarget == null && !instantMode && animationsEnabled
    var transOffsetX by remember { mutableFloatStateOf(0f) }
    var transOffsetY by remember { mutableFloatStateOf(0f) }
    var transScale by remember { mutableFloatStateOf(if (shouldRunFadeOpen) 0.965f else 1f) }
    var transBackdropAlpha by remember { mutableFloatStateOf(if (shouldRunThumbOpen || shouldRunFadeOpen) 0f else 1f) }
    var transMediaAlpha by remember { mutableFloatStateOf(if (shouldRunThumbOpen || shouldRunFadeOpen) 0f else 1f) }
    var transChromeAlpha by remember { mutableFloatStateOf(if (shouldRunThumbOpen || shouldRunFadeOpen) 0f else 1f) }
    var transClipWUnscaled by remember { mutableFloatStateOf(0f) }
    var transClipHUnscaled by remember { mutableFloatStateOf(0f) }
    var transCornerUnscaled by remember { mutableFloatStateOf(0f) }
    var useTransClip by remember { mutableStateOf(false) }
    var isAnimatingOpen by remember { mutableStateOf(shouldRunThumbOpen || shouldRunFadeOpen) }
    var hasStartedOpenAnim by remember { mutableStateOf(false) }
    var isAnimatingClose by remember { mutableStateOf(false) }
    var openAnimJob by remember { mutableStateOf<Job?>(null) }
    var closeAnimJob by remember { mutableStateOf<Job?>(null) }

    val latestOnHiddenChanged by rememberUpdatedState(onHiddenThumbnailKeyChanged)
    val latestOnResolveTarget by rememberUpdatedState(onResolveThumbnailTarget)
    val latestOnInteractiveDismiss by rememberUpdatedState(onInteractiveDismiss)
    val latestOnBack by rememberUpdatedState(onBack)

    val transClipShape = remember {
        CenteredRoundedRectShape(
            widthPxProvider = { transClipWUnscaled },
            heightPxProvider = { transClipHUnscaled },
            cornerRadiusPxProvider = { transCornerUnscaled }
        )
    }

    val posterRequest = remember(item.uri, item.stableKey) {
        ImageRequest.Builder(context)
            .data(item.uri)
            .size(720)
            .allowHardware(false)
            .memoryCacheKey("thumb_${item.stableKey}")
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }
    val posterPainter = rememberAsyncImagePainter(model = posterRequest)

    LaunchedEffect(videoContainerSize, hasStartedOpenAnim) {
        if (hasStartedOpenAnim || !isAnimatingOpen) return@LaunchedEffect
        if (shouldRunThumbOpen && (videoContainerSize.width <= 0 || videoContainerSize.height <= 0)) return@LaunchedEffect
        hasStartedOpenAnim = true
        val activeW = videoContainerSize.width.toFloat()
        val activeH = videoContainerSize.height.toFloat()
        val activeOrigin = videoContainerOriginInRoot
        val validThumb = shouldRunThumbOpen && isValidThumbnailTarget(openingTarget, activeW, activeH, activeOrigin)

        openAnimJob?.cancel()
        openAnimJob = scope.launch {
            if (validThumb && openingTarget != null) {
                val videoAspect = if (item.width > 0 && item.height > 0) {
                    item.width.toFloat() / item.height.toFloat()
                } else {
                    openingTarget.rectInRoot.width / openingTarget.rectInRoot.height.coerceAtLeast(1f)
                }
                val geom = computeThumbnailReturnGeometry(
                    containerWidthPx = activeW,
                    containerHeightPx = activeH,
                    containerOriginInRoot = activeOrigin,
                    imageAspectRatio = videoAspect,
                    rotationDegrees = 0f,
                    fillScreenMode = false,
                    targetRectInRoot = openingTarget.rectInRoot,
                    targetCornerRadiusPx = openingTarget.cornerRadiusPx
                )
                val endClipW = geom.renderedWidthPx
                val endClipH = geom.renderedHeightPx
                val startScale = geom.targetScale.coerceAtLeast(0.04f)

                latestOnHiddenChanged?.invoke(item.stableKey)
                transOffsetX = geom.targetTranslationX
                transOffsetY = geom.targetTranslationY
                transScale = startScale
                transClipWUnscaled = geom.targetClipWidthPx / startScale
                transClipHUnscaled = geom.targetClipHeightPx / startScale
                transCornerUnscaled = geom.targetCornerRadiusPx / startScale
                useTransClip = true
                transBackdropAlpha = 0f
                transMediaAlpha = 1f
                transChromeAlpha = 0f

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

                    transOffsetX = lerpFloat(geom.targetTranslationX, 0f, t)
                    transOffsetY = lerpFloat(geom.targetTranslationY, 0f, t)
                    transScale = curScale
                    transClipWUnscaled = curClipW / curScale
                    transClipHUnscaled = curClipH / curScale
                    transCornerUnscaled = curCorner / curScale
                    transBackdropAlpha = (t * 1.3f).coerceIn(0f, 1f)
                    transChromeAlpha = ((t - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    transMediaAlpha = 1f
                }
            } else {
                useTransClip = false
                transOffsetX = 0f
                transOffsetY = 0f
                val driver = Animatable(0f)
                driver.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MEDIA_FADE_DURATION_MS,
                        easing = ExternalViewerEnterEasing
                    )
                ) {
                    val t = value
                    transScale = lerpFloat(0.965f, 1f, t)
                    transBackdropAlpha = t
                    transMediaAlpha = t
                    transChromeAlpha = t
                }
            }
            transOffsetX = 0f
            transOffsetY = 0f
            transScale = 1f
            transBackdropAlpha = 1f
            transMediaAlpha = 1f
            transChromeAlpha = 1f
            useTransClip = false
            isAnimatingOpen = false
            latestOnHiddenChanged?.invoke(null)
        }
    }

    val exitPlayer: () -> Unit = {
        if (!isAnimatingClose) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            if (showExternalActions || instantMode || !animationsEnabled) {
                openAnimJob?.cancel()
                closeAnimJob?.cancel()
                latestOnHiddenChanged?.invoke(null)
                latestOnBack()
            } else {
                val startX = transOffsetX
                val startY = transOffsetY
                val startScale = transScale.coerceAtLeast(0.04f)
                val startBackdrop = transBackdropAlpha.coerceIn(0f, 1f)
                val startMediaAlpha = transMediaAlpha.coerceIn(0f, 1f)
                val activeW = videoContainerSize.width.toFloat()
                val activeH = videoContainerSize.height.toFloat()
                val activeOrigin = videoContainerOriginInRoot
                val closingKey = item.stableKey

                openAnimJob?.cancel()
                closeAnimJob?.cancel()
                isAnimatingOpen = false
                isAnimatingClose = true

                closeAnimJob = scope.launch {
                    val resolvedTarget = latestOnResolveTarget?.invoke(closingKey)
                    val hasValidThumb = isValidThumbnailTarget(resolvedTarget, activeW, activeH, activeOrigin)

                    val driver = Animatable(0f)
                    if (hasValidThumb && resolvedTarget != null) {
                        latestOnHiddenChanged?.invoke(closingKey)
                        val videoAspect = if (item.width > 0 && item.height > 0) {
                            item.width.toFloat() / item.height.toFloat()
                        } else {
                            resolvedTarget.rectInRoot.width / resolvedTarget.rectInRoot.height.coerceAtLeast(1f)
                        }
                        val geom = computeThumbnailReturnGeometry(
                            containerWidthPx = activeW,
                            containerHeightPx = activeH,
                            containerOriginInRoot = activeOrigin,
                            imageAspectRatio = videoAspect,
                            rotationDegrees = 0f,
                            fillScreenMode = false,
                            targetRectInRoot = resolvedTarget.rectInRoot,
                            targetCornerRadiusPx = resolvedTarget.cornerRadiusPx
                        )
                        val startClipWOnScreen = geom.renderedWidthPx * startScale
                        val startClipHOnScreen = geom.renderedHeightPx * startScale
                        transClipWUnscaled = (startClipWOnScreen / startScale).coerceAtLeast(1f)
                        transClipHUnscaled = (startClipHOnScreen / startScale).coerceAtLeast(1f)
                        transCornerUnscaled = 0f
                        useTransClip = true

                        driver.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = MEDIA_CLOSE_DURATION_MS,
                                easing = ReturnToThumbnailEasing
                            )
                        ) {
                            val t = value
                            val curScale = lerpFloat(startScale, geom.targetScale, t).coerceAtLeast(0.04f)
                            val curClipW = lerpFloat(startClipWOnScreen, geom.targetClipWidthPx, t)
                            val curClipH = lerpFloat(startClipHOnScreen, geom.targetClipHeightPx, t)
                            val curCorner = lerpFloat(0f, geom.targetCornerRadiusPx, t)

                            transOffsetX = lerpFloat(startX, geom.targetTranslationX, t)
                            transOffsetY = lerpFloat(startY, geom.targetTranslationY, t)
                            transScale = curScale
                            transClipWUnscaled = curClipW / curScale
                            transClipHUnscaled = curClipH / curScale
                            transCornerUnscaled = curCorner / curScale
                            transBackdropAlpha = lerpFloat(startBackdrop, 0f, (t * 1.45f).coerceIn(0f, 1f))
                            transMediaAlpha = 1f
                        }
                    } else {
                        useTransClip = false
                        driver.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = MEDIA_FADE_DURATION_MS,
                                easing = FastOutLinearInEasing
                            )
                        ) {
                            val t = value
                            transScale = lerpFloat(startScale, (startScale * 0.94f).coerceAtLeast(0.5f), t)
                            transBackdropAlpha = lerpFloat(startBackdrop, 0f, t)
                            transMediaAlpha = lerpFloat(startMediaAlpha, 0f, t)
                        }
                    }
                    latestOnHiddenChanged?.invoke(null)
                    (latestOnInteractiveDismiss ?: latestOnBack).invoke()
                }
            }
        }
    }

    BackHandler(onBack = exitPlayer)

    val latestItem by rememberUpdatedState(item)
    val exoPlayer = remember(instantMode) {
        if (instantMode) {
            MediaDecoderModule.createInstantVideoPlayer(context)
        } else {
            MediaDecoderModule.createVideoPlayer(context)
        }
    }

    val latestPlaylist by rememberUpdatedState(playlistItems)
    val latestCurrentIndex by rememberUpdatedState(currentIndex)
    val latestOnSelectItem by rememberUpdatedState(onSelectItem)

    val switchVideoAt: (Int) -> Unit = { targetIdx ->
        val list = latestPlaylist
        if (targetIdx in list.indices && list[targetIdx].uri != latestItem.uri) {
            bumpControlsTimer()
            if (settings.rememberPlaybackPosition && exoPlayer.duration > 0L) {
                onSavePosition(latestItem.uri.toString(), exoPlayer.currentPosition, exoPlayer.duration)
            }
            latestOnSelectItem(list[targetIdx])
        }
    }

    // Single authoritative Media3 MediaSession attached to SyldeAudioService so notifications,
    // lock-screen controls, and Bluetooth headset buttons drive the real active video ExoPlayer.
    val videoMediaSession = remember(exoPlayer) {
        runCatching {
            val forwarding = VideoPlaylistForwardingPlayer(
                player = exoPlayer,
                hasPreviousProvider = { latestPlaylist.size > 1 && latestCurrentIndex > 0 },
                hasNextProvider = { latestPlaylist.size > 1 && latestCurrentIndex < latestPlaylist.lastIndex },
                onPrevious = {
                    val prevIdx = latestCurrentIndex - 1
                    if (prevIdx >= 0) switchVideoAt(prevIdx)
                },
                onNext = {
                    val nextIdx = latestCurrentIndex + 1
                    if (nextIdx <= latestPlaylist.lastIndex) switchVideoAt(nextIdx)
                }
            )
            MediaSession.Builder(context.applicationContext, forwarding)
                .setId("${SyldeAudioService.VIDEO_SESSION_ID}_${System.identityHashCode(exoPlayer)}")
                .setSessionActivity(SyldeAudioService.buildVideoSessionActivity(context))
                .build()
        }.getOrNull()
    }

    LaunchedEffect(exoPlayer, item.uri) {
        firstFrameRendered = false
        hasEnded = false
        errorMessage = null
        appliedSavedPosition = false
        pendingSavedPositionMs = 0L
        videoSizeWidth = item.width
        videoSizeHeight = item.height
        MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.VIDEO)
        exoPlayer.setMediaItem(
            VideoSessionMetadataBuilder.buildVideoMediaItem(
                item = item,
                videoWidth = item.width,
                videoHeight = item.height,
                playlistIndex = currentIndex,
                playlistSize = playlistItems.size
            )
        )
        exoPlayer.repeatMode = resolveExoRepeatMode(replayMode)
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !settings.preferSubtitles)
            .build()
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        videoMediaSession?.let { session ->
            SyldeAudioService.attachVideoSession(
                context = context,
                session = session,
                shouldStartService = allowBackgroundAudio || !instantMode
            )
            SyldeAudioService.notifyVideoSessionUpdated(session, startForegroundIfPlaying = true)
        }
    }

    // Load bounded thumbnail artwork off the main thread and push rich MediaMetadata to the
    // notification & lock-screen controls strictly on exoPlayer's applicationLooper.
    var cachedArtworkUri by remember(exoPlayer, item.uri) { mutableStateOf<String?>(null) }
    var cachedArtworkBytes by remember(exoPlayer, item.uri) { mutableStateOf<ByteArray?>(null) }
    var isPlayerActiveForMetadata by remember(exoPlayer) { mutableStateOf(true) }
    DisposableEffect(exoPlayer) {
        isPlayerActiveForMetadata = true
        onDispose { isPlayerActiveForMetadata = false }
    }
    LaunchedEffect(exoPlayer, item.uri, videoSizeWidth, videoSizeHeight, currentIndex, playlistItems.size) {
        if (instantMode && VideoSessionMetadataBuilder.isVaultItem(item)) return@LaunchedEffect
        val targetUriStr = item.uri.toString()
        val artBytes = when {
            VideoSessionMetadataBuilder.isVaultItem(item) -> null
            cachedArtworkUri == targetUriStr -> cachedArtworkBytes
            else -> {
                val loaded = VideoSessionMetadataBuilder.loadVideoThumbnailBytes(context, item.uri)
                cachedArtworkUri = targetUriStr
                cachedArtworkBytes = loaded
                loaded
            }
        }
        val applyMetadata = Runnable {
            if (!isPlayerActiveForMetadata) return@Runnable
            runCatching {
                val cur = exoPlayer.currentMediaItem ?: return@runCatching
                if (cur.mediaId != targetUriStr) return@runCatching
                val updatedMeta = VideoSessionMetadataBuilder.buildMediaMetadata(
                    item = item,
                    videoWidth = videoSizeWidth,
                    videoHeight = videoSizeHeight,
                    playlistIndex = currentIndex,
                    playlistSize = playlistItems.size,
                    artworkBytes = artBytes
                )
                val updatedItem = cur.buildUpon().setMediaMetadata(updatedMeta).build()
                exoPlayer.replaceMediaItem(exoPlayer.currentMediaItemIndex, updatedItem)
                videoMediaSession?.let { session ->
                    SyldeAudioService.notifyVideoSessionUpdated(session, startForegroundIfPlaying = exoPlayer.isPlaying)
                }
            }
        }
        val playerLooper = exoPlayer.applicationLooper
        if (android.os.Looper.myLooper() == playerLooper) {
            applyMetadata.run()
        } else {
            android.os.Handler(playerLooper).post(applyMetadata)
        }
    }

    DisposableEffect(exoPlayer, item.uri) {
        val currentUri = item.uri.toString()
        onDispose {
            if (settings.rememberPlaybackPosition && exoPlayer.duration > 0L) {
                onSavePosition(currentUri, exoPlayer.currentPosition, exoPlayer.duration)
            }
        }
    }

    LaunchedEffect(exoPlayer, replayMode) {
        exoPlayer.repeatMode = resolveExoRepeatMode(replayMode)
        if (replayMode.isLooping && hasEnded) {
            hasEnded = false
            exoPlayer.seekTo(0L)
            exoPlayer.play()
        }
    }

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                SubtitleSyncParser.loadFromUri(context, uri)
                    .onSuccess { cues ->
                        if (cues.isNotEmpty()) {
                            externalSubtitleCues = cues
                            externalSubtitleName = uri.lastPathSegment ?: "External subtitle"
                            externalSubEnabled = true
                            // Disable embedded text track so external synced cues render cleanly without overlap
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                        }
                    }
            }
        }
    }

    fun applySpeedGestureEffect(effect: SpeedGestureEffect) {
        speedGestureState = speedGestureMachine.state
        when (effect) {
            SpeedGestureEffect.None -> Unit
            is SpeedGestureEffect.Activate2x -> {
                if (!is2xLockedActive && !is2xTemporaryActive) {
                    speedBefore2x = playbackSpeed
                }
                playbackSpeed = 2.0f
                exoPlayer.playbackParameters = PlaybackParameters(2.0f)
                is2xTemporaryActive = true
                is2xLockedActive = false
                if (effect.haptic && settings.hapticFeedbackEnabled) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
            is SpeedGestureEffect.Lock2x -> {
                is2xLockedActive = true
                is2xTemporaryActive = false
                playbackSpeed = 2.0f
                exoPlayer.playbackParameters = PlaybackParameters(2.0f)
                if (effect.haptic && settings.hapticFeedbackEnabled) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
            is SpeedGestureEffect.EnteringUnlock -> {
                is2xLockedActive = false
                is2xTemporaryActive = true
                if (effect.haptic && settings.hapticFeedbackEnabled) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
            SpeedGestureEffect.RestoreNormal -> {
                is2xLockedActive = false
                is2xTemporaryActive = false
                playbackSpeed = speedBefore2x
                exoPlayer.playbackParameters = PlaybackParameters(speedBefore2x)
            }
        }
    }

    fun unlock2x() {
        applySpeedGestureEffect(speedGestureMachine.manualUnlock())
    }

    // Lifecycle & PiP awareness
    DisposableEffect(lifecycleOwner, exoPlayer, allowBackgroundAudio) {
        val observer = LifecycleEventObserver { _, event ->
            val pipNow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && (activity?.isInPictureInPictureMode == true)
            isInPipMode = pipNow
            if (event == Lifecycle.Event.ON_STOP && !pipNow) {
                applySpeedGestureEffect(speedGestureMachine.onCancel(forceUnlockIfLocked = false))
                if (!allowBackgroundAudio) {
                    exoPlayer.pause()
                }
            } else if (event == Lifecycle.Event.ON_RESUME) {
                isInPipMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && (activity?.isInPictureInPictureMode == true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(exoPlayer) {
        MediaPlaybackCoordinator.registerVideoPauseHandler {
            exoPlayer.pause()
        }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    hasEnded = false
                    MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.VIDEO)
                }
                videoMediaSession?.let { session ->
                    SyldeAudioService.notifyVideoSessionUpdated(session, startForegroundIfPlaying = playing)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoSizeWidth = videoSize.width
                    videoSizeHeight = videoSize.height
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                val rawDur = exoPlayer.duration
                if (rawDur > 0L) durationMs = rawDur
                if (playbackState == Player.STATE_READY && !appliedSavedPosition && pendingSavedPositionMs > 0L) {
                    appliedSavedPosition = true
                    if (shouldRestoreSavedPosition(pendingSavedPositionMs, rawDur)) {
                        exoPlayer.seekTo(pendingSavedPositionMs)
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (!replayMode.isLooping) {
                        hasEnded = true
                        isPlaying = false
                        showControls = true
                        if (rawDur > 0L) positionMs = rawDur
                    }
                    if (settings.rememberPlaybackPosition && rawDur > 0L) {
                        onSavePosition(latestItem.uri.toString(), rawDur, rawDur)
                    }
                } else if (playbackState == Player.STATE_READY) {
                    hasEnded = false
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }

            override fun onPlayerError(error: PlaybackException) {
                val ext = latestItem.extension.ifEmpty { "video" }
                errorMessage = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                        "This device's hardware/software decoder does not support the codec in this .$ext file."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                        "Unsupported or damaged container format (.$ext)."
                    else ->
                        "Playback failed: ${error.localizedMessage ?: "Unsupported or corrupt media stream"}"
                }
            }
        }
        exoPlayer.addListener(listener)
        if (settings.keepScreenAwakeVideo) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            exoPlayer.removeListener(listener)
            MediaPlaybackCoordinator.clearVideoPauseHandler()
            videoMediaSession?.let { session ->
                SyldeAudioService.detachVideoSession(session)
                runCatching { session.release() }
            }
            openAnimJob?.cancel()
            closeAnimJob?.cancel()
            latestOnHiddenChanged?.invoke(null)
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.release()
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { window ->
                val attrs = window.attributes
                attrs.screenBrightness = -1f
                window.attributes = attrs
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(item.uri, settings.rememberPlaybackPosition) {
        if (settings.rememberPlaybackPosition) {
            val savedPos = loadSavedPosition(item.uri.toString())
            pendingSavedPositionMs = savedPos
            if (savedPos > 0L && exoPlayer.playbackState == Player.STATE_READY && !appliedSavedPosition) {
                appliedSavedPosition = true
                if (shouldRestoreSavedPosition(savedPos, exoPlayer.duration)) {
                    exoPlayer.seekTo(savedPos)
                }
            }
        }
    }

    LaunchedEffect(userRequestedLandscape, isFullscreen) {
        userRequestedLandscape?.let { land ->
            activity?.requestedOrientation = if (land) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
        activity?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isLandscape || isFullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(exoPlayer, isPlaying, isBuffering) {
        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
        while (isPlaying || isBuffering) {
            delay(200L)
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
        }
    }

    LaunchedEffect(gestureHudLabel, isGestureDragging) {
        if (gestureHudLabel != null && !isGestureDragging) {
            delay(1050L)
            gestureHudLabel = null
        }
    }

    // Auto-fade playback controls after 3 seconds of inactivity while playing.
    // Timer pauses while dragging the timeline, dragging gestures, or viewing any popup dialog.
    val anyDialogOpen = showSpeedDialog || showAudioTrackDialog || showSubtitleDialog
    LaunchedEffect(
        showControls,
        controlsInteractionTick,
        isPlaying,
        isDraggingTimeline,
        isGestureDragging,
        anyDialogOpen,
        hasEnded,
        errorMessage,
        isInPipMode
    ) {
        if (
            shouldAutoHideVideoControls(
                showControls = showControls,
                isPlaying = isPlaying,
                isDraggingTimeline = isDraggingTimeline,
                isGestureDragging = isGestureDragging,
                anyDialogOpen = anyDialogOpen,
                hasEnded = hasEnded,
                hasError = errorMessage != null,
                isInPipMode = isInPipMode
            )
        ) {
            delay(VIDEO_CONTROLS_AUTO_HIDE_MS)
            showControls = false
        }
    }

    // Gently settle swipe offset and clear any stale 2x gesture state when switching videos.
    LaunchedEffect(item.uri) {
        applySpeedGestureEffect(speedGestureMachine.onCancel(forceUnlockIfLocked = true))
        if (swipeOffsetX.value != 0f) {
            swipeOffsetX.animateTo(
                targetValue = 0f,
                animationSpec = if (animationsEnabled) tween(220, easing = SlydeEasing.EmphasizedDecelerate) else tween(0)
            )
        }
    }

    LaunchedEffect(isInPipMode, isDraggingTimeline) {
        if (isInPipMode || isDraggingTimeline) {
            applySpeedGestureEffect(speedGestureMachine.onCancel(forceUnlockIfLocked = false))
        }
    }

    val activeExternalSubtitle = remember(externalSubtitleCues, positionMs, subtitleOffsetMs, externalSubEnabled) {
        if (externalSubEnabled && externalSubtitleCues.isNotEmpty()) {
            SubtitleSyncParser.activeCueText(externalSubtitleCues, positionMs, subtitleOffsetMs)
        } else null
    }

    val replayFromStart: () -> Unit = {
        hasEnded = false
        errorMessage = null
        positionMs = 0L
        exoPlayer.seekTo(0L)
        exoPlayer.play()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    videoContainerOriginInRoot = coords.positionInRoot()
                }
            }
            .onSizeChanged { videoContainerSize = it }
            .background(Color.Black.copy(alpha = transBackdropAlpha))
            .clipToBounds()
            .testTag("video_player_screen")
    ) {
        // Backdrop recorder wraps the TextureView-backed media layer at 1:1 root coordinates so
        // live video frames refract smoothly through the floating Liquid Glass controls.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .let { base ->
                    if (liquidGlassEnabled) base.recordLiquidGlassBackdrop(videoBackdrop) else base
                }
        ) {
        // Shared opening/closing media layer: holds exact thumbnail continuity until ExoPlayer
        // renders its first frame and contracts seamlessly back to the thumbnail on close.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin.Center
                    translationX = transOffsetX
                    translationY = transOffsetY
                    scaleX = transScale
                    scaleY = transScale
                    alpha = transMediaAlpha
                    if (useTransClip && transClipWUnscaled > 1f && transClipHUnscaled > 1f) {
                        shape = transClipShape
                        clip = true
                    } else {
                        clip = false
                    }
                }
        ) {
            // TextureView-backed PlayerView prevents SurfaceView punch-hole black frames during zoom,
            // controls toggle, dialogs, fullscreen, and orientation changes.
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.slyde_player_view, null, false) as PlayerView).apply {
                        player = exoPlayer
                        useController = false
                        resizeMode = aspectMode.resizeMode
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                    if (view.resizeMode != aspectMode.resizeMode) {
                        view.resizeMode = aspectMode.resizeMode
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                    val safeS = if (videoZoomScale.isFinite()) videoZoomScale.coerceIn(1f, 3f) else 1f
                    val safeX = if (videoPanX.isFinite()) videoPanX else 0f
                    val safeY = if (videoPanY.isFinite()) videoPanY else 0f
                    transformOrigin = TransformOrigin.Center
                    scaleX = safeS
                    scaleY = safeS
                    translationX = safeX + swipeOffsetX.value
                    translationY = safeY
                }
            )
            // Keep the exact cached video thumbnail visible during opening expansion and until the
            // first video frame renders, eliminating black flashes on launch without snapping back
            // to frame 0 when closing a video that has already played.
            if (!firstFrameRendered) {
                Image(
                    painter = posterPainter,
                    contentDescription = null,
                    contentScale = if (isAnimatingOpen || isAnimatingClose) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        }

        val density = LocalDensity.current
        // Tap, pinch-to-zoom (NaN-safe), horizontal video-to-video swipe, and vertical volume/brightness gestures
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(settings.videoGestureControls, isInPipMode, hasEnded) {
                    if (isInPipMode) return@pointerInput
                    detectTapGestures(
                        onTap = {
                            if (speedGestureMachine.consumedCurrentGesture ||
                                speedGestureState == SpeedGestureState.HOLDING_2X ||
                                speedGestureState == SpeedGestureState.UNLOCKING
                            ) {
                                speedGestureMachine.clearConsumedTapFlag()
                                return@detectTapGestures
                            }
                            if (showControls) {
                                showControls = false
                            } else {
                                bumpControlsTimer()
                            }
                        },
                        onDoubleTap = {
                            bumpControlsTimer()
                            if (hasEnded) {
                                replayFromStart()
                            } else if (videoZoomScale > 1.05f) {
                                videoZoomScale = 1f
                                videoPanX = 0f
                                videoPanY = 0f
                            } else {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                        }
                    )
                }
                .pointerInput(isInPipMode, videoContainerSize) {
                    if (isInPipMode) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            val shouldHandleZoom = pressedCount >= 2 || videoZoomScale > 1.01f
                            if (shouldHandleZoom) {
                                val zoomChange = if (pressedCount >= 2) event.calculateZoom() else 1f
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val next = computePinchZoomTransform(
                                    currentScale = videoZoomScale,
                                    currentOffsetX = videoPanX,
                                    currentOffsetY = videoPanY,
                                    zoomChange = zoomChange,
                                    panChange = panChange,
                                    centroid = centroid,
                                    containerWidthPx = videoContainerSize.width.toFloat(),
                                    containerHeightPx = videoContainerSize.height.toFloat(),
                                    minScale = 1f,
                                    maxScale = 3f
                                )
                                videoZoomScale = next.scale
                                videoPanX = next.offsetX
                                videoPanY = next.offsetY
                                event.changes.forEach { if (it.pressed) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (videoZoomScale in 1.001f..1.04f) {
                            videoZoomScale = 1f
                            videoPanX = 0f
                            videoPanY = 0f
                        }
                    }
                }
                .pointerInput(settings.videoGestureControls, isInPipMode) {
                    if (!settings.videoGestureControls || isInPipMode) return@pointerInput
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val pointerId = down.id
                        val isLeftSide = down.position.x < size.width / 2f
                        var totalDx = 0f
                        var totalDy = 0f
                        var verticalLocked = false

                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        var volumeAccumulator = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                        var lastAppliedVol = volumeAccumulator.roundToInt().coerceIn(0, maxVol)
                        var brightnessAccumulator = activity?.window?.attributes?.screenBrightness
                            ?.takeIf { it in 0f..1f } ?: currentBrightness

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } >= 2 ||
                                    videoZoomScale > 1.01f ||
                                    speedGestureMachine.shouldBlockOtherGestures
                                ) {
                                    break
                                }
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) break
                                if (change.isConsumed) break

                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                totalDx += dx
                                totalDy += dy

                                if (!verticalLocked) {
                                    // Yield immediately if horizontal movement dominates (seeking / scrolling)
                                    if (abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy) * 0.9f) {
                                        break
                                    }
                                    if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx) * 1.25f) {
                                        verticalLocked = true
                                        isGestureDragging = true
                                        // Re-read fresh system volume right at lock time to avoid sudden jumps
                                        volumeAccumulator = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                                        lastAppliedVol = volumeAccumulator.roundToInt().coerceIn(0, maxVol)
                                        brightnessAccumulator = activity?.window?.attributes?.screenBrightness
                                            ?.takeIf { it in 0f..1f } ?: currentBrightness
                                    }
                                }

                                if (verticalLocked && dy != 0f) {
                                    if (isLeftSide) {
                                        gestureIsBrightness = true
                                        val delta = -dy / (size.height.coerceAtLeast(1) * 0.65f)
                                        brightnessAccumulator = (brightnessAccumulator + delta).coerceIn(0.05f, 1.0f)
                                        currentBrightness = brightnessAccumulator
                                        activity?.window?.let { win ->
                                            val attrs = win.attributes
                                            attrs.screenBrightness = brightnessAccumulator
                                            win.attributes = attrs
                                        }
                                        gestureHudFraction = brightnessAccumulator
                                        gestureHudLabel = "${(brightnessAccumulator * 100).roundToInt()}%"
                                    } else {
                                        gestureIsBrightness = false
                                        val step = computeNextVolumeStep(
                                            currentAccumulator = volumeAccumulator,
                                            dragDeltaPx = dy,
                                            containerHeightPx = size.height.toFloat(),
                                            maxVolume = maxVol
                                        )
                                        volumeAccumulator = step.nextAccumulator
                                        if (step.streamVolume != lastAppliedVol) {
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, step.streamVolume, 0)
                                            lastAppliedVol = step.streamVolume
                                        }
                                        gestureHudFraction = step.displayFraction
                                        gestureHudLabel = "${(step.displayFraction * 100).roundToInt()}%"
                                    }
                                    change.consume()
                                }
                            }
                        } finally {
                            if (verticalLocked) {
                                isGestureDragging = false
                            }
                        }
                    }
                }
                .pointerInput(isInPipMode, playlistItems.size, currentIndex, isDraggingTimeline) {
                    if (isInPipMode || playlistItems.size <= 1 || isDraggingTimeline) return@pointerInput
                    val touchSlop = viewConfiguration.touchSlop
                    val commitThresholdPx = with(density) { 88.dp.toPx() }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val pointerId = down.id
                        var totalDx = 0f
                        var totalDy = 0f
                        var horizontalLocked = false

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } >= 2 ||
                                    videoZoomScale > 1.02f ||
                                    isGestureDragging ||
                                    speedGestureMachine.shouldBlockOtherGestures
                                ) {
                                    break
                                }
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) break
                                if (change.isConsumed) break

                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                totalDx += dx
                                totalDy += dy

                                if (!horizontalLocked) {
                                    // Yield immediately if vertical drag dominates (brightness / volume)
                                    if (abs(totalDy) > touchSlop && abs(totalDy) >= abs(totalDx) * 0.9f) {
                                        break
                                    }
                                    if (abs(totalDx) > touchSlop * 1.35f && abs(totalDx) > abs(totalDy) * 1.45f) {
                                        horizontalLocked = true
                                        isHorizontalSwiping = true
                                    }
                                }

                                if (horizontalLocked) {
                                    val canGoNext = currentIndex < playlistItems.lastIndex
                                    val canGoPrev = currentIndex > 0
                                    val visualDx = when {
                                        totalDx < 0f && !canGoNext -> totalDx * 0.20f
                                        totalDx > 0f && !canGoPrev -> totalDx * 0.20f
                                        else -> totalDx * 0.55f
                                    }
                                    scope.launch { swipeOffsetX.snapTo(visualDx.coerceIn(-280f, 280f)) }
                                    change.consume()
                                }
                            }
                        } finally {
                            if (horizontalLocked) {
                                isHorizontalSwiping = false
                                val targetIdx = resolveHorizontalVideoSwipeTarget(
                                    totalDxPx = totalDx,
                                    thresholdPx = commitThresholdPx,
                                    currentIndex = currentIndex,
                                    playlistSize = playlistItems.size
                                )
                                if (targetIdx != null) {
                                    switchVideoAt(targetIdx)
                                } else {
                                    scope.launch {
                                        swipeOffsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = if (animationsEnabled) {
                                                tween(200, easing = SlydeEasing.EmphasizedDecelerate)
                                            } else tween(0)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                .pointerInput(isInPipMode, isDraggingTimeline) {
                    if (isInPipMode || isDraggingTimeline) return@pointerInput
                    val touchSlop = viewConfiguration.touchSlop
                    val longPressMs = 260L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (videoZoomScale > 1.01f || isGestureDragging || isHorizontalSwiping) {
                            return@awaitEachGesture
                        }
                        val pointerId = down.id.value
                        val startX = down.position.x
                        val startY = down.position.y
                        speedGestureMachine.onPointerDown(pointerId, startX, startY)
                        speedGestureState = speedGestureMachine.state

                        var movedBeforeHold = false
                        // Independent timer coroutine ensures 2x activates IMMEDIATELY on long-press
                        // even when the user's finger does not move a single pixel.
                        val holdTimerJob: Job? = if (speedGestureMachine.state == SpeedGestureState.IDLE) {
                            scope.launch {
                                delay(longPressMs)
                                if (!movedBeforeHold &&
                                    videoZoomScale <= 1.01f &&
                                    !isGestureDragging &&
                                    !isHorizontalSwiping &&
                                    !isDraggingTimeline
                                ) {
                                    applySpeedGestureEffect(
                                        speedGestureMachine.onLongPressRecognized(pointerId)
                                    )
                                }
                            }
                        } else {
                            null
                        }

                        var pointerReleasedNormally = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 || videoZoomScale > 1.01f || isGestureDragging || isHorizontalSwiping) {
                                    holdTimerJob?.cancel()
                                    applySpeedGestureEffect(speedGestureMachine.onCancel(forceUnlockIfLocked = false))
                                    break
                                }
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    pointerReleasedNormally = true
                                    break
                                }

                                val dx = change.position.x - startX
                                val dy = change.position.y - startY

                                if (speedGestureMachine.state == SpeedGestureState.IDLE) {
                                    if (abs(dx) > touchSlop * 1.4f || abs(dy) > touchSlop * 1.4f) {
                                        movedBeforeHold = true
                                        holdTimerJob?.cancel()
                                        // Not locked and moved before hold -> yield to normal tap/scroll/volume/swipe
                                        break
                                    }
                                } else {
                                    val effect = speedGestureMachine.onPointerMove(
                                        pointerId = pointerId,
                                        x = change.position.x,
                                        y = change.position.y
                                    )
                                    if (effect !is SpeedGestureEffect.None) {
                                        applySpeedGestureEffect(effect)
                                    } else {
                                        speedGestureState = speedGestureMachine.state
                                    }
                                    // Consume events once 2x / lock / unlock interaction owns the gesture
                                    if (speedGestureMachine.shouldBlockOtherGestures) {
                                        change.consume()
                                    }
                                }
                            }
                        } finally {
                            holdTimerJob?.cancel()
                            if (pointerReleasedNormally) {
                                applySpeedGestureEffect(speedGestureMachine.onPointerUp(pointerId))
                            } else {
                                applySpeedGestureEffect(speedGestureMachine.onCancel(forceUnlockIfLocked = false))
                            }
                        }
                    }
                }
        )

        val playerMotion = LocalSlydeMotion.current
        // 2x Playback Indicator Pill (reflects exact state machine state; tappable when locked)
        AnimatedVisibility(
            visible = (speedGestureState == SpeedGestureState.HOLDING_2X ||
                speedGestureState == SpeedGestureState.LOCKED_2X ||
                speedGestureState == SpeedGestureState.UNLOCKING ||
                is2xTemporaryActive || is2xLockedActive) && !isInPipMode,
            enter = if (playerMotion.effectiveAnimationsEnabled) {
                fadeIn(tween(playerMotion.scaledDuration(140), easing = SlydeEasing.EmphasizedDecelerate)) +
                    scaleIn(animationSpec = playerMotion.buttonSpring(), initialScale = 0.92f)
            } else EnterTransition.None,
            exit = if (playerMotion.effectiveAnimationsEnabled) {
                fadeOut(tween(playerMotion.scaledDuration(115), easing = SlydeEasing.EmphasizedAccelerate)) +
                    scaleOut(tween(playerMotion.scaledDuration(115)), targetScale = 0.92f)
            } else ExitTransition.None,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp)
                .testTag("player_2x_status_pill")
        ) {
            val isLockedNow = speedGestureState == SpeedGestureState.LOCKED_2X || is2xLockedActive
            val isUnlockingNow = speedGestureState == SpeedGestureState.UNLOCKING
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.80f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isUnlockingNow) {
                        Color.White.copy(alpha = 0.48f)
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = if (isLockedNow) 0.82f else 0.58f)
                    }
                ),
                modifier = if (isLockedNow) {
                    Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { unlock2x() }
                } else {
                    Modifier
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = when {
                            isUnlockingNow -> Icons.Rounded.LockOpen
                            isLockedNow -> Icons.Rounded.Lock
                            else -> Icons.Outlined.Speed
                        },
                        contentDescription = null,
                        tint = if (isUnlockingNow) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = when {
                            isUnlockingNow -> "Release to restore normal speed"
                            isLockedNow -> "2.0x Locked • Swipe up or tap"
                            else -> "2.0x Speed • Slide down to lock"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // External Synced Subtitle Overlay
        if (activeExternalSubtitle != null && errorMessage == null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = if (showControls && !isInPipMode) 156.dp else 36.dp)
            ) {
                Text(
                    text = activeExternalSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Temporary Volume / Brightness Indicator Pill
        AnimatedVisibility(
            visible = gestureHudLabel != null && !isInPipMode,
            enter = if (playerMotion.effectiveAnimationsEnabled) {
                fadeIn(tween(playerMotion.scaledDuration(130), easing = SlydeEasing.EmphasizedDecelerate)) +
                    scaleIn(animationSpec = playerMotion.buttonSpring(), initialScale = 0.92f)
            } else EnterTransition.None,
            exit = if (playerMotion.effectiveAnimationsEnabled) {
                fadeOut(tween(playerMotion.scaledDuration(120), easing = SlydeEasing.EmphasizedAccelerate)) +
                    scaleOut(tween(playerMotion.scaledDuration(120)), targetScale = 0.94f)
            } else ExitTransition.None,
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Black.copy(alpha = 0.78f),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier.testTag("video_gesture_hud")
            ) {
                Column(
                    modifier = Modifier
                        .width(148.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val hudIcon = when {
                            gestureIsBrightness -> Icons.Rounded.BrightnessHigh
                            gestureHudFraction <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
                            gestureHudFraction < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                            else -> Icons.AutoMirrored.Rounded.VolumeUp
                        }
                        Icon(
                            imageVector = hudIcon,
                            contentDescription = if (gestureIsBrightness) "Brightness" else "Volume",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = gestureHudLabel.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                    }
                    LinearProgressIndicator(
                        progress = { gestureHudFraction.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }
            }
        }

        // Error overlay (never crashes on unsupported/corrupt files)
        errorMessage?.let { err ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f))
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = "Unsupported format",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "Unable to Play Format",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = exitPlayer) {
                            Text("Go Back", color = Color.White)
                        }
                        Button(onClick = { onOpenExternal(item) }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Externally")
                        }
                    }
                    if (showExternalActions) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            onOpenInSlyde?.let { action ->
                                PlayerPillAction(
                                    icon = Icons.Outlined.OpenInBrowser,
                                    label = "Open in SLYDE",
                                    testTag = "incoming_open_in_sylde",
                                    onClick = action
                                )
                            }
                            onSaveExternal?.let { action ->
                                PlayerPillAction(
                                    icon = Icons.Rounded.Download,
                                    label = "Save",
                                    enabled = !isActionBusy,
                                    testTag = "incoming_save_button",
                                    onClick = action
                                )
                            }
                            onAddToVault?.let { action ->
                                PlayerPillAction(
                                    icon = Icons.Outlined.Lock,
                                    label = "Vault",
                                    enabled = !isActionBusy,
                                    testTag = "incoming_vault_button",
                                    onClick = action
                                )
                            }
                            onShareExternal?.let { action ->
                                PlayerPillAction(
                                    icon = Icons.Outlined.Share,
                                    label = "Share",
                                    testTag = "incoming_share_button",
                                    onClick = action
                                )
                            }
                        }
                    }
                }
            }
        }

        // Player Controls Overlay (auto-fades smoothly after 3 seconds of inactivity)
        AnimatedVisibility(
            visible = showControls && errorMessage == null && !isInPipMode,
            enter = if (playerMotion.effectiveAnimationsEnabled) {
                fadeIn(tween(playerMotion.scaledDuration(190), easing = SlydeEasing.EmphasizedDecelerate))
            } else EnterTransition.None,
            exit = if (playerMotion.effectiveAnimationsEnabled) {
                fadeOut(tween(playerMotion.scaledDuration(220), easing = SlydeEasing.EmphasizedAccelerate))
            } else ExitTransition.None,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (isAnimatingClose) 0f else transChromeAlpha }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Floating Top Pill
                LiquidGlassMediaPanel(
                    liquidGlassEnabled = liquidGlassEnabled,
                    backdrop = videoBackdrop,
                    shape = RoundedCornerShape(24.dp),
                    cornerRadius = 24.dp,
                    normalColor = Color.Black.copy(alpha = 0.58f),
                    normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    normalShadowElevation = 0.dp,
                    glassShadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassLensIconButton(
                            onClick = exitPlayer,
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = videoBackdrop
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    if (item.extension.isNotEmpty()) append(item.extension.uppercase())
                                    val res = if (videoSizeWidth > 0 && videoSizeHeight > 0) {
                                        "${videoSizeWidth}×${videoSizeHeight}"
                                    } else item.resolutionLabel
                                    if (res.isNotEmpty()) append(" • $res")
                                    if (playlistItems.size > 1) append(" • ${currentIndex + 1}/${playlistItems.size}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (showBrowseButton) {
                            LiquidGlassLensIconButton(
                                onClick = {
                                    bumpControlsTimer()
                                    onPickAnotherFile()
                                },
                                liquidGlassEnabled = liquidGlassEnabled,
                                backdrop = videoBackdrop,
                                modifier = Modifier.testTag("video_browse_file_button")
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = "Open another file", tint = Color.White)
                            }
                        }
                        if (supportsPip) {
                            LiquidGlassLensIconButton(
                                onClick = {
                                    bumpControlsTimer()
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                                        val w = videoSizeWidth.takeIf { it > 0 } ?: 16
                                        val h = videoSizeHeight.takeIf { it > 0 } ?: 9
                                        val params = PictureInPictureParams.Builder()
                                            .setAspectRatio(Rational(w, h))
                                            .build()
                                        runCatching {
                                            activity.enterPictureInPictureMode(params)
                                            isInPipMode = true
                                        }
                                    }
                                },
                                liquidGlassEnabled = liquidGlassEnabled,
                                backdrop = videoBackdrop,
                                modifier = Modifier.testTag("video_pip_button")
                            ) {
                                Icon(Icons.Outlined.PictureInPictureAlt, contentDescription = "Picture in Picture", tint = Color.White)
                            }
                        }
                        LiquidGlassLensIconButton(
                            onClick = {
                                bumpControlsTimer()
                                val extras = buildMap {
                                    val vFmt = exoPlayer.videoFormat
                                    if (vFmt != null) {
                                        vFmt.sampleMimeType?.let { put("Video codec", it) }
                                        if (vFmt.frameRate > 0) put("Frame rate", "${vFmt.frameRate.toInt()} fps")
                                        if (vFmt.bitrate > 0) put("Video bitrate", "${vFmt.bitrate / 1000} kbps")
                                        if (vFmt.width > 0) put("Decoded resolution", "${vFmt.width}×${vFmt.height}")
                                    }
                                    exoPlayer.audioFormat?.let { aFmt ->
                                        aFmt.sampleMimeType?.let { put("Audio codec", it) }
                                        if (aFmt.sampleRate > 0) put("Sample rate", "${aFmt.sampleRate} Hz")
                                        if (aFmt.channelCount > 0) put("Audio channels", "${aFmt.channelCount}")
                                    }
                                }
                                onShowInfo(item, extras)
                            },
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = videoBackdrop
                        ) {
                            Icon(Icons.Outlined.Info, contentDescription = "Video metadata", tint = Color.White)
                        }
                    }
                }

                // Center Play/Pause/Seek + Next/Prev (symmetric, equal spacing, clean circular geometry)
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 420.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (playlistItems.size > 1) {
                        LiquidGlassCircularControlButton(
                            onClick = { if (hasPrev) switchVideoAt(currentIndex - 1) },
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = videoBackdrop,
                            size = 48.dp,
                            normalColor = Color.Black.copy(alpha = 0.52f),
                            normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            enabled = hasPrev,
                            contentDescription = "Previous video"
                        ) {
                            Icon(
                                Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous video",
                                tint = if (hasPrev) Color.White else Color.White.copy(alpha = 0.35f)
                            )
                        }
                    }
                    LiquidGlassCircularControlButton(
                        onClick = {
                            bumpControlsTimer()
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        },
                        liquidGlassEnabled = liquidGlassEnabled,
                        backdrop = videoBackdrop,
                        size = 54.dp,
                        normalColor = Color.Black.copy(alpha = 0.52f),
                        normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        contentDescription = "Back 10 seconds"
                    ) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    LiquidGlassCircularControlButton(
                        onClick = {
                            bumpControlsTimer()
                            if (hasEnded) {
                                replayFromStart()
                            } else if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                exoPlayer.play()
                            }
                        },
                        liquidGlassEnabled = liquidGlassEnabled,
                        backdrop = videoBackdrop,
                        size = 66.dp,
                        normalColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                        normalBorder = null,
                        isPrimary = true,
                        modifier = Modifier.testTag(if (hasEnded) "video_replay_button" else "video_play_pause_button"),
                        contentDescription = when {
                            hasEnded -> "Replay video"
                            isPlaying -> "Pause"
                            else -> "Play"
                        }
                    ) {
                        Icon(
                            imageVector = when {
                                hasEnded -> Icons.Rounded.Replay
                                isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = when {
                                hasEnded -> "Replay video"
                                isPlaying -> "Pause"
                                else -> "Play"
                            },
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    LiquidGlassCircularControlButton(
                        onClick = {
                            bumpControlsTimer()
                            val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        },
                        liquidGlassEnabled = liquidGlassEnabled,
                        backdrop = videoBackdrop,
                        size = 54.dp,
                        normalColor = Color.Black.copy(alpha = 0.52f),
                        normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        contentDescription = "Forward 10 seconds"
                    ) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    if (playlistItems.size > 1) {
                        LiquidGlassCircularControlButton(
                            onClick = { if (hasNext) switchVideoAt(currentIndex + 1) },
                            liquidGlassEnabled = liquidGlassEnabled,
                            backdrop = videoBackdrop,
                            size = 48.dp,
                            normalColor = Color.Black.copy(alpha = 0.52f),
                            normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            enabled = hasNext,
                            contentDescription = "Next video"
                        ) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "Next video",
                                tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.35f)
                            )
                        }
                    }
                }

                // Bottom Floating Controls Panel
                LiquidGlassMediaPanel(
                    liquidGlassEnabled = liquidGlassEnabled,
                    backdrop = videoBackdrop,
                    shape = RoundedCornerShape(24.dp),
                    cornerRadius = 24.dp,
                    normalColor = Color.Black.copy(alpha = 0.62f),
                    normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    normalShadowElevation = 0.dp,
                    glassShadowElevation = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val currentDisplayPos = if (isDraggingTimeline) dragPreviewPositionMs else positionMs
                        val safeDurF = durationMs.toFloat().coerceAtLeast(1f)
                        SyldeMediaSlider(
                            value = (currentDisplayPos.toFloat() / safeDurF).coerceIn(0f, 1f),
                            onValueChange = { frac ->
                                isDraggingTimeline = true
                                bumpControlsTimer()
                                dragPreviewPositionMs = (frac * safeDurF).toLong().coerceIn(0L, durationMs)
                            },
                            onValueChangeFinished = {
                                isDraggingTimeline = false
                                exoPlayer.seekTo(dragPreviewPositionMs)
                                positionMs = dragPreviewPositionMs
                                bumpControlsTimer()
                            },
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                            thumbColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("video_timeline_slider")
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = FileFormatUtils.formatDuration(currentDisplayPos),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                            Text(
                                text = FileFormatUtils.formatDuration(durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val speedLabel = if (playbackSpeed % 1f == 0f) "${playbackSpeed.toInt()}.0x" else "${playbackSpeed}x"
                            PlayerPillAction(Icons.Outlined.Speed, speedLabel, liquidGlassEnabled = liquidGlassEnabled, testTag = "video_speed_button") {
                                bumpControlsTimer()
                                if (is2xLockedActive) {
                                    unlock2x()
                                }
                                showSpeedDialog = true
                            }
                            PlayerPillAction(
                                icon = when (replayMode) {
                                    VideoReplayMode.PLAY_ONCE -> Icons.Rounded.PlayArrow
                                    VideoReplayMode.REPLAY -> Icons.Rounded.Replay
                                    VideoReplayMode.CONTINUOUS_LOOP -> Icons.Rounded.RepeatOne
                                },
                                label = replayMode.label,
                                liquidGlassEnabled = liquidGlassEnabled,
                                isActive = replayMode != VideoReplayMode.PLAY_ONCE,
                                testTag = "video_replay_mode_button"
                            ) {
                                bumpControlsTimer()
                                replayMode = replayMode.next()
                            }
                            PlayerPillAction(
                                icon = if (replayMode.isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                label = if (replayMode.isLooping) "Loop On" else "Loop",
                                liquidGlassEnabled = liquidGlassEnabled,
                                isActive = replayMode.isLooping,
                                testTag = "video_loop_button"
                            ) {
                                bumpControlsTimer()
                                replayMode = if (replayMode.isLooping) VideoReplayMode.PLAY_ONCE else VideoReplayMode.CONTINUOUS_LOOP
                            }
                            PlayerPillAction(Icons.Outlined.AspectRatio, aspectMode.label, liquidGlassEnabled = liquidGlassEnabled, testTag = "video_aspect_button") {
                                bumpControlsTimer()
                                val modes = VideoAspectMode.entries
                                aspectMode = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
                                videoZoomScale = 1f
                                videoPanX = 0f
                                videoPanY = 0f
                            }
                            PlayerPillAction(Icons.Outlined.Audiotrack, "Audio", liquidGlassEnabled = liquidGlassEnabled) {
                                bumpControlsTimer()
                                showAudioTrackDialog = true
                            }
                            PlayerPillAction(Icons.Outlined.ClosedCaption, "Subs", liquidGlassEnabled = liquidGlassEnabled) {
                                bumpControlsTimer()
                                showSubtitleDialog = true
                            }
                            PlayerPillAction(
                                icon = Icons.Outlined.Headphones,
                                label = if (allowBackgroundAudio) "BG On" else "BG Off",
                                liquidGlassEnabled = liquidGlassEnabled,
                                isActive = allowBackgroundAudio
                            ) {
                                bumpControlsTimer()
                                allowBackgroundAudio = !allowBackgroundAudio
                            }
                            PlayerPillAction(
                                icon = Icons.Outlined.ScreenRotation,
                                label = if (isLandscape) "Portrait" else "Landscape",
                                liquidGlassEnabled = liquidGlassEnabled,
                                isActive = isLandscape
                            ) {
                                bumpControlsTimer()
                                isLandscape = !isLandscape
                                userRequestedLandscape = isLandscape
                                isFullscreen = isLandscape
                            }
                            PlayerPillAction(
                                icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                label = if (isFullscreen) "Exit Full" else "Fullscreen",
                                liquidGlassEnabled = liquidGlassEnabled,
                                isActive = isFullscreen
                            ) {
                                bumpControlsTimer()
                                isFullscreen = !isFullscreen
                            }
                        }
                        if (!codecWarning.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = codecWarning,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFB74D),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (showExternalActions) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                onOpenInSlyde?.let { action ->
                                    PlayerPillAction(
                                        icon = Icons.Outlined.OpenInBrowser,
                                        label = "Open in SLYDE",
                                        liquidGlassEnabled = liquidGlassEnabled,
                                        testTag = "incoming_open_in_sylde",
                                        onClick = action
                                    )
                                }
                                onSaveExternal?.let { action ->
                                    PlayerPillAction(
                                        icon = Icons.Rounded.Download,
                                        label = "Save",
                                        liquidGlassEnabled = liquidGlassEnabled,
                                        enabled = !isActionBusy,
                                        testTag = "incoming_save_button",
                                        onClick = action
                                    )
                                }
                                onAddToVault?.let { action ->
                                    PlayerPillAction(
                                        icon = Icons.Outlined.Lock,
                                        label = "Vault",
                                        liquidGlassEnabled = liquidGlassEnabled,
                                        enabled = !isActionBusy,
                                        testTag = "incoming_vault_button",
                                        onClick = action
                                    )
                                }
                                onShareExternal?.let { action ->
                                    PlayerPillAction(
                                        icon = Icons.Outlined.Share,
                                        label = "Share",
                                        liquidGlassEnabled = liquidGlassEnabled,
                                        testTag = "incoming_share_button",
                                        onClick = action
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeedDialog) {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f, 4.0f)
        SlydeAlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text("Playback Speed (0.25x – 4x)") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    speeds.forEach { speed ->
                        val selected = speed == playbackSpeed
                        val label = if (speed % 1f == 0f) "${speed.toInt()}.0x" else "${speed}x"
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    applySpeedGestureEffect(speedGestureMachine.onCancel(forceUnlockIfLocked = true))
                                    speedBefore2x = speed
                                    playbackSpeed = speed
                                    exoPlayer.playbackParameters = PlaybackParameters(speed)
                                    showSpeedDialog = false
                                }
                                .testTag("player_speed_option_$speed")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    if (speed == 1.0f) {
                                        Text(
                                            "Normal",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSpeedDialog = false }) { Text("Close") } }
        )
    }

    if (showAudioTrackDialog) {
        val audioGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        SlydeAlertDialog(
            onDismissRequest = { showAudioTrackDialog = false },
            title = { Text("Audio Track") },
            text = {
                if (audioGroups.isEmpty()) {
                    Text("Only the default audio track is available.")
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        audioGroups.forEachIndexed { gIdx, group ->
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                val label = fmt.label ?: fmt.language?.uppercase() ?: "Track ${gIdx + 1}.${tIdx + 1}"
                                val isSelected = group.isTrackSelected(tIdx)
                                val details = buildString {
                                    if (fmt.sampleRate > 0) append("${fmt.sampleRate / 1000} kHz • ")
                                    if (fmt.channelCount > 0) append("${fmt.channelCount} ch • ")
                                    if (fmt.bitrate > 0) append("${fmt.bitrate / 1000} kbps • ")
                                    append(fmt.codecs ?: fmt.sampleMimeType ?: "")
                                }.trimEnd(' ', '•')

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            val currentPos = exoPlayer.currentPosition
                                            val currentSpeed = exoPlayer.playbackParameters.speed
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, tIdx))
                                                .build()
                                            exoPlayer.seekTo(currentPos)
                                            exoPlayer.setPlaybackSpeed(currentSpeed)
                                            showAudioTrackDialog = false
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp, horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (details.isNotBlank()) {
                                                Text(
                                                    text = details,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier.widthIn(min = 64.dp),
                                            contentAlignment = Alignment.CenterEnd
                                        ) {
                                            if (isSelected) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                                ) {
                                                    Text(
                                                        text = "Active",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAudioTrackDialog = false }) { Text("Close") } }
        )
    }

    if (showSubtitleDialog) {
        val textGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        SlydeAlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            title = { Text("Subtitles & Sync") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val isSubOff = externalSubEnabled || textGroups.all { group -> (0 until group.length).all { !group.isTrackSelected(it) } }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSubOff) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                externalSubEnabled = false
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                                showSubtitleDialog = false
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Off",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSubOff) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSubOff) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier.widthIn(min = 64.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                if (isSubOff) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = "Active",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    textGroups.forEachIndexed { gIdx, group ->
                        for (tIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(tIdx)
                            val label = fmt.label ?: fmt.language?.uppercase() ?: "Embedded Subtitle ${gIdx + 1}"
                            val isSelected = group.isTrackSelected(tIdx) && !externalSubEnabled
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        externalSubEnabled = false
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, tIdx))
                                            .build()
                                        showSubtitleDialog = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 12.dp)
                                    )
                                    Box(
                                        modifier = Modifier.widthIn(min = 64.dp),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        if (isSelected) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                            ) {
                                                Text(
                                                    text = "Active",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (externalSubtitleCues.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(externalSubtitleName ?: "External Subtitles", style = MaterialTheme.typography.titleSmall)
                                Text("${externalSubtitleCues.size} cues loaded", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LiquidGlassSquashToggle(checked = externalSubEnabled, onCheckedChange = { externalSubEnabled = it })
                        }
                        Text(
                            text = "Subtitle sync offset: ${if (subtitleOffsetMs >= 0) "+" else ""}${subtitleOffsetMs / 1000.0}s",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        SyldeMediaSlider(
                            value = subtitleOffsetMs.toFloat(),
                            onValueChange = { subtitleOffsetMs = (it / 250f).toLong() * 250L },
                            valueRange = -10_000f..10_000f,
                            inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { subtitleOffsetMs = (subtitleOffsetMs - 500L).coerceAtLeast(-10_000L) }) {
                                Text("-0.5s")
                            }
                            TextButton(onClick = { subtitleOffsetMs = 0L }) {
                                Text("Reset")
                            }
                            TextButton(onClick = { subtitleOffsetMs = (subtitleOffsetMs + 500L).coerceAtMost(10_000L) }) {
                                Text("+0.5s")
                            }
                        }
                    }

                    TextButton(onClick = {
                        showSubtitleDialog = false
                        subtitlePicker.launch(arrayOf("text/vtt", "application/x-subrip", "application/octet-stream", "*/*"))
                    }) {
                        Text("Load external .srt / .vtt file")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSubtitleDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun PlayerPillAction(
    icon: ImageVector,
    label: String,
    liquidGlassEnabled: Boolean = false,
    enabled: Boolean = true,
    isActive: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit
) {
    LiquidGlassPillActionChip(
        icon = icon,
        label = label,
        liquidGlassEnabled = liquidGlassEnabled,
        enabled = enabled,
        isActive = isActive,
        testTag = testTag,
        onClick = onClick
    )
}
