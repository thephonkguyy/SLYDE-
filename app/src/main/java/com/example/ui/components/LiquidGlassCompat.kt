package com.example.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Runtime Liquid Glass rendering tiers automatically selected for every Android version
 * supported by SLYDE (minSdk 24 through Android 16 / API 36+).
 */
enum class LiquidGlassRenderTier {
    /**
     * Android 13+ (API 33+) with hardware acceleration and verified AGSL RuntimeShader support.
     * Full live optical magnification, meniscus refraction, chromatic dispersion, and sharp
     * icon-layer refraction.
     */
    AGSL_SHADER,

    /**
     * Android 12–12L (API 31–32), or Android 13+ when RuntimeShader compilation/execution fails.
     * Uses cached RenderEffect Gaussian blur + vibrance chain, optical zoom on the live backdrop,
     * and full multi-layer Canvas meniscus, spectral rim, Fresnel arcs, and traveling ripples.
     */
    RENDER_EFFECT_BLUR,

    /**
     * Android 7.0–11 (API 24–30), or software-rendered / restricted graphics environments.
     * Zero API 31+/33+ dependencies; recreates the same Liquid Glass depth, frosted translucency,
     * moving focal swell, water-drop edge refraction, chromatic rim, Fresnel highlights, and
     * traveling perimeter ripples using optimized custom Canvas drawing.
     */
    CANVAS_OPTICAL
}

/**
 * Immutable snapshot of detected runtime graphics capabilities for Liquid Glass rendering.
 */
data class LiquidGlassCapabilityProfile(
    val sdkInt: Int,
    val isHardwareAccelerated: Boolean,
    val renderEffectBlurAvailable: Boolean,
    val runtimeShaderAvailable: Boolean,
    val tier: LiquidGlassRenderTier
) {
    val supportsLiveBackdrop: Boolean
        get() = tier == LiquidGlassRenderTier.AGSL_SHADER ||
            tier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR
}

private const val LIQUID_GLASS_LOG_TAG = "LiquidGlass"

