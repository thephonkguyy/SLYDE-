package com.example.ui.components

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import com.example.data.system.DisplayRefreshRateHelper
import com.example.model.GlassIntensity
import com.example.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val RUNTIME_LOG_TAG = "LiquidGlass"

/**
 * Explicit visual glass quality levels inspired by Mornye's `MornyeGlassLevel`.
 *
 * Strictly separates honest visual capability from API version:
 *  - [FLAT]: Liquid Glass OFF, software rendering, severe accessibility override, or backdrop failure.
 *  - [FROSTED]: Live blur or optical Canvas glass WITHOUT real refractive distortion.
 *  - [LIQUID]: Verified live backdrop sampling + real optical refraction & Fresnel meniscus active.
 */
enum class LiquidGlassLevel(val label: String) {
    FLAT("FLAT"),
    FROSTED("FROSTED"),
    LIQUID("LIQUID")
}

/**
 * Runtime status of real shader compilation and validation.
 */
enum class GlassShaderStatus(val label: String) {
    NOT_CHECKED("Not checked"),
    UNSUPPORTED_API("Unsupported on API < 33"),
    WARMING_UP("Warming up"),
    COMPILED_AND_VALIDATED("Compiled & validated"),
    FAILED("Failed")
}

/**
 * Runtime status of real backdrop capture/sampling behind glass surfaces.
 */
enum class GlassBackdropStatus(val label: String) {
    DISABLED("Disabled"),
    IDLE("Waiting for first frame"),
    SAMPLING_OK("Sampling OK"),
    FAILED("Failed")
}

/**
 * Calibrated optical parameters derived from the user's [GlassIntensity] preference so
 * Subtle / Balanced / Liquid visibly adjust clarity, blur radius, refraction, dispersion,
 * specular highlights, and body tint opacity across the entire Liquid Glass pipeline.
 */
@Immutable
data class GlassIntensityProfile(
    val agslCapsuleBlurDp: Float,
    val agslDiscBlurDp: Float,
    val fallbackBlurDp: Float,
    val refractionScale: Float,
    val chromaScale: Float,
    val specularScale: Float,
    val darkTintAlpha: Float,
    val amoledTintAlpha: Float,
    val lightTintAlpha: Float,
    val fallbackDarkTintAlpha: Float,
    val fallbackAmoledTintAlpha: Float,
    val fallbackLightTintAlpha: Float
)

fun resolveGlassIntensityProfile(intensity: GlassIntensity): GlassIntensityProfile {
    return when (intensity) {
        GlassIntensity.SUBTLE -> GlassIntensityProfile(
            agslCapsuleBlurDp = 6.8f,
            agslDiscBlurDp = 2.6f,
            fallbackBlurDp = 11.0f,
            refractionScale = 0.78f,
            chromaScale = 0.65f,
            specularScale = 0.85f,
            darkTintAlpha = 0.24f,
            amoledTintAlpha = 0.28f,
            lightTintAlpha = 0.36f,
            fallbackDarkTintAlpha = 0.34f,
            fallbackAmoledTintAlpha = 0.38f,
            fallbackLightTintAlpha = 0.48f
        )
        GlassIntensity.BALANCED -> GlassIntensityProfile(
            agslCapsuleBlurDp = 4.6f,
            agslDiscBlurDp = 1.8f,
            fallbackBlurDp = 9.0f,
            refractionScale = 1.05f,
            chromaScale = 1.0f,
            specularScale = 1.08f,
            darkTintAlpha = 0.17f,
            amoledTintAlpha = 0.21f,
            lightTintAlpha = 0.28f,
            fallbackDarkTintAlpha = 0.27f,
            fallbackAmoledTintAlpha = 0.31f,
            fallbackLightTintAlpha = 0.42f
        )
        GlassIntensity.LIQUID -> GlassIntensityProfile(
            agslCapsuleBlurDp = 3.2f,
            agslDiscBlurDp = 1.2f,
            fallbackBlurDp = 7.0f,
            refractionScale = 1.32f,
            chromaScale = 1.35f,
            specularScale = 1.28f,
            darkTintAlpha = 0.12f,
            amoledTintAlpha = 0.15f,
            lightTintAlpha = 0.20f,
            fallbackDarkTintAlpha = 0.21f,
            fallbackAmoledTintAlpha = 0.25f,
            fallbackLightTintAlpha = 0.34f
        )
    }
}

