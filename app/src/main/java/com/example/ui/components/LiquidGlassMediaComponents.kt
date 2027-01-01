package com.example.ui.components

import android.os.Build
import android.util.Log
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt

private const val MEDIA_LIQUID_GLASS_LOG_TAG = "LiquidGlass"

// Shared dark optical glass body colors tuned to match SLYDE's master Liquid Glass navigation bar
// over full-bleed photo/video media while preserving crisp text and icon legibility.
private val MediaGlassTintLiveBlur = Color(0x36080B12)
private val MediaGlassTintFallbackTop = Color(0x52121926)
private val MediaGlassTintFallbackBottom = Color(0x620A0E16)
private val MediaGlassCircleTintLiveBlur = Color(0x300A0E16)
private val MediaGlassCircleTintFallback = Color(0x540F1622)

/**
 * Per-screen shared pool of compiled AGSL shaders and RenderEffect blur handles reused across
 * Photo Viewer and Video Player toolbars, center controls, and individual lens buttons so we
 * NEVER compile a separate RuntimeShader per button.
 */
@Stable
internal class LiquidGlassShaderPool(
    val enabled: Boolean,
    val baseTier: LiquidGlassRenderTier,
    val supportsLiveBackdrop: Boolean,
    val useAgsl: Boolean,
    val panelBlurHandle: BackdropBlurHandle?,
    val lensBlurHandle: BackdropBlurHandle?,
    val perimeterShader: OpticalShaderHandle?,
    val discLensShader: OpticalShaderHandle?,
    val panelFallbackEffect: ComposeRenderEffect?,
    val lensFallbackEffect: ComposeRenderEffect?
)

@Composable
internal fun rememberLiquidGlassShaderPool(
    enabled: Boolean,
    panelBlurAgslDp: Dp? = null,
    panelBlurFallbackDp: Dp? = null,
    lensBlurAgslDp: Dp? = null,
    lensBlurFallbackDp: Dp? = null
): LiquidGlassShaderPool {
    val density = LocalDensity.current
    val intensityProfile = resolveGlassIntensityProfile(
        com.example.ui.theme.LocalGlassTokens.current.glassIntensity
    )
    val effectivePanelAgsl = panelBlurAgslDp ?: intensityProfile.agslCapsuleBlurDp.dp
    val effectivePanelFallback = panelBlurFallbackDp ?: intensityProfile.fallbackBlurDp.dp
    val effectiveLensAgsl = lensBlurAgslDp ?: intensityProfile.agslDiscBlurDp.dp
    val effectiveLensFallback = lensBlurFallbackDp ?: 3.5.dp
    val baseTier = remember(enabled) {
        if (enabled) LiquidGlassCapabilities.detect(retryIfPreviouslyFailed = true).tier
        else LiquidGlassRenderTier.CANVAS_OPTICAL
    }
    val supportsLiveBackdrop = enabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        (baseTier == LiquidGlassRenderTier.AGSL_SHADER ||
            baseTier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR)
    val useAgsl = enabled &&
        supportsLiveBackdrop &&
        baseTier == LiquidGlassRenderTier.AGSL_SHADER &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val panelBlurPx = with(density) { (if (useAgsl) effectivePanelAgsl else effectivePanelFallback).toPx() }.safeFinite(0f)
    val lensBlurPx = with(density) { (if (useAgsl) effectiveLensAgsl else effectiveLensFallback).toPx() }.safeFinite(0f)

    return remember(enabled, baseTier, supportsLiveBackdrop, useAgsl, panelBlurPx, lensBlurPx) {
        if (!enabled || !supportsLiveBackdrop || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            LiquidGlassShaderPool(
                enabled = enabled,
                baseTier = baseTier,
                supportsLiveBackdrop = false,
                useAgsl = false,
                panelBlurHandle = null,
                lensBlurHandle = null,
                perimeterShader = null,
                discLensShader = null,
                panelFallbackEffect = null,
                lensFallbackEffect = null
            )
        } else {
            val panelBlur = LiquidGlassRenderEffectApi31.createBlur(panelBlurPx)
            val lensBlur = LiquidGlassRenderEffectApi31.createBlur(lensBlurPx)
            val perimShader = if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                LiquidGlassOpticalShaderApi33.compilePerimeterLensShader()
            } else {
                null
            }
            val discShader = if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                LiquidGlassOpticalShaderApi33.compileSelectionDiscShader()
            } else {
                null
            }
            val panelFallback = if (panelBlur != null) {
                LiquidGlassRenderEffectApi31.createVibranceBlurChain(panelBlur, 1.10f)
            } else {
                null
            }
            val lensFallback = if (lensBlur != null) {
                LiquidGlassRenderEffectApi31.createVibranceBlurChain(lensBlur, 1.14f)
            } else {
                null
            }
            LiquidGlassShaderPool(
                enabled = true,
                baseTier = baseTier,
                supportsLiveBackdrop = panelBlur != null,
                useAgsl = useAgsl && (perimShader != null || discShader != null),
                panelBlurHandle = panelBlur,
                lensBlurHandle = lensBlur,
                perimeterShader = perimShader,
                discLensShader = discShader,
                panelFallbackEffect = panelFallback,
                lensFallbackEffect = lensFallback
            )
        }
    }
}