@RequiresApi(Build.VERSION_CODES.S)
private object RenderEffectProbeApi31 {
    fun isAvailable(): Boolean {
        return runCatching {
            val probe = RenderEffect.createBlurEffect(2f, 2f, Shader.TileMode.CLAMP)
            probe != null
        }.onFailure { err ->
            Log.w(LIQUID_GLASS_LOG_TAG, "RenderEffect blur probe failed on API ${Build.VERSION.SDK_INT}", err)
        }.getOrDefault(false)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object RuntimeShaderProbeApi33 {
    // Exercises the same AGSL constructs and RenderEffect chaining used by SLYDE's real lenses
    // (uniform shader, float3, exp, pow, atan, smoothstep, normalize, dot, mix, clamp, chain).
    private const val PROBE_AGSL = """
        uniform shader content;
        uniform float2 size;
        uniform float3 accentColor;
        half4 main(float2 fragCoord) {
            float2 safeSize = max(size, float2(1.0));
            float2 halfSize = safeSize * 0.5;
            float2 p = fragCoord - halfSize;
            float len = length(p);
            float theta = (len > 0.001) ? atan(p.y, p.x) : 0.0;
            float2 dir = normalize(float2(-0.46, -0.89));
            float ndl = dot(p / max(len, 1.0), dir);
            float wave = exp(-0.5) * smoothstep(0.0, 1.0, 0.5 + 0.5 * sin(theta));
            float spec = pow(max(ndl, 0.0001), 3.0) * wave;
            float2 coord = clamp(fragCoord, float2(0.5), max(safeSize - float2(0.5), float2(0.5)));
            half4 sample = content.eval(coord);
            float3 rgb = mix(float3(float(sample.r), float(sample.g), float(sample.b)), accentColor, spec * 0.01);
            return half4(half3(clamp(rgb, float3(0.0), float3(1.0))), half(1.0));
        }
    """

    fun isAvailable(testCompile: Boolean): Boolean {
        return runCatching {
            if (!testCompile) {
                true
            } else {
                val blur = RenderEffect.createBlurEffect(2f, 2f, Shader.TileMode.CLAMP)
                val shader = RuntimeShader(PROBE_AGSL)
                shader.setFloatUniform("size", 2f, 2f)
                shader.setFloatUniform("accentColor", 0.34f, 0.80f, 0.95f)
                val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                val chained = RenderEffect.createChainEffect(lensEffect, blur)
                chained != null
            }
        }.onFailure { err ->
            Log.w(LIQUID_GLASS_LOG_TAG, "AGSL RuntimeShader probe failed on API ${Build.VERSION.SDK_INT}", err)
        }.getOrDefault(false)
    }
}

/**
 * Safe runtime detector for Android version and Liquid Glass graphics capabilities.
 * Isolates API 31+/33+ framework classes behind `@RequiresApi` helper objects so ART on
 * Android 7.0–12L never triggers `VerifyError` or `NoClassDefFoundError`.
 */
object LiquidGlassCapabilities {

    @Volatile
    private var cachedBlurAvailable: Boolean? = null

    @Volatile
    private var cachedShaderAvailable: Boolean? = null

    /**
     * Quick check used by root backdrop recording (API 31+ only with safe probe).
     * When [retryIfPreviouslyFailed] is true, re-probes if an earlier probe failed transiently.
     */
    fun supportsLiveBackdropBlur(
        sdkInt: Int = Build.VERSION.SDK_INT,
        retryIfPreviouslyFailed: Boolean = false
    ): Boolean {
        if (sdkInt < Build.VERSION_CODES.S) return false
        val cached = cachedBlurAvailable
        if (cached == true || (cached == false && !retryIfPreviouslyFailed)) {
            return cached
        }
        val available = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderEffectProbeApi31.isAvailable()
        } else {
            false
        }
        if (sdkInt == Build.VERSION.SDK_INT) {
            cachedBlurAvailable = available
        }
        return available
    }

    /**
     * Checks whether AGSL RuntimeShader + RenderEffect chaining is available and compiles cleanly.
     * When [retryIfPreviouslyFailed] is true, re-probes if an earlier probe failed transiently.
     */
    fun supportsRuntimeShaders(
        sdkInt: Int = Build.VERSION.SDK_INT,
        retryIfPreviouslyFailed: Boolean = false
    ): Boolean {
        if (sdkInt < Build.VERSION_CODES.TIRAMISU) return false
        val cached = cachedShaderAvailable
        if (cached == true || (cached == false && !retryIfPreviouslyFailed)) {
            return cached
        }
        val available = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShaderProbeApi33.isAvailable(testCompile = true)
        } else {
            false
        }
        if (sdkInt == Build.VERSION.SDK_INT) {
            cachedShaderAvailable = available
        }
        return available
    }

    /**
     * Resolves the highest compatible rendering tier for the current Android runtime and device.
     */
    fun detect(
        sdkInt: Int = Build.VERSION.SDK_INT,
        isHardwareAccelerated: Boolean = true,
        blurOverride: Boolean? = null,
        shaderOverride: Boolean? = null,
        retryIfPreviouslyFailed: Boolean = false
    ): LiquidGlassCapabilityProfile {
        val blurOk = if (sdkInt >= Build.VERSION_CODES.S) {
            blurOverride ?: supportsLiveBackdropBlur(sdkInt, retryIfPreviouslyFailed)
        } else {
            false
        }
        val shaderOk = if (sdkInt >= Build.VERSION_CODES.TIRAMISU && blurOk) {
            shaderOverride ?: supportsRuntimeShaders(sdkInt, retryIfPreviouslyFailed)
        } else {
            false
        }
        val tier = resolveTier(
            isHardwareAccelerated = isHardwareAccelerated,
            renderEffectBlurAvailable = blurOk,
            runtimeShaderAvailable = shaderOk
        )
        return LiquidGlassCapabilityProfile(
            sdkInt = sdkInt,
            isHardwareAccelerated = isHardwareAccelerated,
            renderEffectBlurAvailable = blurOk,
            runtimeShaderAvailable = shaderOk,
            tier = tier
        )
    }

    /**
     * Pure tier selector for deterministic unit testing across all capability combinations.
     */
    fun resolveTier(
        isHardwareAccelerated: Boolean,
        renderEffectBlurAvailable: Boolean,
        runtimeShaderAvailable: Boolean
    ): LiquidGlassRenderTier {
        if (!isHardwareAccelerated) return LiquidGlassRenderTier.CANVAS_OPTICAL
        if (renderEffectBlurAvailable && runtimeShaderAvailable) {
            return LiquidGlassRenderTier.AGSL_SHADER
        }
        if (renderEffectBlurAvailable) {
            return LiquidGlassRenderTier.RENDER_EFFECT_BLUR
        }
        return LiquidGlassRenderTier.CANVAS_OPTICAL
    }