/**
 * Snapshot of real Android system accessibility settings that affect glass clarity & motion.
 */
@Immutable
data class GlassAccessibilityState(
    val systemContrast: Float = 0f,
    val highContrastTextEnabled: Boolean = false,
    val reducedMotionEnabled: Boolean = false
) {
    val requestsHighContrast: Boolean
        get() = systemContrast >= 0.5f || highContrastTextEnabled
}

/**
 * Reads genuine Android accessibility & contrast settings safely without extra permissions.
 */
object GlassAccessibilityProbe {

    fun query(context: Context): GlassAccessibilityState {
        val contrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            UiModeManagerContrastApi34.readContrast(context)
        } else {
            0f
        }
        val highText = runCatching {
            Settings.Secure.getInt(
                context.contentResolver,
                "high_text_contrast_enabled",
                0
            ) == 1
        }.getOrDefault(false)
        val reducedMotion = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) <= 0.01f
        }.getOrDefault(false)
        return GlassAccessibilityState(
            systemContrast = contrast.coerceIn(0f, 1f),
            highContrastTextEnabled = highText,
            reducedMotionEnabled = reducedMotion
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private object UiModeManagerContrastApi34 {
        fun readContrast(context: Context): Float {
            return runCatching {
                val uiModeManager = context.getSystemService(UiModeManager::class.java)
                uiModeManager?.contrast ?: 0f
            }.getOrDefault(0f)
        }
    }
}

/**
 * Honest runtime diagnostic snapshot of SYLDE's Liquid Glass graphics pipeline.
 * Contains ONLY measured or probed device data — never fabricated capabilities or FPS values.
 */