/**
 * Lifecycle-safe backdrop recording state holder shared between a media screen's backdrop
 * recorder (photo pager or TextureView-backed video container) and its Liquid Glass controls.
 */
@Stable
internal class LiquidGlassMediaBackdrop(
    val layer: GraphicsLayer?,
    val state: BackdropLayerState,
    val shaderPool: LiquidGlassShaderPool
) {
    var originInRoot by mutableStateOf(Offset.Unspecified)
    val originProvider: () -> Offset = { originInRoot }
}

@Composable
internal fun rememberLiquidGlassMediaBackdrop(
    enabled: Boolean
): LiquidGlassMediaBackdrop {
    val shaderPool = rememberLiquidGlassShaderPool(enabled = enabled)
    val backdropLayer = if (enabled && shaderPool.supportsLiveBackdrop) {
        rememberGraphicsLayer()
    } else {
        null
    }
    val backdropState = remember { BackdropLayerState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, backdropState) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                backdropState.reset()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            backdropState.reset()
        }
    }

    return remember(backdropLayer, backdropState, shaderPool) {
        LiquidGlassMediaBackdrop(
            layer = backdropLayer,
            state = backdropState,
            shaderPool = shaderPool
        )
    }
}

/**
 * Records a media container (photo pager or TextureView video surface) into the shared
 * GraphicsLayer using the exact same guarded draw lifecycle as the root navigation backdrop.
 */
internal fun Modifier.recordLiquidGlassBackdrop(
    backdrop: LiquidGlassMediaBackdrop
): Modifier {
    val layer = backdrop.layer ?: return this
    val state = backdrop.state
    return composed {
        var loggedError by remember(layer) { mutableStateOf(false) }
        this
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                if (backdrop.originInRoot != pos) {
                    backdrop.originInRoot = pos
                }
            }
            .drawWithContent {
                val canRecord = !layer.isReleased &&
                    !state.isRecording &&
                    size.width >= 1f &&
                    size.height >= 1f &&
                    drawContext.canvas.nativeCanvas.isHardwareAccelerated
                if (!canRecord) {
                    state.isReady = false
                    drawContent()
                    return@drawWithContent
                }
                var recordedOk = false
                state.isRecording = true
                try {
                    val recW = size.width.roundToInt().coerceAtLeast(1)
                    val recH = size.height.roundToInt().coerceAtLeast(1)
                    layer.record(size = IntSize(recW, recH)) {
                        this@drawWithContent.drawContent()
                    }
                    recordedOk = true
                } catch (err: Throwable) {
                    state.isReady = false
                    if (!loggedError) {
                        loggedError = true
                        Log.w(MEDIA_LIQUID_GLASS_LOG_TAG, "Media backdrop record failed", err)
                    }
                } finally {
                    state.isRecording = false
                }
                if (recordedOk && !layer.isReleased) {
                    try {
                        drawLayer(layer)
                        state.isReady = layer.size.width > 0 && layer.size.height > 0
                    } catch (err: Throwable) {
                        state.isReady = false
                        if (!loggedError) {
                            loggedError = true
                            Log.w(MEDIA_LIQUID_GLASS_LOG_TAG, "Media backdrop drawLayer failed", err)
                        }
                        drawContent()
                    }
                } else {
                    drawContent()
                }
            }
    }
}

/**
 * Floating translucent optical Liquid Glass toolbar/panel surface for Photo Viewer and Video
 * Player. Reuses the screen's shared shader pool and falls back seamlessly to the exact original
 * lightweight Surface when Liquid Glass is OFF.
 */