    /**
     * Resolves the effective tier for a specific draw surface given whether a live backdrop
     * layer exists and whether runtime shader execution succeeded.
     */
    fun resolveEffectiveTier(
        baseTier: LiquidGlassRenderTier,
        hasLiveBackdrop: Boolean,
        runtimeAgslFailed: Boolean
    ): LiquidGlassRenderTier {
        if (!hasLiveBackdrop) return LiquidGlassRenderTier.CANVAS_OPTICAL
        return when (baseTier) {
            LiquidGlassRenderTier.AGSL_SHADER -> {
                if (runtimeAgslFailed) LiquidGlassRenderTier.RENDER_EFFECT_BLUR
                else LiquidGlassRenderTier.AGSL_SHADER
            }
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR -> LiquidGlassRenderTier.RENDER_EFFECT_BLUR
            LiquidGlassRenderTier.CANVAS_OPTICAL -> LiquidGlassRenderTier.CANVAS_OPTICAL
        }
    }

    /** Visible to unit tests for deterministic capability checks. */
    internal fun resetCachesForTests() {
        cachedBlurAvailable = null
        cachedShaderAvailable = null
    }
}

/**
 * Custom Canvas recreation of the AGSL perimeter lens optics for Android 7–12L (API 24–32),
 * software canvases, and shader-failure fallbacks.
 *
 * Recreates:
 *  - Subtle optical thickness absorption around the rounded glass perimeter
 *  - Soft traveling focal magnification glow aligned with the active tab / drag pointer
 *  - Delicate chromatic water-drop rim dispersion (warm upper / cool lower hairline accents)
 *  - Tiny curved upper/lower specular lip highlights
 *  - Traveling cool cyan/white caustic crest on tab change / button press
 */