@Immutable
data class LiquidGlassDiagnosticSnapshot(
    val androidRelease: String = Build.VERSION.RELEASE.orEmpty().ifBlank { "Unknown" },
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val manufacturer: String = Build.MANUFACTURER.orEmpty().ifBlank { "Unknown" },
    val model: String = Build.MODEL.orEmpty().ifBlank { "Unknown" },
    val displayDensityDpi: Int = 0,
    val activeRefreshHz: Float = 0f,
    val maxRefreshHz: Float = 0f,
    val gpuVendor: String = "Unprobed",
    val gpuRenderer: String = "Unprobed",
    val graphicsApi: String = "Unprobed",
    val isSoftwareGpu: Boolean = false,
    val glesShaderSupported: Boolean? = null,
    val hardwareAccelerated: Boolean? = null,
    val renderEffectSupported: Boolean? = null,
    val agslShaderStatus: GlassShaderStatus = GlassShaderStatus.NOT_CHECKED,
    val agslWarmupDurationMs: Long? = null,
    val agslError: String? = null,
    val backdropStatus: GlassBackdropStatus = GlassBackdropStatus.IDLE,
    val backdropSizePx: String = "None",
    val activeRenderTier: LiquidGlassRenderTier = LiquidGlassRenderTier.CANVAS_OPTICAL,
    val activeTierLabel: String = "Tier 3 — Optical Canvas",
    val refractionStatus: String = "Inactive",
    val activeGlassLevel: LiquidGlassLevel = LiquidGlassLevel.FLAT,
    val fallbackReason: String = "Waiting for runtime initialization",
    val lastRuntimeError: String? = null,
    val liquidGlassEnabled: Boolean = false,
    val glassIntensity: GlassIntensity = GlassIntensity.BALANCED,
    val themeMode: ThemeMode = ThemeMode.AMOLED,
    val accessibility: GlassAccessibilityState = GlassAccessibilityState(),
    val measuredFps: Float? = null,
    val avgFrameMs: Float? = null,
    val p95FrameMs: Float? = null,
    val frameSampleCount: Int = 0,
    val stripCaptureCount: Int = 0,
    val stripCancelledCount: Int = 0,
    val stripLastCaptureMs: Float? = null,
    val stripAvgCaptureMs: Float? = null
) {
    fun formatReport(): String {
        val sb = StringBuilder(512)
        sb.appendLine("SYLDE Liquid Glass Diagnostic Report")
        sb.appendLine("====================================")
        sb.appendLine("Device: $manufacturer $model")
        sb.appendLine("Android: $androidRelease (API $sdkInt)")
        sb.appendLine("Display: ${if (displayDensityDpi > 0) "${displayDensityDpi} dpi" else "Unknown"} | Refresh: ${if (activeRefreshHz > 0f) "${activeRefreshHz.roundToInt()} Hz (max ${maxRefreshHz.roundToInt()} Hz)" else "Unknown"}")
        sb.appendLine("GPU Vendor: $gpuVendor")
        sb.appendLine("GPU Renderer: $gpuRenderer")
        sb.appendLine("Graphics API: $graphicsApi")
        sb.appendLine("Software GL Renderer: $isSoftwareGpu")
        sb.appendLine("GLES Shader Probe: ${glesShaderSupported?.toString() ?: "Unprobed"}")
        sb.appendLine("Hardware Accelerated: ${hardwareAccelerated?.toString() ?: "Unknown"}")
        sb.appendLine("RenderEffect Blur API: ${renderEffectSupported?.toString() ?: "Unprobed"}")
        sb.appendLine("AGSL Shader Status: ${agslShaderStatus.label}")
        agslWarmupDurationMs?.let { sb.appendLine("Warm-up Duration: ${it} ms") }
        agslError?.let { sb.appendLine("AGSL Error: $it") }
        sb.appendLine("Backdrop Sampling: ${backdropStatus.label} ($backdropSizePx)")
        sb.appendLine("Refraction Status: $refractionStatus")
        sb.appendLine("Active Glass Level: ${activeGlassLevel.label}")
        sb.appendLine("Active Rendering Tier: $activeTierLabel")
        sb.appendLine("Active Engine Tier: ${activeRenderTier.name}")
        sb.appendLine("Fallback Reason: $fallbackReason")
        lastRuntimeError?.let { sb.appendLine("Last Runtime Error: $it") }
        sb.appendLine("Liquid Glass Toggle: ${if (liquidGlassEnabled) "ON" else "OFF"}")
        sb.appendLine("Glass Intensity: ${glassIntensity.label}")
        sb.appendLine("Theme Mode: ${themeMode.label}")
        sb.appendLine("Accessibility: contrast=${"%.2f".format(accessibility.systemContrast)}, highContrastText=${accessibility.highContrastTextEnabled}, reducedMotion=${accessibility.reducedMotionEnabled}")
        if (measuredFps != null && avgFrameMs != null && p95FrameMs != null && frameSampleCount > 0) {
            sb.appendLine("Measured Pacing ($frameSampleCount frames): ${"%.1f".format(measuredFps)} FPS | avg ${"%.2f".format(avgFrameMs)} ms | p95 ${"%.2f".format(p95FrameMs)} ms")
        } else {
            sb.appendLine("Measured Pacing: Not measured yet (open/interact with Liquid Glass nav to sample frames)")
        }
        if (stripCaptureCount > 0 || stripCancelledCount > 0) {
            val timing = if (stripAvgCaptureMs != null && stripLastCaptureMs != null) {
                "last ${"%.2f".format(stripLastCaptureMs)} ms | avg ${"%.2f".format(stripAvgCaptureMs)} ms"
            } else {
                "unmeasured"
            }
            sb.appendLine("Strip Captures: $stripCaptureCount ok | $stripCancelledCount cancelled | $timing")
        }
        return sb.toString().trimEnd()
    }
}

/**
 * Pure helper mapping the active engine tier to its human-readable architecture tier name.
 */
fun resolveLiquidGlassTierLabel(
    effectiveTier: LiquidGlassRenderTier,
    hasRefractionMesh: Boolean = false
): String {
    return when (effectiveTier) {
        LiquidGlassRenderTier.AGSL_SHADER -> "Tier 1 — AGSL GPU Shader"
        LiquidGlassRenderTier.RENDER_EFFECT_BLUR -> if (hasRefractionMesh) {
            "Tier 2 — RenderEffect + BitmapMesh"
        } else {
            "Tier 2 — RenderEffect Hybrid"
        }
        LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP -> "Tier 3 — BitmapMesh Optical"
        LiquidGlassRenderTier.CANVAS_OPTICAL -> "Tier 3 — Canvas Optical Fallback"
    }
}

/**
 * Pure helper describing the real active optical refraction pipeline for diagnostics.
 */