@Composable
internal fun LiquidGlassMediaPanel(
    liquidGlassEnabled: Boolean,
    backdrop: LiquidGlassMediaBackdrop,
    shape: Shape,
    cornerRadius: Dp,
    normalColor: Color,
    normalBorder: BorderStroke,
    modifier: Modifier = Modifier,
    normalShadowElevation: Dp = 0.dp,
    glassShadowElevation: Dp = 12.dp,
    isCircularDroplet: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    if (!liquidGlassEnabled) {
        Surface(
            shape = shape,
            color = normalColor,
            border = normalBorder,
            shadowElevation = normalShadowElevation,
            modifier = modifier
        ) {
            Box(content = content)
        }
        return
    }

    val density = LocalDensity.current
    val pool = backdrop.shaderPool
    val backdropLayer = backdrop.layer
    val cornerRadiusPx = with(density) { cornerRadius.toPx() }.safeFinite(1f).coerceAtLeast(1f)
    val rimPx = with(density) { (if (isCircularDroplet) 11.dp else 13.dp).toPx() }.safeFinite(1f)
    val rimRefractionPx = with(density) { (if (isCircularDroplet) 4.8.dp else 6.0.dp).toPx() }.safeFinite(0f)
    val rimChromaPx = with(density) { 0.80.dp.toPx() }.safeFinite(0f)

    var surfaceSize by remember { mutableStateOf(IntSize.Zero) }
    var surfaceOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var hasSurfacePositioned by remember { mutableStateOf(false) }

    val hasLiveBackdrop = backdropLayer != null &&
        pool.supportsLiveBackdrop &&
        pool.panelBlurHandle != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useAgsl = hasLiveBackdrop &&
        pool.useAgsl &&
        pool.perimeterShader != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val composeRenderEffect = remember(
        pool,
        surfaceSize,
        cornerRadiusPx,
        rimPx,
        rimRefractionPx,
        rimChromaPx,
        hasLiveBackdrop,
        useAgsl
    ) {
        if (!hasLiveBackdrop || surfaceSize.width <= 0 || surfaceSize.height <= 0) {
            null
        } else if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val effectiveCornerPx = minOf(
                cornerRadiusPx,
                minOf(surfaceSize.width, surfaceSize.height) * 0.5f
            ).coerceAtLeast(1f)
            LiquidGlassOpticalShaderApi33.buildPerimeterLensEffect(
                blurHandle = pool.panelBlurHandle,
                shaderHandle = pool.perimeterShader,
                widthPx = surfaceSize.width,
                heightPx = surfaceSize.height,
                cornerRadiusPx = effectiveCornerPx,
                rimPx = rimPx,
                rimRefractionPx = rimRefractionPx,
                rimChromaPx = rimChromaPx,
                focusX = surfaceSize.width * 0.5f,
                focusMagStrength = 0.55f,
                rippleOriginX = surfaceSize.width * 0.5f,
                ripplePhase = 1f,
                rippleStrength = 0f,
                isDark = true
            ) ?: pool.panelFallbackEffect
        } else {
            pool.panelFallbackEffect
        }
    }

    val isUsingActiveAgsl = useAgsl && composeRenderEffect != null && composeRenderEffect !== pool.panelFallbackEffect
    val borderBrush = remember { liquidGlassBorderBrush(isDark = true, isAmoled = true) }
    val fallbackBodyBrush = remember {
        Brush.verticalGradient(
            colors = listOf(MediaGlassTintFallbackTop, MediaGlassTintFallbackBottom)
        )
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = glassShadowElevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.42f),
                spotColor = Color.Black.copy(alpha = 0.34f)
            )
            .clip(shape)
            .onSizeChanged { surfaceSize = it }
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                if (!hasSurfacePositioned) hasSurfacePositioned = true
                if (surfaceOriginInRoot != pos) surfaceOriginInRoot = pos
            }
    ) {
        // Layer 1: Live optically blurred + perimeter-refracted media backdrop (no opaque black fill
        // behind the blur so missing/transient frames never produce unexpected dark patches).
        if (hasLiveBackdrop && backdropLayer != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        renderEffect = composeRenderEffect
                        clip = true
                        this.shape = shape
                    }
                    .drawBehind {
                        if (!hasSurfacePositioned) return@drawBehind
                        val origin = backdrop.originProvider()
                        if (!origin.isSpecified) return@drawBehind
                        drawBackdropLayerSafely(
                            backdropLayer = backdropLayer,
                            backdropState = backdrop.state,
                            translateX = origin.x - surfaceOriginInRoot.x,
                            translateY = origin.y - surfaceOriginInRoot.y
                        )
                    }
            )
        }

        // Layer 2: Unified translucent optical body + single clean continuous Fresnel border
        Box(
            modifier = Modifier
                .matchParentSize()
                .let { base ->
                    if (hasLiveBackdrop) base.background(MediaGlassTintLiveBlur)
                    else base.background(fallbackBodyBrush)
                }
                .drawBehind {
                    val effectiveCorner = minOf(
                        cornerRadiusPx,
                        minOf(size.width, size.height) * 0.5f
                    ).coerceAtLeast(1f)
                    if (isUsingActiveAgsl) {
                        drawLiquidGlassFrontSpecularOverlay(
                            density = density,
                            cornerRadiusPx = effectiveCorner,
                            isDark = true,
                            rippleOriginX = size.width * 0.5f,
                            ripplePhase = 1f,
                            rippleStrength = 0f,
                            isCircularDroplet = isCircularDroplet
                        )
                    } else {
                        drawLiquidGlassPerimeterFallback(
                            density = density,
                            cornerRadiusPx = effectiveCorner,
                            isDark = true,
                            focusX = size.width * 0.5f,
                            focusMagStrength = 0.50f,
                            rippleOriginX = size.width * 0.5f,
                            ripplePhase = 1f,
                            rippleStrength = 0f,
                            isCircularDroplet = isCircularDroplet
                        )
                    }
                }
                .let { base ->
                    // Draw Compose outer hairline ONLY when AGSL is active; fallback already renders
                    // a single continuous luminous Fresnel outline at exact inset inside drawBehind.
                    if (isUsingActiveAgsl) {
                        base.border(width = 0.75.dp, brush = borderBrush, shape = shape)
                    } else {
                        base
                    }
                }
        )

        // Layer 3: Sharp undistorted toolbar content (icons, filenames, metadata, sliders)
        content()
    }
}

