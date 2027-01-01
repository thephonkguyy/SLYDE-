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
 * and GPU capability supported by SYLDE (minSdk 24 through Android 16 / API 36+).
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
     * Android 10–11 (API 29–30) hardware-accelerated devices (and API 24–28 if explicitly enabled).
     * Captures a compact cropped live backdrop strip behind the glass, applies fast multi-pass
     * separable Gaussian blur + vibrance lift off the main thread, and renders genuine convex
     * magnification, water-drop meniscus edge bending, and edge-only chromatic dispersion via
     * GPU-accelerated `Canvas.drawBitmapMesh()` — zero RenderEffect/AGSL required.
     */
    BITMAP_OPTICS_BACKDROP,

    /**
     * Software-rendered environments, API 24–28 default, or devices where live backdrop capture
     * fails. Recreates crisp luminous Liquid Glass depth, frosted translucency, curved Fresnel
     * edge highlights, cyan/warm chromatic rim dispersion, convex focal sheen, and traveling
     * perimeter ripples using hardware-accelerated custom Canvas drawing (never a flat dark box).
     */
    CANVAS_OPTICAL
}

/**
 * Immutable snapshot of detected runtime graphics and GPU capabilities for Liquid Glass rendering.
 */
data class LiquidGlassCapabilityProfile(
    val sdkInt: Int,
    val isHardwareAccelerated: Boolean,
    val renderEffectBlurAvailable: Boolean,
    val runtimeShaderAvailable: Boolean,
    val tier: LiquidGlassRenderTier,
    val bitmapOpticsAvailable: Boolean = false,
    val glesVersion: String = "",
    val gpuVendor: String = "",
    val gpuRenderer: String = "",
    val glesShaderSupported: Boolean = false,
    val selectedEngineReason: String = ""
) {
    val supportsLiveBackdrop: Boolean
        get() = tier == LiquidGlassRenderTier.AGSL_SHADER ||
            tier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR ||
            tier == LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP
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
    // Exercises the same AGSL constructs and RenderEffect chaining used by SYLDE's real lenses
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
            half4 bgTexel = content.eval(coord);
            float3 rgb = mix(float3(float(bgTexel.r), float(bgTexel.g), float(bgTexel.b)), accentColor, spec * 0.01);
            return half4(half3(clamp(rgb, float3(0.0), float3(1.0))), half(1.0));
        }
    """

    @Volatile
    var lastProbeError: String? = null
        private set

    fun isAvailable(testCompile: Boolean): Boolean {
        return runCatching {
            if (!testCompile) {
                lastProbeError = null
                true
            } else {
                val blur = RenderEffect.createBlurEffect(2f, 2f, Shader.TileMode.CLAMP)
                val shader = RuntimeShader(PROBE_AGSL)
                shader.setFloatUniform("size", 2f, 2f)
                shader.setFloatUniform("accentColor", 0.34f, 0.80f, 0.95f)
                val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                val chained = RenderEffect.createChainEffect(lensEffect, blur)
                val ok = chained != null
                lastProbeError = if (ok) null else "RenderEffect.createChainEffect returned null"
                ok
            }
        }.onFailure { err ->
            lastProbeError = "${err.javaClass.simpleName}: ${err.message.orEmpty()}"
            Log.w(LIQUID_GLASS_LOG_TAG, "AGSL RuntimeShader probe failed on API ${Build.VERSION.SDK_INT}", err)
        }.getOrDefault(false)
    }
}

/**
 * Safe runtime detector for Android version, GPU/OpenGL ES capabilities, and Liquid Glass engines.
 * Isolates API 31+/33+ framework classes behind `@RequiresApi` helper objects so ART on
 * Android 7.0–12L never triggers `VerifyError` or `NoClassDefFoundError`.
 */
object LiquidGlassCapabilities {

    @Volatile
    private var cachedBlurAvailable: Boolean? = null

    @Volatile
    private var cachedShaderAvailable: Boolean? = null

    @Volatile
    private var loggedSelectionSummary: String? = null

    /** Returns the most recent AGSL probe failure message, if any. */
    fun lastAgslProbeError(): String? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShaderProbeApi33.lastProbeError
        } else {
            null
        }
    }

    /**
     * Quick check used by root backdrop recording (API 31+ RenderEffect blur only).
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
     * Returns true whenever the device can record a live hardware `GraphicsLayer` backdrop for
     * Liquid Glass:
     *  - API 33+: AGSL RuntimeShader
     *  - API 31–32: RenderEffect Blur + BitmapMesh optical refraction
     *  - API 29–30 (Android 10–11): Cropped live backdrop + Gaussian blur + `drawBitmapMesh` optics
     */
    fun supportsLiveBackdropCapture(
        sdkInt: Int = Build.VERSION.SDK_INT,
        isHardwareAccelerated: Boolean = true,
        retryIfPreviouslyFailed: Boolean = false
    ): Boolean {
        if (!isHardwareAccelerated) return false
        if (sdkInt >= Build.VERSION_CODES.S) {
            return supportsLiveBackdropBlur(sdkInt, retryIfPreviouslyFailed) ||
                sdkInt >= Build.VERSION_CODES.Q
        }
        return sdkInt >= Build.VERSION_CODES.Q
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
     * Resolves the highest compatible rendering tier for the current Android runtime, hardware
     * acceleration state, and probed GPU/OpenGL ES capabilities.
     */
    fun detect(
        sdkInt: Int = Build.VERSION.SDK_INT,
        isHardwareAccelerated: Boolean = true,
        blurOverride: Boolean? = null,
        shaderOverride: Boolean? = null,
        bitmapOpticsOverride: Boolean? = null,
        gpuInfo: LiquidGlassGpuInfo? = LiquidGlassGpuProbe.currentInfo(),
        retryIfPreviouslyFailed: Boolean = false
    ): LiquidGlassCapabilityProfile {
        // On API 31+, Skia/HWUI executes RenderEffect & AGSL independently of raw EGL pbuffer probes,
        // so only force software-GL downgrade when running older APIs (<=30) without HWUI RenderEffect.
        val isSoftwareGlOnLegacy = gpuInfo?.isSoftwareRenderer == true && sdkInt < Build.VERSION_CODES.S
        val hwOk = isHardwareAccelerated && !isSoftwareGlOnLegacy
        val blurOk = if (hwOk && sdkInt >= Build.VERSION_CODES.S) {
            blurOverride ?: supportsLiveBackdropBlur(sdkInt, retryIfPreviouslyFailed)
        } else {
            false
        }
        val shaderOk = if (hwOk && sdkInt >= Build.VERSION_CODES.TIRAMISU && blurOk) {
            shaderOverride ?: supportsRuntimeShaders(sdkInt, retryIfPreviouslyFailed)
        } else {
            false
        }
        val bitmapOpticsOk = if (hwOk && sdkInt >= Build.VERSION_CODES.Q) {
            bitmapOpticsOverride ?: true
        } else {
            bitmapOpticsOverride ?: false
        }
        val tier = resolveTier(
            isHardwareAccelerated = hwOk,
            renderEffectBlurAvailable = blurOk,
            runtimeShaderAvailable = shaderOk,
            bitmapOpticsAvailable = bitmapOpticsOk
        )
        val reason = when (tier) {
            LiquidGlassRenderTier.AGSL_SHADER -> "Tier 1: API $sdkInt + HW accel + RenderEffect + AGSL verified"
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR -> if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                "Tier 2: API $sdkInt AGSL unavailable/failed; RenderEffect + BitmapMesh optical refraction active"
            } else {
                "Tier 2: API $sdkInt RenderEffect + BitmapMesh optical refraction active"
            }
            LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP -> "Tier 3: API $sdkInt live cropped backdrop + blur + drawBitmapMesh refraction active"
            LiquidGlassRenderTier.CANVAS_OPTICAL -> when {
                !isHardwareAccelerated -> "Software canvas; luminous Canvas optical glass active"
                gpuInfo?.isSoftwareRenderer == true -> "Software GL (${gpuInfo.renderer}); luminous Canvas optical glass active"
                else -> "API $sdkInt luminous Canvas optical glass active"
            }
        }
        val profile = LiquidGlassCapabilityProfile(
            sdkInt = sdkInt,
            isHardwareAccelerated = isHardwareAccelerated,
            renderEffectBlurAvailable = blurOk,
            runtimeShaderAvailable = shaderOk,
            tier = tier,
            bitmapOpticsAvailable = bitmapOpticsOk,
            glesVersion = gpuInfo?.glesVersionString.orEmpty(),
            gpuVendor = gpuInfo?.vendor.orEmpty(),
            gpuRenderer = gpuInfo?.renderer.orEmpty(),
            glesShaderSupported = gpuInfo?.shaderCompileSupported == true,
            selectedEngineReason = reason
        )
        if (sdkInt == Build.VERSION.SDK_INT) {
            val summary = "${profile.tier}: $reason ${gpuInfo?.compactSummary().orEmpty()}"
            if (loggedSelectionSummary != summary) {
                loggedSelectionSummary = summary
                Log.i(LIQUID_GLASS_LOG_TAG, "Selected engine $summary")
            }
        }
        return profile
    }

    /**
     * Pure tier selector for deterministic unit testing across all capability combinations.
     */
    fun resolveTier(
        isHardwareAccelerated: Boolean,
        renderEffectBlurAvailable: Boolean,
        runtimeShaderAvailable: Boolean,
        bitmapOpticsAvailable: Boolean = false
    ): LiquidGlassRenderTier {
        if (!isHardwareAccelerated) return LiquidGlassRenderTier.CANVAS_OPTICAL
        if (renderEffectBlurAvailable && runtimeShaderAvailable) {
            return LiquidGlassRenderTier.AGSL_SHADER
        }
        if (renderEffectBlurAvailable) {
            return LiquidGlassRenderTier.RENDER_EFFECT_BLUR
        }
        if (bitmapOpticsAvailable) {
            return LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP
        }
        return LiquidGlassRenderTier.CANVAS_OPTICAL
    }

    /**
     * Resolves the effective tier for a specific draw surface given whether a live backdrop
     * layer exists and whether runtime shader or bitmap capture encountered a failure.
     */
    fun resolveEffectiveTier(
        baseTier: LiquidGlassRenderTier,
        hasLiveBackdrop: Boolean,
        runtimeAgslFailed: Boolean,
        bitmapCaptureFailed: Boolean = false
    ): LiquidGlassRenderTier {
        if (!hasLiveBackdrop) return LiquidGlassRenderTier.CANVAS_OPTICAL
        return when (baseTier) {
            LiquidGlassRenderTier.AGSL_SHADER -> {
                if (runtimeAgslFailed) LiquidGlassRenderTier.RENDER_EFFECT_BLUR
                else LiquidGlassRenderTier.AGSL_SHADER
            }
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR -> LiquidGlassRenderTier.RENDER_EFFECT_BLUR
            LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP -> {
                if (bitmapCaptureFailed) LiquidGlassRenderTier.CANVAS_OPTICAL
                else LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP
            }
            LiquidGlassRenderTier.CANVAS_OPTICAL -> LiquidGlassRenderTier.CANVAS_OPTICAL
        }
    }

    /** Visible to unit tests for deterministic capability checks. */
    internal fun resetCachesForTests() {
        cachedBlurAvailable = null
        cachedShaderAvailable = null
        loggedSelectionSummary = null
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

    // 1. Subtle internal glass thickness absorption strictly along outer top & bottom edges (clear center)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Black.copy(alpha = if (isDark) 0.14f else 0.04f),
                Color.Transparent,
                Color.Transparent,
                Color.Black.copy(alpha = if (isDark) 0.18f else 0.055f)
            )
        ),
        cornerRadius = corner
    )

    // 2. Soft convex optical focal luminosity swell tracking the active selection lens
    val focalRadius = maxOf(h * 1.40f, 1f)
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(
                    alpha = (if (isDark) 0.15f else 0.28f) * (0.58f + 0.42f * safeFocusStrength)
                ),
                Color(0xFF9BE7FF).copy(
                    alpha = (if (isDark) 0.05f else 0.09f) * (0.55f + 0.45f * safeFocusStrength)
                ),
                Color.Transparent
            ),
            center = Offset(safeFocusX, h * 0.42f),
            radius = focalRadius
        ),
        cornerRadius = corner
    )

    // 3. Crisp curved upper & lower water-drop meniscus specular lip reflections
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.34f else 0.62f),
                Color.White.copy(alpha = if (isDark) 0.10f else 0.22f),
                Color.Transparent
            ),
            startY = 0f,
            endY = h * 0.24f
        ),
        cornerRadius = corner
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color(0xFF9CE4FF).copy(alpha = if (isDark) 0.11f else 0.16f),
                Color.White.copy(alpha = if (isDark) 0.19f else 0.34f)
            ),
            startY = h * 0.74f,
            endY = h
        ),
        cornerRadius = corner
    )

    // 4. Single continuous luminous Fresnel rim + subtle chromatic corner whisper (no stacked mismatched borders)
    if (w > innerInsetPx * 4f && h > innerInsetPx * 4f) {
        val outerInset = innerInsetPx * 0.55f
        val outerSize = Size(
            (w - outerInset * 2f).coerceAtLeast(1f),
            (h - outerInset * 2f).coerceAtLeast(1f)
        )
        val outerCorner = CornerRadius(
            (effectiveCorner - outerInset).coerceAtLeast(1f),
            (effectiveCorner - outerInset).coerceAtLeast(1f)
        )
        // Outer luminous continuous glass edge
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isDark) 0.34f else 0.64f),
                    Color.White.copy(alpha = if (isDark) 0.12f else 0.22f),
                    Color.White.copy(alpha = if (isDark) 0.22f else 0.42f)
                )
            ),
            topLeft = Offset(outerInset, outerInset),
            size = outerSize,
            cornerRadius = outerCorner,
            style = Stroke(width = rimStrokePx * 0.68f)
        )
        // Delicate diagonal spectral edge whisper overlaid on the same inset (zero offset double-border)
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF7CE2FF).copy(alpha = if (isDark) 0.22f else 0.28f),
                    Color.Transparent,
                    Color.Transparent,
                    Color(0xFFFFD6B0).copy(alpha = if (isDark) 0.12f else 0.16f),
                    Color(0xFF70D6FF).copy(alpha = if (isDark) 0.20f else 0.26f)
                ),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            topLeft = Offset(outerInset, outerInset),
            size = outerSize,
            cornerRadius = outerCorner,
            style = Stroke(width = rimStrokePx * 0.68f)
        )
        // True circular corner Fresnel specular glint matching the panel's exact corner radius
        val glintDiameter = ((effectiveCorner - outerInset) * 2f).coerceAtLeast(2f)
        drawArc(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isDark) 0.38f else 0.68f),
                    Color.Transparent
                ),
                start = Offset(outerInset, outerInset),
                end = Offset(outerInset + glintDiameter * 0.85f, outerInset + glintDiameter * 0.70f)
            ),
            startAngle = 188f,
            sweepAngle = 76f,
            useCenter = false,
            topLeft = Offset(outerInset, outerInset),
            size = Size(glintDiameter, glintDiameter),
            style = Stroke(width = rimStrokePx * 0.75f, cap = StrokeCap.Round)
        )
    }

    // 5. Traveling cool cyan/white caustic ripple crest triggered on tab switches & presses
    if (rippleStrength > 0.01f && ripplePhase in 0f..0.99f) {
        val safeOrigin = if (rippleOriginX.isFinite()) rippleOriginX.coerceIn(0f, w) else w * 0.5f
        val fade = (1f - ripplePhase) * rippleStrength.coerceIn(0f, 1f)
        val waveRadius = maxOf(w * (0.14f + ripplePhase * 0.74f), 1f)
        val waveStroke = with(density) { 1.8.dp.toPx() }
        val causticLeft = (safeOrigin - waveRadius).coerceIn(0f, w)
        val causticRight = (safeOrigin + waveRadius).coerceIn(0f, w)
        if (abs(causticRight - causticLeft) > 1f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFBCEBFF).copy(alpha = fade * if (isDark) 0.40f else 0.48f),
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

    // Crystal-clear translucent optical glass body so live blurred/magnified pixels shine through
    val baseAlpha = when {
        hasLiveBlurBackdrop && isDark -> 0.13f
        hasLiveBlurBackdrop -> 0.20f
        isDark -> 0.22f
        else -> 0.42f
    }
    drawRoundRect(
        color = if (isDark) Color(0xFF1A2A3D).copy(alpha = baseAlpha) else Color.White.copy(alpha = baseAlpha),
        cornerRadius = corner
    )

    // Convex center clarity sheen (mimics AGSL centerGlow + magnifying lens dome)
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.12f else 0.28f),
                Color.White.copy(alpha = if (isDark) 0.03f else 0.08f),
                Color.Transparent,
                Color.Black.copy(alpha = if (isDark) 0.16f else 0.05f)
            ),
            center = Offset(w * 0.48f, h * 0.36f),
            radius = maxOf(w, h) * 0.62f
        ),
        cornerRadius = corner
    )

    // Controlled selected-state meniscus tint woven lightly into lower curved lens edge
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                liquidAccent.copy(
                    alpha = when {
                        isDirectDragging && isDark -> 0.18f
                        isDirectDragging -> 0.14f
                        isDark -> 0.11f
                        else -> 0.08f
                    }
                )
            ),
            startY = h * 0.48f,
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
    val inset = with(density) { (if (useSubtleAgslReinforce) 0.5.dp else 0.85.dp).toPx() }
    val strokeW = with(density) { (if (useSubtleAgslReinforce) 0.75.dp else 1.4.dp).toPx() }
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
                    Color.White.copy(alpha = if (isDark) 0.26f + lensRimAlpha * 0.30f else 0.42f),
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
                    liquidAccent.copy(alpha = if (isDark) 0.22f + lensRimAlpha * 0.26f else 0.18f),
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

    // Full luminous Canvas recreation of water-drop meniscus + Fresnel + spectral dispersion
    val outerInset = with(density) { 0.45.dp.toPx() }
    val outerSize = Size(
        width = (w - outerInset * 2f).coerceAtLeast(1f),
        height = (h - outerInset * 2f).coerceAtLeast(1f)
    )

    // Faint continuous glass rim so the circular droplet silhouette always separates cleanly
    drawArc(
        color = Color.White.copy(alpha = if (isDark) 0.16f else 0.34f),
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = Offset(outerInset, outerInset),
        size = outerSize,
        style = Stroke(width = strokeW * 0.55f)
    )

    // Delicate chromatic edge rim (cyan-left / soft warm-right, strictly at perimeter)
    drawArc(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color(0xFF7AE2FF).copy(alpha = if (isDark) 0.26f + safeSpeed * 0.14f else 0.30f),
                Color.Transparent
            )
        ),
        startAngle = 142f,
        sweepAngle = 78f,
        useCenter = false,
        topLeft = Offset(outerInset, outerInset),
        size = outerSize,
        style = Stroke(width = strokeW * 0.80f, cap = StrokeCap.Round)
    )
    drawArc(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color(0xFFFFD8B5).copy(alpha = if (isDark) 0.16f + safeSpeed * 0.10f else 0.20f),
                Color.Transparent
            )
        ),
        startAngle = 322f,
        sweepAngle = 76f,
        useCenter = false,
        topLeft = Offset(outerInset, outerInset),
        size = outerSize,
        style = Stroke(width = strokeW * 0.76f, cap = StrokeCap.Round)
    )

    // Upper-left primary liquid meniscus specular highlight arc
    drawArc(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = if (isDark) 0.42f + lensRimAlpha * 0.24f else 0.62f),
                Color.Transparent
            )
        ),
        startAngle = 200f,
        sweepAngle = 118f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = strokeW * 0.96f, cap = StrokeCap.Round)
    )

    // Lower-right subtle refractive caustic bounce arc
    drawArc(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                liquidAccent.copy(alpha = if (isDark) 0.30f + lensRimAlpha * 0.24f else 0.26f),
                Color.Transparent
            )
        ),
        startAngle = 24f,
        sweepAngle = 112f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = strokeW * 0.90f, cap = StrokeCap.Round)
    )

    // Motion-reactive tangential shoulder grazing glint (keeps lens feeling fluid during glides)
    if (safeSpeed > 0.04f) {
        val grazeAlpha = (0.20f + 0.24f * safeSpeed) * if (isDark) 1f else 0.85f
        drawArc(
            color = liquidAccent.copy(alpha = grazeAlpha),
            startAngle = 165f,
            sweepAngle = 36f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round)
        )
        drawArc(
            color = Color.White.copy(alpha = grazeAlpha * 0.80f),
            startAngle = 345f,
            sweepAngle = 36f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round)
        )
    }
}