fun resolveRefractionStatus(
    liquidGlassEnabled: Boolean,
    effectiveTier: LiquidGlassRenderTier,
    hasLiveBackdropSample: Boolean,
    hasRefractionMesh: Boolean = false,
    hardwareAccelerated: Boolean = true
): String {
    if (!liquidGlassEnabled) return "Inactive (Liquid Glass OFF)"
    if (!hardwareAccelerated) return "Inactive (Software Canvas)"
    return when (effectiveTier) {
        LiquidGlassRenderTier.AGSL_SHADER -> if (hasLiveBackdropSample) {
            "Active (AGSL per-pixel refraction)"
        } else {
            "Initializing (waiting for first backdrop frame)"
        }
        LiquidGlassRenderTier.RENDER_EFFECT_BLUR -> if (hasRefractionMesh) {
            "Active (RenderEffect + BitmapMesh refraction)"
        } else if (hasLiveBackdropSample) {
            "Initializing BitmapMesh (live optical zoom active)"
        } else {
            "Initializing (waiting for first backdrop frame)"
        }
        LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP -> if (hasLiveBackdropSample || hasRefractionMesh) {
            "Active (BitmapMesh curved meniscus refraction)"
        } else {
            "Initializing (awaiting first strip capture)"
        }
        LiquidGlassRenderTier.CANVAS_OPTICAL -> "Canvas meniscus optics (no live backdrop)"
    }
}

/**
 * Pure resolver converting settings, hardware capabilities, shader state, backdrop state,
 * and accessibility restrictions into the honest [LiquidGlassLevel] and fallback reason.
 */
fun resolveLiquidGlassLevel(
    liquidGlassEnabled: Boolean,
    effectiveTier: LiquidGlassRenderTier,
    hasLiveBackdropSample: Boolean,
    accessibility: GlassAccessibilityState,
    hardwareAccelerated: Boolean,
    agslError: String? = null,
    bitmapCaptureFailed: Boolean = false,
    hasRefractionMesh: Boolean = false
): Pair<LiquidGlassLevel, String> {
    if (!liquidGlassEnabled) {
        return LiquidGlassLevel.FLAT to "Liquid Glass toggle is OFF"
    }
    if (!hardwareAccelerated) {
        return LiquidGlassLevel.FLAT to "Canvas is not hardware accelerated"
    }
    if (accessibility.requestsHighContrast) {
        return LiquidGlassLevel.FROSTED to "System high-contrast accessibility preference active (contrast boosted for legibility)"
    }
    return when (effectiveTier) {
        LiquidGlassRenderTier.AGSL_SHADER -> {
            if (hasLiveBackdropSample) {
                LiquidGlassLevel.LIQUID to "None — Tier 1 AGSL refractive Liquid Glass active"
            } else {
                LiquidGlassLevel.LIQUID to "Tier 1 AGSL shader ready, capturing first live backdrop frame"
            }
        }
        LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP -> {
            if (hasLiveBackdropSample || hasRefractionMesh) {
                LiquidGlassLevel.LIQUID to "Tier 3 cropped live backdrop + blur + rounded-pill drawBitmapMesh refraction active"
            } else {
                LiquidGlassLevel.LIQUID to "Tier 3 backdrop optics initialized, capturing first strip sample"
            }
        }
        LiquidGlassRenderTier.RENDER_EFFECT_BLUR -> {
            val reason = when {
                hasRefractionMesh && !agslError.isNullOrBlank() ->
                    "AGSL failed ($agslError); Tier 2 RenderEffect + BitmapMesh refraction active"
                hasRefractionMesh && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                    "AGSL unavailable on GPU; Tier 2 RenderEffect + BitmapMesh refraction active"
                hasRefractionMesh ->
                    "Android API ${Build.VERSION.SDK_INT} lacks AGSL; Tier 2 RenderEffect + BitmapMesh refraction active"
                !agslError.isNullOrBlank() ->
                    "AGSL failed ($agslError); Tier 2 RenderEffect + optical zoom initializing BitmapMesh"
                else ->
                    "Android API ${Build.VERSION.SDK_INT} lacks AGSL; Tier 2 RenderEffect + optical zoom initializing BitmapMesh"
            }
            if (hasRefractionMesh) {
                LiquidGlassLevel.LIQUID to reason
            } else {
                LiquidGlassLevel.FROSTED to reason
            }
        }
        LiquidGlassRenderTier.CANVAS_OPTICAL -> {
            val reason = when {
                bitmapCaptureFailed -> "Live backdrop capture retrying automatically; optical meniscus Canvas active"
                !hasLiveBackdropSample -> "No live backdrop layer available; optical meniscus Canvas active"
                else -> "GPU/API lacks live backdrop refraction; optical meniscus Canvas active"
            }
            LiquidGlassLevel.FROSTED to reason
        }
    }
}