/**
 * Toolbar icon button with a subtle circular Liquid Glass optical lens effect on press or active
 * state. Inactive resting buttons stay completely clean and unobtrusive with zero glowing rings.
 * Falls back cleanly to a plain IconButton when Liquid Glass is OFF.
 */
@Composable
internal fun LiquidGlassLensIconButton(
    onClick: () -> Unit,
    liquidGlassEnabled: Boolean,
    backdrop: LiquidGlassMediaBackdrop,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isActive: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    lensSize: Dp = 40.dp,
    content: @Composable () -> Unit
) {
    if (!liquidGlassEnabled) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier
        ) {
            content()
        }
        return
    }

    val density = LocalDensity.current
    val animationsEnabled = LocalSlydeMotion.current.effectiveAnimationsEnabled
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pool = backdrop.shaderPool
    val backdropLayer = backdrop.layer
    val liquidAccent = remember(accentColor) { resolveLiquidAccent(accentColor, isDark = true) }

    val targetLensAlpha = when {
        !enabled -> 0f
        isPressed -> 1f
        isActive -> 0.55f
        else -> 0f
    }
    val lensAlpha by animateFloatAsState(
        targetValue = targetLensAlpha,
        animationSpec = if (animationsEnabled) {
            spring(dampingRatio = 0.80f, stiffness = 540f)
        } else {
            tween(0)
        },
        label = "media_lens_alpha"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 1.055f else 1f,
        animationSpec = if (animationsEnabled) {
            spring(dampingRatio = 0.72f, stiffness = 620f)
        } else {
            tween(0)
        },
        label = "media_lens_scale"
    )

    var lensBoxSize by remember { mutableStateOf(IntSize.Zero) }
    var lensOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var hasPositioned by remember { mutableStateOf(false) }

    val hasLiveBackdrop = backdropLayer != null &&
        pool.supportsLiveBackdrop &&
        pool.lensBlurHandle != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useAgsl = hasLiveBackdrop &&
        pool.useAgsl &&
        pool.discLensShader != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val rimPx = with(density) { 9.5.dp.toPx() }.safeFinite(1f)
    val edgeRefractPx = with(density) { 3.6.dp.toPx() }.safeFinite(0f)
    val chromaPx = with(density) { 0.65.dp.toPx() }.safeFinite(0f)

    val composeLensEffect = remember(
        pool,
        lensBoxSize,
        rimPx,
        edgeRefractPx,
        chromaPx,
        isPressed,
        isActive,
        liquidAccent,
        hasLiveBackdrop,
        useAgsl
    ) {
        if (!hasLiveBackdrop || lensBoxSize.width <= 0 || lensBoxSize.height <= 0) {
            null
        } else if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LiquidGlassOpticalShaderApi33.buildSelectionDiscLensEffect(
                blurHandle = pool.lensBlurHandle,
                shaderHandle = pool.discLensShader,
                widthPx = lensBoxSize.width,
                heightPx = lensBoxSize.height,
                rimPx = rimPx,
                edgeRefractPx = edgeRefractPx,
                chromaPx = chromaPx,
                motionSpeed = if (isPressed) 0.55f else 0f,
                motionDir = 0f,
                isDark = true,
                accentColor = liquidAccent
            ) ?: pool.lensFallbackEffect
        } else {
            pool.lensFallbackEffect
        }
    }

    val isUsingActiveAgsl = useAgsl && composeLensEffect != null && composeLensEffect !== pool.lensFallbackEffect

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        // Circular optical lens rendered only while pressed or active (zero idle overdraw)
        if (lensAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .size(lensSize)
                    .graphicsLayer {
                        alpha = lensAlpha
                        scaleX = pressScale
                        scaleY = pressScale
                        shape = CircleShape
                        clip = true
                    }
                    .onSizeChanged { lensBoxSize = it }
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInRoot()
                        if (!hasPositioned) hasPositioned = true
                        if (lensOriginInRoot != pos) lensOriginInRoot = pos
                    }
            ) {
                if (hasLiveBackdrop && backdropLayer != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                renderEffect = composeLensEffect
                                if (!isUsingActiveAgsl) {
                                    scaleX = 1.045f
                                    scaleY = 1.045f
                                }
                                shape = CircleShape
                                clip = true
                            }
                            .drawBehind {
                                drawRect(color = Color.Black.copy(alpha = 0.25f))
                                if (!hasPositioned) return@drawBehind
                                val origin = backdrop.originProvider()
                                if (!origin.isSpecified) return@drawBehind
                                drawBackdropLayerSafely(
                                    backdropLayer = backdropLayer,
                                    backdropState = backdrop.state,
                                    translateX = origin.x - lensOriginInRoot.x,
                                    translateY = origin.y - lensOriginInRoot.y
                                )
                            }
                    )
                }

                // Subtle translucent optical body (calm center, zero haziness)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            if (isUsingActiveAgsl) {
                                drawCircle(color = Color(0x28142030))
                            } else {
                                drawSelectionDiscBodyFallback(
                                    isDark = true,
                                    liquidAccent = liquidAccent,
                                    isDirectDragging = isPressed,
                                    hasLiveBlurBackdrop = hasLiveBackdrop
                                )
                            }
                        }
                )
            }
        }

        // Crisp, undistorted icon with subtle magnification through the lens on press
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.graphicsLayer {
                val iconScale = if (isPressed && enabled) 1.045f else 1f
                scaleX = iconScale
                scaleY = iconScale
            }
        ) {
            content()
        }

        // Front water-drop meniscus and broken curved Fresnel edge highlights (100% clear center)
        if (lensAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .size(lensSize)
                    .graphicsLayer {
                        alpha = lensAlpha
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .drawBehind {
                        drawSelectionDiscRimOverlay(
                            density = density,
                            isDark = true,
                            liquidAccent = liquidAccent,
                            lensRimAlpha = if (isPressed) 0.34f else 0.16f,
                            motionSpeed = if (isPressed) 0.45f else 0f,
                            useSubtleAgslReinforce = isUsingActiveAgsl
                        )
                    }
            )
        }
    }
}