internal fun DrawScope.drawLiquidGlassPerimeterFallback(
    density: Density,
    cornerRadiusPx: Float,
    isDark: Boolean,
    focusX: Float,
    focusMagStrength: Float,
    rippleOriginX: Float,
    ripplePhase: Float,
    rippleStrength: Float,
    isCircularDroplet: Boolean
) {
    val w = size.width
    val h = size.height
    if (w < 2f || h < 2f) return
    val effectiveCorner = minOf(cornerRadiusPx, minOf(w, h) * 0.5f).coerceAtLeast(1f)
    val corner = CornerRadius(effectiveCorner, effectiveCorner)
    val rimStrokePx = with(density) { (if (isCircularDroplet) 1.4.dp else 1.2.dp).toPx() }
    val innerInsetPx = with(density) { 0.85.dp.toPx() }
    val safeFocusX = if (focusX.isFinite()) focusX.coerceIn(0f, w) else w * 0.5f
    val safeFocusStrength = if (focusMagStrength.isFinite()) focusMagStrength.coerceIn(0f, 1.35f) else 0.5f

    // 1. Subtle internal glass thickness shading strictly along top & bottom edges (calm center)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Black.copy(alpha = if (isDark) 0.16f else 0.045f),
                Color.Transparent,
                Color.Transparent,
                Color.Black.copy(alpha = if (isDark) 0.18f else 0.055f)
            )
        ),
        cornerRadius = corner
    )

    // 2. Soft optical focal luminosity swell tracking the active selection lens
    val focalRadius = maxOf(h * 1.35f, 1f)
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(
                    alpha = (if (isDark) 0.075f else 0.18f) * (0.55f + 0.45f * safeFocusStrength)
                ),
                Color.Transparent
            ),
            center = Offset(safeFocusX, h * 0.48f),
            radius = focalRadius
        ),
        cornerRadius = corner
    )

    // 3. Tiny curved upper & lower liquid meniscus specular lip highlights
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.18f else 0.44f),
                Color.Transparent
            ),
            startY = 0f,
            endY = h * 0.18f
        ),
        cornerRadius = corner
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = if (isDark) 0.09f else 0.24f)
            ),
            startY = h * 0.80f,
            endY = h
        ),
        cornerRadius = corner
    )

    // 4. Delicate spectral chromatic dispersion hairlines strictly along the outer lip
    if (w > innerInsetPx * 4f && h > innerInsetPx * 4f) {
        val rimSize = Size(w - innerInsetPx * 2f, h - innerInsetPx * 2f)
        val rimCorner = CornerRadius(
            (effectiveCorner - innerInsetPx).coerceAtLeast(1f),
            (effectiveCorner - innerInsetPx).coerceAtLeast(1f)
        )
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF9BE7FF).copy(alpha = if (isDark) 0.14f else 0.22f),
                    Color.Transparent,
                    Color(0xFFFFD6B0).copy(alpha = if (isDark) 0.06f else 0.10f),
                    Color(0xFF70D6FF).copy(alpha = if (isDark) 0.12f else 0.18f)
                ),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            topLeft = Offset(innerInsetPx, innerInsetPx),
            size = rimSize,
            cornerRadius = rimCorner,
            style = Stroke(width = rimStrokePx * 0.72f)
        )
    }

    // 5. Traveling cool cyan/white caustic ripple crest triggered on tab switches & presses
    if (rippleStrength > 0.01f && ripplePhase in 0f..0.99f) {
        val safeOrigin = if (rippleOriginX.isFinite()) rippleOriginX.coerceIn(0f, w) else w * 0.5f
        val fade = (1f - ripplePhase) * rippleStrength.coerceIn(0f, 1f)
        val waveRadius = maxOf(w * (0.14f + ripplePhase * 0.74f), 1f)
        val waveStroke = with(density) { 1.6.dp.toPx() }
        val causticLeft = (safeOrigin - waveRadius).coerceIn(0f, w)
        val causticRight = (safeOrigin + waveRadius).coerceIn(0f, w)
        if (abs(causticRight - causticLeft) > 1f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFBCEBFF).copy(alpha = fade * if (isDark) 0.26f else 0.34f),
                        Color.Transparent
                    ),
                    startX = causticLeft,
                    endX = causticRight
                ),
                topLeft = Offset(innerInsetPx, innerInsetPx),
                size = Size((w - innerInsetPx * 2f).coerceAtLeast(1f), (h - innerInsetPx * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(
                    (effectiveCorner - innerInsetPx).coerceAtLeast(1f),
                    (effectiveCorner - innerInsetPx).coerceAtLeast(1f)
                ),
                style = Stroke(width = waveStroke)
            )
        }
    }
}

/**
 * Crisp front-surface meniscus lip highlights, subtle chromatic rim glint, and traveling ripple
 * caustic drawn ABOVE the translucent glass body tint when AGSL RuntimeShader is active so surface
 * reflections stay sharp and physically layered instead of being buried under dark tint fill.
 */