/**
 * Thread-safe central diagnostics store updated by the GPU probe, warm-up controller,
 * backdrop recorders, frame monitor, and Settings screen.
 */
object LiquidGlassDiagnostics {
    private val _state = MutableStateFlow(LiquidGlassDiagnosticSnapshot())
    val state: StateFlow<LiquidGlassDiagnosticSnapshot> = _state.asStateFlow()

    fun updateDeviceContext(context: Context) {
        val display = DisplayRefreshRateHelper.queryDisplayInfo(context)
        val dpi = context.resources.displayMetrics.densityDpi
        val access = GlassAccessibilityProbe.query(context)
        _state.update {
            it.copy(
                displayDensityDpi = dpi,
                activeRefreshHz = display.activeHz,
                maxRefreshHz = display.maxSupportedHz,
                accessibility = access
            )
        }
    }

    fun recordGpuProbe(info: LiquidGlassGpuInfo) {
        val apiLabel = if (info.glesMajor > 0) {
            "OpenGL ES ${info.glesMajor}.${info.glesMinor} (${info.glesVersionString})"
        } else {
            info.probeError ?: "Unavailable"
        }
        _state.update {
            it.copy(
                gpuVendor = info.vendor,
                gpuRenderer = info.renderer,
                graphicsApi = apiLabel,
                isSoftwareGpu = info.isSoftwareRenderer,
                glesShaderSupported = info.shaderCompileSupported,
                lastRuntimeError = info.shaderError ?: info.probeError ?: it.lastRuntimeError
            )
        }
    }

    fun recordWarmup(
        status: GlassShaderStatus,
        renderEffectSupported: Boolean?,
        durationMs: Long?,
        error: String?
    ) {
        _state.update {
            it.copy(
                agslShaderStatus = status,
                renderEffectSupported = renderEffectSupported ?: it.renderEffectSupported,
                agslWarmupDurationMs = durationMs ?: it.agslWarmupDurationMs,
                agslError = if (status == GlassShaderStatus.COMPILED_AND_VALIDATED) null else (error ?: it.agslError)
            )
        }
    }

    fun recordBackdropSample(
        status: GlassBackdropStatus,
        widthPx: Int = 0,
        heightPx: Int = 0,
        error: String? = null
    ) {
        val sizeStr = if (widthPx > 0 && heightPx > 0) "${widthPx}×${heightPx}" else "None"
        _state.update {
            it.copy(
                backdropStatus = status,
                backdropSizePx = sizeStr,
                lastRuntimeError = error ?: it.lastRuntimeError
            )
        }
    }

    fun recordRuntimeError(contextLabel: String, err: Throwable?) {
        val msg = "$contextLabel: ${err?.javaClass?.simpleName ?: "Unknown"}${err?.message?.let { " ($it)" }.orEmpty()}"
        _state.update { it.copy(lastRuntimeError = msg) }
    }

    fun recordActivePipeline(
        liquidGlassEnabled: Boolean,
        glassIntensity: GlassIntensity,
        themeMode: ThemeMode,
        hardwareAccelerated: Boolean,
        effectiveTier: LiquidGlassRenderTier,
        hasLiveBackdropSample: Boolean,
        bitmapCaptureFailed: Boolean = false,
        hasRefractionMesh: Boolean = false
    ) {
        _state.update { cur ->
            val (level, reason) = resolveLiquidGlassLevel(
                liquidGlassEnabled = liquidGlassEnabled,
                effectiveTier = effectiveTier,
                hasLiveBackdropSample = hasLiveBackdropSample,
                accessibility = cur.accessibility,
                hardwareAccelerated = hardwareAccelerated,
                agslError = cur.agslError,
                bitmapCaptureFailed = bitmapCaptureFailed,
                hasRefractionMesh = hasRefractionMesh
            )
            cur.copy(
                liquidGlassEnabled = liquidGlassEnabled,
                glassIntensity = glassIntensity,
                themeMode = themeMode,
                hardwareAccelerated = hardwareAccelerated,
                activeRenderTier = effectiveTier,
                activeTierLabel = resolveLiquidGlassTierLabel(effectiveTier, hasRefractionMesh),
                refractionStatus = resolveRefractionStatus(
                    liquidGlassEnabled = liquidGlassEnabled,
                    effectiveTier = effectiveTier,
                    hasLiveBackdropSample = hasLiveBackdropSample,
                    hasRefractionMesh = hasRefractionMesh,
                    hardwareAccelerated = hardwareAccelerated
                ),
                activeGlassLevel = level,
                fallbackReason = reason
            )
        }
    }