/**
 * Circular Liquid Glass playback button used for Video Player center controls (Previous,
 * Rewind 10s, Play/Pause/Replay, Forward 10s, Next). Reuses the shared disc lens shader pool
 * and falls back cleanly to the exact original Surface + IconButton when Liquid Glass is OFF.
 */
@Composable
internal fun LiquidGlassCircularControlButton(
    onClick: () -> Unit,
    liquidGlassEnabled: Boolean,
    backdrop: LiquidGlassMediaBackdrop,
    size: Dp,
    normalColor: Color,
    normalBorder: BorderStroke?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimary: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    contentDescription: String? = null,
    content: @Composable () -> Unit
) {
    if (!liquidGlassEnabled) {
        Surface(
            shape = CircleShape,
            color = normalColor,
            border = normalBorder,
            modifier = modifier
                .size(size)
                .let {
                    if (contentDescription != null) {
                        it.semantics { this.contentDescription = contentDescription }
                    } else it
                }
        ) {
            IconButton(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.fillMaxSize()
            ) {
                content()
            }
        }
        return
    }

    val density = LocalDensity.current
    val animationsEnabled = LocalSlydeMotion.current.effectiveAnimationsEnabled
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pool = backdrop.shaderPool
    val backdropLayer = backdrop.layer
    val liquidAccent = remember(accentColor) { resolveLiquidAccent(accentColor, isDark = true) }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 1.055f else 1f,
        animationSpec = if (animationsEnabled) {
            spring(dampingRatio = 0.72f, stiffness = 580f)
        } else {
            tween(0)
        },
        label = "video_circle_lens_scale"
    )
    val pressFactor by animateFloatAsState(
        targetValue = if (isPressed && enabled) 1f else 0f,
        animationSpec = if (animationsEnabled) {
            spring(dampingRatio = 0.80f, stiffness = 540f)
        } else {
            tween(0)
        },
        label = "video_circle_lens_press"
    )

    var circleSize by remember { mutableStateOf(IntSize.Zero) }
    var circleOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var hasPositioned by remember { mutableStateOf(false) }

    val hasLiveBackdrop = backdropLayer != null &&
        pool.supportsLiveBackdrop &&
        pool.lensBlurHandle != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useAgsl = hasLiveBackdrop &&
        pool.useAgsl &&
        pool.discLensShader != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val rimPx = with(density) { (if (isPrimary) 13.dp else 11.dp).toPx() }.safeFinite(1f)
    val edgeRefractPx = with(density) { (if (isPrimary) 4.8.dp else 4.0.dp).toPx() }.safeFinite(0f)
    val chromaPx = with(density) { 0.75.dp.toPx() }.safeFinite(0f)

    val composeLensEffect = remember(
        pool,
        circleSize,
        rimPx,
        edgeRefractPx,
        chromaPx,
        isPressed,
        liquidAccent,
        hasLiveBackdrop,
        useAgsl
    ) {
        if (!hasLiveBackdrop || circleSize.width <= 0 || circleSize.height <= 0) {
            null
        } else if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LiquidGlassOpticalShaderApi33.buildSelectionDiscLensEffect(
                blurHandle = pool.lensBlurHandle,
                shaderHandle = pool.discLensShader,
                widthPx = circleSize.width,
                heightPx = circleSize.height,
                rimPx = rimPx,
                edgeRefractPx = edgeRefractPx,
                chromaPx = chromaPx,
                motionSpeed = if (isPressed) 0.6f else 0f,
                motionDir = 0f,
                isDark = true,
                accentColor = liquidAccent
            ) ?: pool.lensFallbackEffect
        } else {
            pool.lensFallbackEffect
        }
    }

    val isUsingActiveAgsl = useAgsl && composeLensEffect != null && composeLensEffect !== pool.lensFallbackEffect
    val borderBrush = remember { liquidGlassBorderBrush(isDark = true, isAmoled = true) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .shadow(
                elevation = if (isPrimary) 14.dp else 10.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = if (isPrimary) accentColor.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.38f)
            )
            .clip(CircleShape)
            .onSizeChanged { circleSize = it }
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                if (!hasPositioned) hasPositioned = true
                if (circleOriginInRoot != pos) circleOriginInRoot = pos
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .let {
                if (contentDescription != null) {
                    it.semantics { this.contentDescription = contentDescription }
                } else {
                    it
                }
            }
    ) {
        if (hasLiveBackdrop && backdropLayer != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = composeLensEffect
                        if (!isUsingActiveAgsl) {
                            scaleX = 1.045f
                            scaleY = 1.045f
                        }
                        shape = CircleShape
                        clip = true
                    }
                    .drawBehind {
                        drawRect(color = Color.Black.copy(alpha = 0.25f))
                        if (!hasPositioned) return@drawBehind
                        val origin = backdrop.originProvider()
                        if (!origin.isSpecified) return@drawBehind
                        drawBackdropLayerSafely(
                            backdropLayer = backdropLayer,
                            backdropState = backdrop.state,
                            translateX = origin.x - circleOriginInRoot.x,
                            translateY = origin.y - circleOriginInRoot.y
                        )
                    }
            )
        }

        // Translucent optical body: primary tint keeps Play/Pause instantly recognizable while
        // secondary controls use a single unified circular glass body matching the toolbars.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    if (isPrimary) {
                        drawCircle(color = accentColor.copy(alpha = if (hasLiveBackdrop) 0.76f else 0.90f))
                        drawCircle(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.20f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.14f)
                                )
                            )
                        )
                    } else if (hasLiveBackdrop) {
                        drawCircle(color = MediaGlassCircleTintLiveBlur)
                    } else {
                        drawCircle(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    MediaGlassTintFallbackTop,
                                    MediaGlassCircleTintFallback
                                )
                            )
                        )
                    }
                }
                .let { base ->
                    if (isPrimary || isUsingActiveAgsl) {
                        base.border(
                            width = 0.75.dp,
                            brush = if (isPrimary) {
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.42f),
                                        Color.White.copy(alpha = 0.10f),
                                        Color.White.copy(alpha = 0.20f)
                                    )
                                )
                            } else {
                                borderBrush
                            },
                            shape = CircleShape
                        )
                    } else {
                        // Single crisp circular rim handled cleanly by drawSelectionDiscRimOverlay below
                        base
                    }
                }
        )

        // Crisp icon centered over the glass disc with gentle press magnification
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.graphicsLayer {
                val iconScale = 1f + 0.045f * pressFactor
                scaleX = iconScale
                scaleY = iconScale
            }
        ) {
            content()
        }

        // Broken curved Fresnel meniscus rim overlay (clear center)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawSelectionDiscRimOverlay(
                        density = density,
                        isDark = true,
                        liquidAccent = if (isPrimary) Color.White else liquidAccent,
                        lensRimAlpha = 0.12f + 0.28f * pressFactor,
                        motionSpeed = pressFactor * 0.45f,
                        useSubtleAgslReinforce = isUsingActiveAgsl
                    )
                }
        )
    }
}