internal fun DrawScope.drawLiquidGlassFrontSpecularOverlay(
    density: Density,
    cornerRadiusPx: Float,
    isDark: Boolean,
    rippleOriginX: Float,
    ripplePhase: Float,
    rippleStrength: Float,
    isCircularDroplet: Boolean
) {
    val w = size.width
    val h = size.height
    if (w < 2f || h < 2f) return
    val effectiveCorner = minOf(cornerRadiusPx, minOf(w, h) * 0.5f).coerceAtLeast(1f)
    val corner = CornerRadius(effectiveCorner, effectiveCorner)
    val rimStrokePx = with(density) { (if (isCircularDroplet) 1.15.dp else 0.95.dp).toPx() }
    val innerInsetPx = with(density) { 0.65.dp.toPx() }

    // Upper & lower curved liquid meniscus specular lip reflections (front surface, unburied by tint)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.20f else 0.42f),
                Color.Transparent
            ),
            startY = 0f,
            endY = h * 0.16f
        ),
        cornerRadius = corner
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = if (isDark) 0.09f else 0.20f)
            ),
            startY = h * 0.84f,
            endY = h
        ),
        cornerRadius = corner
    )

    // Delicate off-axis spectral hairline strictly along the outer water-drop lip
    if (w > innerInsetPx * 4f && h > innerInsetPx * 4f) {
        val rimSize = Size(w - innerInsetPx * 2f, h - innerInsetPx * 2f)
        val rimCorner = CornerRadius(
            (effectiveCorner - innerInsetPx).coerceAtLeast(1f),
            (effectiveCorner - innerInsetPx).coerceAtLeast(1f)
        )
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF9BE7FF).copy(alpha = if (isDark) 0.18f else 0.22f),
                    Color.Transparent,
                    Color(0xFFFFD6B0).copy(alpha = if (isDark) 0.07f else 0.10f),
                    Color(0xFF70D6FF).copy(alpha = if (isDark) 0.16f else 0.18f)
                ),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            topLeft = Offset(innerInsetPx, innerInsetPx),
            size = rimSize,
            cornerRadius = rimCorner,
            style = Stroke(width = rimStrokePx * 0.72f)
        )
    }

    // Traveling caustic ripple crest riding the front lip on tab switches & droplet presses
    if (rippleStrength > 0.01f && ripplePhase in 0f..0.99f) {
        val safeOrigin = if (rippleOriginX.isFinite()) rippleOriginX.coerceIn(0f, w) else w * 0.5f
        val fade = (1f - ripplePhase) * rippleStrength.coerceIn(0f, 1f)
        val waveRadius = maxOf(w * (0.14f + ripplePhase * 0.74f), 1f)
        val waveStroke = with(density) { 1.4.dp.toPx() }
        val causticLeft = (safeOrigin - waveRadius).coerceIn(0f, w)
        val causticRight = (safeOrigin + waveRadius).coerceIn(0f, w)
        if (abs(causticRight - causticLeft) > 1f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFBCEBFF).copy(alpha = fade * if (isDark) 0.28f else 0.34f),
                        Color.Transparent
                    ),
                    startX = causticLeft,
                    endX = causticRight
                ),
                topLeft = Offset(innerInsetPx, innerInsetPx),
                size = Size((w - innerInsetPx * 2f).coerceAtLeast(1f), (h - innerInsetPx * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(
                    (effectiveCorner - innerInsetPx).coerceAtLeast(1f),
                    (effectiveCorner - innerInsetPx).coerceAtLeast(1f)
                ),
                style = Stroke(width = waveStroke)
            )
        }
    }
}

/**
 * Custom Canvas optical body for the selection disc when AGSL RuntimeShader is unavailable.
 * Drawn BELOW the crisp navigation Row so active icons are always sharp and never occluded.
 */
internal fun DrawScope.drawSelectionDiscBodyFallback(
    isDark: Boolean,
    liquidAccent: Color,
    isDirectDragging: Boolean,
    hasLiveBlurBackdrop: Boolean
) {
    val w = size.width
    val h = size.height
    if (w < 2f || h < 2f) return
    val radius = minOf(w, h) * 0.5f
    val corner = CornerRadius(radius, radius)

    // Translucent frosted optical glass body (clear center, gentle convex edge depth)
    val baseAlpha = when {
        hasLiveBlurBackdrop && isDark -> 0.22f
        hasLiveBlurBackdrop -> 0.30f
        isDark -> 0.36f
        else -> 0.58f
    }
    drawRoundRect(
        color = if (isDark) Color(0xFF142030).copy(alpha = baseAlpha) else Color.White.copy(alpha = baseAlpha),
        cornerRadius = corner
    )

    // Convex center clarity whisper (mimics AGSL centerGlow + magnifying brightness)
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.11f else 0.32f),
                Color.Transparent,
                Color.Black.copy(alpha = if (isDark) 0.20f else 0.06f)
            ),
            center = Offset(w * 0.5f, h * 0.44f),
            radius = maxOf(w, h) * 0.58f
        ),
        cornerRadius = corner
    )

    // Soft selected-state cyan/teal meniscus caustic woven into lower curved lens edge
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                liquidAccent.copy(
                    alpha = when {
                        isDirectDragging && isDark -> 0.22f
                        isDirectDragging -> 0.16f
                        isDark -> 0.15f
                        else -> 0.11f
                    }
                )
            ),
            startY = h * 0.44f,
            endY = h
        ),
        cornerRadius = corner
    )
}

/**
 * Custom Canvas front water-drop rim, delicate chromatic dispersion arcs, and broken curved
 * Fresnel specular highlights for the selection disc. Drawn cleanly OVER the navigation Row
 * with a 100% transparent center so active icons remain razor-sharp.
 */