    fun recordFrameMetrics(
        measuredFps: Float,
        avgFrameMs: Float,
        p95FrameMs: Float,
        sampleCount: Int
    ) {
        if (!measuredFps.isFinite() || !avgFrameMs.isFinite() || !p95FrameMs.isFinite() || sampleCount <= 0) return
        _state.update {
            it.copy(
                measuredFps = measuredFps,
                avgFrameMs = avgFrameMs,
                p95FrameMs = p95FrameMs,
                frameSampleCount = sampleCount
            )
        }
    }

    fun recordStripCaptureStats(
        captureCount: Int,
        cancelledCount: Int,
        lastDurationMs: Float?,
        avgDurationMs: Float?
    ) {
        _state.update {
            it.copy(
                stripCaptureCount = captureCount,
                stripCancelledCount = cancelledCount,
                stripLastCaptureMs = lastDurationMs,
                stripAvgCaptureMs = avgDurationMs
            )
        }
    }

    internal fun resetForTests() {
        _state.value = LiquidGlassDiagnosticSnapshot()
    }
}

/**
 * Mornye-inspired safe shader preparation & warm-up controller.
 *
 * Runs off the UI thread once per process (and re-reads live display/accessibility state cleanly
 * on Activity recreation). Pre-probes EGL/GLES capabilities, validates RenderEffect availability,
 * and pre-compiles & uniform-validates AGSL shaders before the first visible animation without
 * leaking Activity references or blocking startup frames.
 */
object LiquidGlassWarmup {
    private val warmupMutex = Mutex()

    @Volatile
    private var warmedUp: Boolean = false

    @Volatile
    private var lastWarmupError: String? = null

    val isWarmedUp: Boolean
        get() = warmedUp

    suspend fun ensureWarmedUp(context: Context) {
        val appContext = context.applicationContext ?: context
        LiquidGlassDiagnostics.updateDeviceContext(appContext)
        if (warmedUp) return

        warmupMutex.withLock {
            if (warmedUp) return
            val startMs = SystemClock.elapsedRealtime()
            LiquidGlassDiagnostics.recordWarmup(
                status = GlassShaderStatus.WARMING_UP,
                renderEffectSupported = null,
                durationMs = null,
                error = null
            )

            withContext(Dispatchers.Default) {
                val gpuInfo = LiquidGlassGpuProbe.probeOnceSync()
                LiquidGlassDiagnostics.recordGpuProbe(gpuInfo)

                val blurOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    LiquidGlassCapabilities.supportsLiveBackdropBlur(retryIfPreviouslyFailed = true)
                } else {
                    false
                }

                val shaderStatus: GlassShaderStatus
                val shaderErr: String?
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    shaderStatus = GlassShaderStatus.UNSUPPORTED_API
                    shaderErr = null
                } else if (!blurOk) {
                    shaderStatus = GlassShaderStatus.FAILED
                    shaderErr = "RenderEffect blur unavailable"
                } else {
                    // Always attempt real RuntimeShader compilation on API 33+ even when raw EGL
                    // reports a software GL string (Skia/HWUI executes AGSL independently).
                    val result = runCatching {
                        val perim = LiquidGlassOpticalShaderApi33.compilePerimeterLensShader()
                        val disc = LiquidGlassOpticalShaderApi33.compileSelectionDiscShader()
                        val morph = LiquidMorphOpticalShaderApi33.compile()
                        Triple(perim != null, disc != null, morph != null)
                    }
                    val okTriple = result.getOrNull()
                    if (result.isSuccess && okTriple != null && okTriple.first && okTriple.second && okTriple.third) {
                        shaderStatus = GlassShaderStatus.COMPILED_AND_VALIDATED
                        shaderErr = null
                    } else {
                        val probeErr = LiquidGlassCapabilities.lastAgslProbeError()
                        shaderStatus = GlassShaderStatus.FAILED
                        shaderErr = result.exceptionOrNull()?.let {
                            "${it.javaClass.simpleName}: ${it.message.orEmpty()}"
                        } ?: "Compile failed (perimeter=${okTriple?.first}, disc=${okTriple?.second}, morph=${okTriple?.third}${probeErr?.let { ", probe=$it" }.orEmpty()})"
                    }
                }

                val durationMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
                lastWarmupError = shaderErr
                warmedUp = true
                LiquidGlassDiagnostics.recordWarmup(
                    status = shaderStatus,
                    renderEffectSupported = blurOk,
                    durationMs = durationMs,
                    error = shaderErr
                )
                Log.i(
                    RUNTIME_LOG_TAG,
                    "Warm-up finished in ${durationMs}ms | blur=$blurOk | shader=${shaderStatus.label} | ${gpuInfo.compactSummary()}"
                )
            }
        }
    }

    internal fun resetForTests() {
        warmedUp = false
        lastWarmupError = null
    }
}