/**
 * Rounded pill action chip for Video Player bottom controls with subtle edge-refraction and
 * meniscus highlight when active or pressed under Liquid Glass, preserving the exact lightweight
 * layout when OFF.
 */
@Composable
internal fun LiquidGlassPillActionChip(
    icon: ImageVector,
    label: String,
    liquidGlassEnabled: Boolean,
    enabled: Boolean = true,
    isActive: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit
) {
    val contentColor = when {
        !enabled -> Color.White.copy(alpha = 0.42f)
        isActive -> MaterialTheme.colorScheme.primary
        else -> Color.White
    }

    if (!liquidGlassEnabled) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isActive && enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                .clickable(enabled = enabled, onClick = onClick)
                .let { if (testTag != null) it.testTag(testTag) else it }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(18.dp))
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = contentColor, maxLines = 1)
        }
        return
    }

    val density = LocalDensity.current
    val animationsEnabled = LocalSlydeMotion.current.effectiveAnimationsEnabled
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val cornerRadiusPx = with(density) { 12.dp.toPx() }.safeFinite(1f)
    val accent = MaterialTheme.colorScheme.primary

    val lensStrength by animateFloatAsState(
        targetValue = when {
            !enabled -> 0f
            isPressed -> 1f
            isActive -> 0.75f
            else -> 0f
        },
        animationSpec = if (animationsEnabled) {
            spring(dampingRatio = 0.78f, stiffness = 540f)
        } else {
            tween(0)
        },
        label = "video_pill_lens_strength"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 1.035f else 1f,
        animationSpec = if (animationsEnabled) {
            spring(dampingRatio = 0.76f, stiffness = 600f)
        } else {
            tween(0)
        },
        label = "video_pill_press_scale"
    )

    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(12.dp))
            .drawBehind {
                if (lensStrength > 0.01f) {
                    val corner = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                    val baseFill = if (isActive) {
                        accent.copy(alpha = 0.18f * lensStrength)
                    } else {
                        Color.White.copy(alpha = 0.11f * lensStrength)
                    }
                    drawRoundRect(color = baseFill, cornerRadius = corner)
                    drawLiquidGlassFrontSpecularOverlay(
                        density = density,
                        cornerRadiusPx = cornerRadiusPx,
                        isDark = true,
                        rippleOriginX = size.width * 0.5f,
                        ripplePhase = 1f,
                        rippleStrength = 0f,
                        isCircularDroplet = false
                    )
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .let { if (testTag != null) it.testTag(testTag) else it }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(18.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = contentColor, maxLines = 1)
    }
}