internal fun DrawScope.drawSelectionDiscRimOverlay(
    density: Density,
    isDark: Boolean,
    liquidAccent: Color,
    lensRimAlpha: Float,
    motionSpeed: Float,
    useSubtleAgslReinforce: Boolean
) {
    val w = size.width
    val h = size.height
    if (w < 2f || h < 2f) return
    val inset = with(density) { (if (useSubtleAgslReinforce) 0.5.dp else 0.9.dp).toPx() }
    val strokeW = with(density) { (if (useSubtleAgslReinforce) 0.75.dp else 1.25.dp).toPx() }
    val arcSize = Size(
        width = (w - inset * 2f).coerceAtLeast(1f),
        height = (h - inset * 2f).coerceAtLeast(1f)
    )
    val safeSpeed = motionSpeed.coerceIn(0f, 1f)

    if (useSubtleAgslReinforce) {
        // Broken curved front Fresnel highlights reinforcing the live AGSL optical meniscus
        // above the translucent lens body so reflections stay crisp on OLED physical panels.
        val reinforceStroke = with(density) { 0.95.dp.toPx() }
        drawArc(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = if (isDark) 0.34f + lensRimAlpha * 0.45f else 0.54f),
                    Color.Transparent
                )
            ),
            startAngle = 208f,
            sweepAngle = 102f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = reinforceStroke, cap = StrokeCap.Round)
        )
        drawArc(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    liquidAccent.copy(alpha = if (isDark) 0.34f + lensRimAlpha * 0.45f else 0.28f),
                    Color.Transparent
                )
            ),
            startAngle = 32f,
            sweepAngle = 92f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = reinforceStroke * 0.92f, cap = StrokeCap.Round)
        )
        return
    }

    // Full Canvas recreation of water-drop meniscus + broken Fresnel + micro spectral dispersion
    val outerInset = with(density) { 0.45.dp.toPx() }
    val outerSize = Size(
        width = (w - outerInset * 2f).coerceAtLeast(1f),
        height = (h - outerInset * 2f).coerceAtLeast(1f)
    )

    // Delicate chromatic edge rim (cyan-left / soft warm-right, strictly at perimeter)
    drawArc(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color(0xFF7AE2FF).copy(alpha = if (isDark) 0.22f + safeSpeed * 0.14f else 0.26f),
                Color.Transparent
            )
        ),
        startAngle = 148f,
        sweepAngle = 68f,
        useCenter = false,
        topLeft = Offset(outerInset, outerInset),
        size = outerSize,
        style = Stroke(width = strokeW * 0.72f, cap = StrokeCap.Round)
    )
    drawArc(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color(0xFFFFD8B5).copy(alpha = if (isDark) 0.11f + safeSpeed * 0.10f else 0.14f),
                Color.Transparent
            )
        ),
        startAngle = 328f,
        sweepAngle = 64f,
        useCenter = false,
        topLeft = Offset(outerInset, outerInset),
        size = outerSize,
        style = Stroke(width = strokeW * 0.68f, cap = StrokeCap.Round)
    )

    // Upper-left primary liquid meniscus specular highlight arc
    drawArc(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = if (isDark) 0.36f + lensRimAlpha * 0.28f else 0.64f),
                Color.Transparent
            )
        ),
        startAngle = 205f,
        sweepAngle = 110f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = strokeW, cap = StrokeCap.Round)
    )

    // Lower-right soft cyan/teal refractive caustic bounce arc
    drawArc(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                liquidAccent.copy(alpha = if (isDark) 0.40f + lensRimAlpha * 0.4f else 0.34f),
                Color.Transparent
            )
        ),
        startAngle = 28f,
        sweepAngle = 104f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = strokeW * 0.92f, cap = StrokeCap.Round)
    )

    // Motion-reactive tangential shoulder grazing glint (keeps lens feeling fluid during glides)
    if (safeSpeed > 0.05f) {
        val grazeAlpha = (0.14f + 0.20f * safeSpeed) * if (isDark) 1f else 0.85f
        drawArc(
            color = liquidAccent.copy(alpha = grazeAlpha),
            startAngle = 165f,
            sweepAngle = 32f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokeW * 0.78f, cap = StrokeCap.Round)
        )
        drawArc(
            color = Color.White.copy(alpha = grazeAlpha * 0.72f),
            startAngle = 345f,
            sweepAngle = 32f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokeW * 0.78f, cap = StrokeCap.Round)
        )
    }
}