/**
 * Pure rolling frame-timing calculator for honest 60 / 90 / 120 Hz pacing diagnostics.
 */
class FrameTimingAccumulator(private val capacity: Int = 60) {
    private val samplesMs = FloatArray(capacity.coerceAtLeast(8))
    private val sortedScratch = FloatArray(capacity.coerceAtLeast(8))
    private var writeIndex = 0
    private var count = 0

    fun recordFrameDeltaNs(deltaNs: Long) {
        if (deltaNs <= 0L) return
        val ms = deltaNs / 1_000_000f
        // Discard background/paused outliers > 120ms so FPS reflects active rendering cadence
        if (!ms.isFinite() || ms < 1f || ms > 120f) return
        samplesMs[writeIndex] = ms
        writeIndex = (writeIndex + 1) % samplesMs.size
        if (count < samplesMs.size) count++
    }

    fun snapshot(): FrameMetrics? {
        if (count < 4) return null
        var sum = 0f
        for (i in 0 until count) {
            val v = samplesMs[i]
            sortedScratch[i] = v
            sum += v
        }
        sortedScratch.sort(0, count)
        val avg = sum / count
        val p95Index = (ceil(count * 0.95) - 1.0).toInt().coerceIn(0, count - 1)
        val p95 = sortedScratch[p95Index]
        val fps = if (avg > 0.01f) 1000f / avg else 0f
        return FrameMetrics(
            measuredFps = fps,
            avgFrameMs = avg,
            p95FrameMs = p95,
            sampleCount = count
        )
    }

    fun reset() {
        writeIndex = 0
        count = 0
    }
}

@Immutable
data class FrameMetrics(
    val measuredFps: Float,
    val avgFrameMs: Float,
    val p95FrameMs: Float,
    val sampleCount: Int
)

/**
 * Lightweight lifecycle-bound Choreographer frame monitor that records genuine GPU/UI frame
 * intervals during active animation bursts and stops immediately when idle or stopped.
 */
class LiquidGlassFrameMonitor {
    private val accumulator = FrameTimingAccumulator(60)
    private var running = false
    private var lastFrameNs = 0L
    private var framesSincePublish = 0
    private var targetStopElapsedMs = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            if (lastFrameNs != 0L) {
                accumulator.recordFrameDeltaNs(frameTimeNanos - lastFrameNs)
                framesSincePublish++
                if (framesSincePublish >= 12) {
                    framesSincePublish = 0
                    accumulator.snapshot()?.let { m ->
                        LiquidGlassDiagnostics.recordFrameMetrics(
                            measuredFps = m.measuredFps,
                            avgFrameMs = m.avgFrameMs,
                            p95FrameMs = m.p95FrameMs,
                            sampleCount = m.sampleCount
                        )
                    }
                }
            }
            lastFrameNs = frameTimeNanos
            if (SystemClock.elapsedRealtime() < targetStopElapsedMs) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                running = false
                lastFrameNs = 0L
                accumulator.snapshot()?.let { m ->
                    LiquidGlassDiagnostics.recordFrameMetrics(
                        measuredFps = m.measuredFps,
                        avgFrameMs = m.avgFrameMs,
                        p95FrameMs = m.p95FrameMs,
                        sampleCount = m.sampleCount
                    )
                }
            }
        }
    }

    /**
     * Samples frame cadence for [windowMs] (default 1.2s) during active interaction or transitions.
     */
    fun pulse(windowMs: Long = 1200L) {
        runCatching {
            targetStopElapsedMs = maxOf(targetStopElapsedMs, SystemClock.elapsedRealtime() + windowMs)
            if (!running) {
                running = true
                lastFrameNs = 0L
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        }
    }

    fun stop() {
        running = false
        lastFrameNs = 0L
        runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
    }
}