/**
 * Pure geometry helper computing exact slider track and thumb coordinates in pixels.
 * Guarantees:
 *  - Active fill starts at the track start edge and ends at the exact thumb center X.
 *  - Thumb stays strictly inside `[trackLeft, trackRight]` at 0%, 25%, 50%, 75%, and 100%.
 *  - Zero stray endpoint dots, zero gap overflow, and RTL coordinate inversion support.
 */
internal data class SyldeSliderGeometry(
    val trackLeftPx: Float,
    val trackRightPx: Float,
    val thumbCenterX: Float,
    val activeStartX: Float,
    val activeEndX: Float
)

internal fun computeSyldeSliderGeometry(
    fraction: Float,
    widthPx: Float,
    thumbRadiusPx: Float,
    isRtl: Boolean = false
): SyldeSliderGeometry {
    val safeW = widthPx.coerceAtLeast(1f)
    val safePad = thumbRadiusPx.coerceIn(0f, safeW * 0.5f)
    val left = safePad
    val right = (safeW - safePad).coerceAtLeast(left)
    val span = (right - left).coerceAtLeast(0f)
    val f = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
    val thumbX = if (isRtl) right - span * f else left + span * f
    val activeStart = if (isRtl) thumbX else left
    val activeEnd = if (isRtl) right else thumbX
    return SyldeSliderGeometry(
        trackLeftPx = left,
        trackRightPx = right,
        thumbCenterX = thumbX.coerceIn(left, right),
        activeStartX = activeStart.coerceIn(left, right),
        activeEndX = activeEnd.coerceIn(left, right)
    )
}

/**
 * Artifact-free Material 3 slider for SYLDE's media players (video timeline, audio timeline,
 * subtitle sync offset, and custom media sliders).
 *
 * Replaces Material 3 1.3+'s default `SliderDefaults.Track` which renders a stray blue stop
 * indicator dot at the far-right end of the inactive track and splits a gap around the thumb.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SyldeMediaSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    activeTrackColor: Color = MaterialTheme.colorScheme.primary,
    inactiveTrackColor: Color = Color.White.copy(alpha = 0.24f),
    thumbColor: Color = MaterialTheme.colorScheme.primary,
    trackHeight: Dp = 4.dp,
    thumbRadius: Dp = 7.dp
) {
    val rangeSpan = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val clampedValue = if (value.isFinite()) value.coerceIn(valueRange.start, valueRange.endInclusive) else valueRange.start
    val normalizedFraction = ((clampedValue - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
    val thumbDiameter = thumbRadius * 2

    Slider(
        value = clampedValue,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        valueRange = valueRange,
        colors = SliderDefaults.colors(
            thumbColor = thumbColor,
            activeTrackColor = activeTrackColor,
            inactiveTrackColor = inactiveTrackColor,
            disabledThumbColor = thumbColor.copy(alpha = 0.45f),
            disabledActiveTrackColor = activeTrackColor.copy(alpha = 0.45f),
            disabledInactiveTrackColor = inactiveTrackColor.copy(alpha = 0.45f)
        ),
        thumb = {
            Canvas(modifier = Modifier.size(thumbDiameter)) {
                val r = (size.minDimension * 0.5f).coerceAtLeast(1f)
                // Soft contact shadow ring for clear visibility over bright video frames
                drawCircle(
                    color = Color.Black.copy(alpha = if (enabled) 0.26f else 0.12f),
                    radius = r
                )
                drawCircle(
                    color = if (enabled) thumbColor else thumbColor.copy(alpha = 0.45f),
                    radius = (r - 0.5.dp.toPx()).coerceAtLeast(1f)
                )
                // Subtle glass highlight dot inside thumb rim
                drawCircle(
                    color = Color.White.copy(alpha = if (enabled) 0.28f else 0.12f),
                    radius = (r * 0.34f).coerceAtLeast(1f),
                    center = Offset(center.x - r * 0.22f, center.y - r * 0.22f)
                )
            }
        },
        track = { _ ->
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(maxOf(thumbDiameter, trackHeight))
            ) {
                val cy = size.height * 0.5f
                val strokePx = trackHeight.toPx().coerceAtLeast(1f)
                val geom = computeSyldeSliderGeometry(
                    fraction = normalizedFraction,
                    widthPx = size.width,
                    thumbRadiusPx = thumbRadius.toPx(),
                    isRtl = layoutDirection == LayoutDirection.Rtl
                )
                // Continuous inactive background track (no stop-indicator dot!)
                drawLine(
                    color = if (enabled) inactiveTrackColor else inactiveTrackColor.copy(alpha = 0.45f),
                    start = Offset(geom.trackLeftPx, cy),
                    end = Offset(geom.trackRightPx, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                // Active progress fill ends strictly at the exact thumb position (zero right-end artifact)
                if (geom.activeEndX > geom.activeStartX + 0.5f) {
                    drawLine(
                        color = if (enabled) activeTrackColor else activeTrackColor.copy(alpha = 0.45f),
                        start = Offset(geom.activeStartX, cy),
                        end = Offset(geom.activeEndX, cy),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                }
            }
        },
        modifier = modifier
    )
}

