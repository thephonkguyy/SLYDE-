package com.example.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.navigation.BottomNavTab
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Substantial, balanced floating pill dimensions (all interactive targets strictly >= 48.dp)
private val CAPSULE_HEIGHT = 66.dp
private val CAPSULE_CORNER = 33.dp
private val CAPSULE_INNER_PADDING = 4.dp
private val SWIPE_CLEAR_SIZE = 64.dp
private val MAX_INDICATOR_WIDTH = 78.dp
private val NAV_CAPSULE_SWIPE_GAP = 12.dp

// Calm, controlled settle curve for subtle optical transitions
private val LiquidGlassEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Refined blue/cyan active accent harmonized with the current theme primary color.
 */
internal fun resolveLiquidAccent(primary: Color, isDark: Boolean): Color {
    val cyanTarget = if (isDark) Color(0xFF56CCF2) else Color(0xFF0088C6)
    return lerp(primary, cyanTarget, if (isDark) 0.42f else 0.36f)
}

/**
 * AGSL Optical Magnifying Lens shader (API 33+).
 *
 * Design principles:
 *  - Clean, calm, crystal-clear center with subtle isotropic whole-lens magnification
 *    and a soft optical focal swell around the active tab (zero droplets/bubbles in center).
 *  - Water-drop meniscus refraction, corner thickening, spectral edge dispersion,
 *    subtle deep-glass rim absorption, and tiny curved upper/lower liquid specular
 *    highlights restricted STRICTLY to the outer rounded perimeter.
 *  - Soft traveling liquid ripple along the perimeter when switching tabs or pressing.
 */
internal const val LIQUID_GLASS_PERIMETER_LENS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float cornerRadius;
uniform float rimPx;
uniform float rimRefractionPx;
uniform float rimChromaPx;
uniform float focusX;
uniform float focusMagStrength;
uniform float rippleOriginX;
uniform float ripplePhase;
uniform float rippleStrength;
uniform float isDark;

half4 main(float2 fragCoord) {
    float2 halfSize = size * 0.5;
    float2 p = fragCoord - halfSize;
    float r = max(min(cornerRadius, min(halfSize.x, halfSize.y)), 1.0);
    float2 q = abs(p) - (halfSize - float2(r));
    float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;

    // Analytic outward unit normal along the exact rounded pill / circle contour
    float2 qPos = max(q, float2(0.0));
    float qLen = length(qPos);
    float2 rawNormal = (qLen > 0.0001)
        ? (qPos / qLen)
        : ((q.x > q.y) ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 sgn = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    float2 normal = rawNormal * sgn;

    // Distance inward from the rounded glass boundary
    float distIn = max(-d, 0.0);
    float safeRim = max(rimPx, 1.0);
    float edgeBand = 1.0 - smoothstep(0.0, safeRim, distIn);

    // Corner/end-cap curvature weighting (thicker liquid lens feel at rounded corners)
    float cornerFactor = clamp(smoothstep(0.0, r * 0.65, q.x), 0.0, 1.0);

    // Soft traveling liquid ripple restricted strictly to the outer perimeter band
    float perimDist = abs(fragCoord.x - rippleOriginX) / max(size.x, 1.0);
    float waveFront = ripplePhase * 0.88;
    float rw = (perimDist - waveFront) / 0.14;
    float rippleWave = exp(-(rw * rw)) * rippleStrength * (1.0 - ripplePhase);
    float edgeRipple = rippleWave * edgeBand;

    // Whole-pill optical magnifying lens: nearly undistorted center, subtle pull near curved rim
    float2 lensMagBase = float2(-p.x * 0.012, -p.y * 0.020);
    // Gentle focal magnification softly following the active tab (no inner ring or bubble)
    float2 fDelta = fragCoord - float2(focusX, halfSize.y);
    float2 fNorm = fDelta / float2(max(halfSize.y * 1.65, 1.0), max(halfSize.y * 1.30, 1.0));
    float focusField = exp(-dot(fNorm, fNorm)) * focusMagStrength;
    float2 focusMag = -fDelta * (0.022 * focusField);

    // Edge-only water-drop meniscus bending (light pulls sharply inward at the curved lip)
    float rimCurve = edgeBand * edgeBand * (1.0 + 0.32 * cornerFactor + 0.50 * rippleWave);
    float2 edgeRefract = -normal * (rimCurve * rimRefractionPx);

    float2 sampleBase = fragCoord + lensMagBase + focusMag + edgeRefract;

    // Delicate chromatic dispersion EXCLUSIVELY inside the thin water-drop rim
    float chromaWeight = edgeBand * edgeBand * (1.0 + 0.45 * cornerFactor + 0.35 * rippleWave);
    float2 dispDir = normal * (chromaWeight * rimChromaPx);
    // Clamp strictly to valid texel centers [0.5, size - 0.5] across all mobile GPU drivers
    float2 safeSize = max(size, float2(1.0));
    float2 clampMin = float2(0.5);
    float2 clampMax = max(safeSize - float2(0.5), clampMin);

    half4 cR = content.eval(clamp(sampleBase + dispDir, clampMin, clampMax));
    half4 cG = content.eval(clamp(sampleBase, clampMin, clampMax));
    half4 cB = content.eval(clamp(sampleBase - dispDir, clampMin, clampMax));
    float3 rgb = float3(float(cR.r), float(cG.g), float(cB.b));

    // Natural optical clarity & modest contrast (FP32 avoids FP16 banding on mobile GPUs)
    float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
    rgb = mix(float3(luma), rgb, 1.10);

    // Subtle internal glass thickness absorption just inside the curved perimeter
    // Reduced on dark/AMOLED OLED backgrounds so refraction never merges into a dark slab
    float tDepth = (distIn - safeRim * 0.46) / max(safeRim * 0.24, 1.0);
    float thicknessBand = exp(-(tDepth * tDepth));
    rgb *= 1.0 - thicknessBand * mix(0.04, 0.085, isDark);

    // Tiny curved liquid specular highlights ONLY along upper and lower outer glass edges
    // Scaled relative to density-aware safeRim for consistent delicacy on all screen DPIs
    float lipPeak = safeRim * 0.10;
    float lipEnd = safeRim * 0.34;
    float lipProfile = smoothstep(0.0, lipPeak, distIn) * (1.0 - smoothstep(lipPeak, lipEnd, distIn));
    float upperArc = pow(max(-normal.y, 0.0001), 1.65) * (0.65 + 0.35 * cornerFactor);
    float lowerArc = pow(max(normal.y, 0.0001), 1.95) * (0.42 + 0.32 * cornerFactor);

    // Delicate off-axis corner glint mimicking water tension wrapping around rounded ends
    float2 keyDir = normalize(float2(-0.38, -0.92));
    float fresnelKey = pow(max(dot(normal, keyDir), 0.0001), 3.0) * lipProfile;
    float fresnelBounce = pow(max(-dot(normal, keyDir), 0.0001), 3.4) * lipProfile * 0.52;

    float edgeHighlight = ((upperArc + lowerArc * 0.68) * lipProfile * mix(0.24, 0.28, isDark))
        + ((fresnelKey + fresnelBounce) * mix(0.22, 0.26, isDark));

    // Soft cool cyan/white caustic crest riding the traveling perimeter ripple
    float3 rippleCaustic = float3(0.74, 0.92, 1.0) * (edgeRipple * lipProfile * mix(0.24, 0.28, isDark));

    rgb = clamp(rgb + float3(edgeHighlight) + rippleCaustic, float3(0.0), float3(1.0));
    return half4(half3(rgb), half(1.0));
}
"""

/**
 * Dedicated AGSL Precision Optical Magnifying Lens shader for the circular selection disc (API 33+).
 *
 * Seven carefully restrained optical layers:
 *  1. Crystal-clear transparent optical base sampling the live backdrop (2.dp micro-blur).
 *  2. True convex radial magnification — gentle at the calm center, noticeably stronger
 *     toward the curved perimeter so the lens feels deep and physically curved.
 *  3. Curved edge refraction with tiny organic angle-dependent variations around the
 *     circumference (plus subtle leading/trailing deformation while gliding between tabs).
 *  4. Thin liquid-water meniscus band with delicate spectral dispersion ONLY on the rim.
 *  5. Total-internal-reflection edge-thickness darkening giving physical glass volume.
 *  6. Broken, curved Fresnel specular arcs (never a continuous bright white border).
 *  7. Soft cyan/teal selected-state caustic lighting woven into the thin outer edge.
 *
 * Zero bubbles, droplets, noise, or heavy reflections across the center.
 */
internal const val SELECTION_DISC_OPTICAL_LENS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float rimPx;
uniform float edgeRefractPx;
uniform float chromaPx;
uniform float motionSpeed;
uniform float motionDir;
uniform float isDark;
uniform float3 accentColor;
uniform float preserveAlpha;

half4 main(float2 fragCoord) {
    float2 halfSize = size * 0.5;
    float2 p = fragCoord - halfSize;

    // Exact rounded-capsule / circle SDF for the selection disc
    float r = max(min(halfSize.x, halfSize.y), 1.0);
    float straight = max(halfSize.x - r, 0.0);
    float2 q = float2(max(abs(p.x) - straight, 0.0), abs(p.y));
    float d = length(q) - r;

    // Outward unit normal along the disc contour
    float qLen = length(q);
    float2 rawNormal = (qLen > 0.0001) ? (q / qLen) : float2(0.0, 1.0);
    float2 sgn = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    float2 normal = rawNormal * sgn;

    // Circumferential angle for tiny natural liquid-surface-tension variations
    float pLen = length(p);
    float theta = (pLen > 0.001) ? atan(p.y, p.x) : 0.0;
    float rippleVar = 1.0
        + 0.14 * sin(theta * 3.0 + motionDir * 1.45)
        + 0.07 * cos(theta * 5.0 - motionDir * 0.90)
        + 0.16 * motionSpeed * sin(theta * 2.0 + motionDir * 1.6);

    float distIn = max(-d, 0.0);
    float safeRim = max(rimPx, 1.0);
    float edgeBand = 1.0 - smoothstep(0.0, safeRim, distIn);

    // Normalized radial position inside the lens (0 center -> 1 outer perimeter)
    float2 pNorm = p / max(halfSize, float2(1.0));
    float rNorm = clamp(length(pNorm), 0.0, 1.0);
    float r2 = rNorm * rNorm;

    // Precision convex magnification: almost distortion-free center, subtle edge-focused bending
    float r4 = r2 * r2;
    float magFactor = 0.014 + 0.042 * r4 * (0.85 + 0.15 * rippleVar);
    float2 magOffset = -p * magFactor;

    // Water-drop perimeter meniscus bending (sharpest light curve right at the rim)
    float meniscusCurve = edgeBand * edgeBand * rippleVar;
    float2 edgeRefract = -normal * (meniscusCurve * edgeRefractPx * (1.0 + 0.18 * motionSpeed));

    float2 sampleBase = fragCoord + magOffset + edgeRefract;

    // Delicate spectral chromatic dispersion strictly inside the thin meniscus edge
    float2 dispDir = normal * (edgeBand * edgeBand * chromaPx * rippleVar);
    // Clamp strictly to valid texel centers [0.5, size - 0.5] across all mobile GPU drivers
    float2 safeSize = max(size, float2(1.0));
    float2 clampMin = float2(0.5);
    float2 clampMax = max(safeSize - float2(0.5), clampMin);

    half4 cR = content.eval(clamp(sampleBase + dispDir, clampMin, clampMax));
    half4 cG = content.eval(clamp(sampleBase, clampMin, clampMax));
    half4 cB = content.eval(clamp(sampleBase - dispDir, clampMin, clampMax));

    // When refracting the crisp icon layer directly inside the moving lens,
    // preserve premultiplied transparency and avoid hazy backdrop darkening/glow.
    if (preserveAlpha > 0.5) {
        float outA = clamp(max(float(cG.a), max(float(cR.a), float(cB.a))), 0.0, 1.0);
        if (outA <= 0.001) {
            return half4(0.0);
        }
        float3 iconRgb = clamp(float3(float(cR.r), float(cG.g), float(cB.b)), float3(0.0), float3(outA));
        float iLuma = dot(iconRgb, float3(0.2126, 0.7152, 0.0722));
        iconRgb = clamp(mix(float3(iLuma), iconRgb, 1.14), float3(0.0), float3(outA));
        float lipPeakI = safeRim * 0.10;
        float lipEndI = safeRim * 0.34;
        float lipI = smoothstep(0.0, lipPeakI, distIn) * (1.0 - smoothstep(lipPeakI, lipEndI, distIn));
        float2 keyDirI = normalize(float2(-0.46, -0.89));
        float arcI = pow(max(dot(normal, keyDirI), 0.0001), 3.2) * lipI;
        iconRgb = clamp(iconRgb + float3(arcI * 0.22) * outA, float3(0.0), float3(outA));
        return half4(half3(iconRgb), half(outA));
    }

    float3 rgb = float3(float(cR.r), float(cG.g), float(cB.b));

    // Subtle clarity boost through the optical glass centerpiece (FP32 avoids FP16 banding on mobile GPUs)
    float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
    rgb = mix(float3(luma), rgb, 1.16);

    // Very subtle internal depth (slightly richer curved edge thickness than crystal-clear center)
    float tThick = (distIn - safeRim * 0.42) / max(safeRim * 0.25, 1.0);
    float thickBand = exp(-(tThick * tThick));
    float innerDepth = 0.03 * r2;
    rgb *= 1.0 - thickBand * mix(0.07, 0.18, isDark) - innerDepth * mix(0.4, 1.0, isDark);

    // Thin curved meniscus lip profile (peaks ~1.2dp inside boundary, fades cleanly to 0)
    float lipPeak = safeRim * 0.10;
    float lipEnd = safeRim * 0.34;
    float lip = smoothstep(0.0, lipPeak, distIn) * (1.0 - smoothstep(lipPeak, lipEnd, distIn));

    // Broken, curved Fresnel highlights (NO continuous bright white ring)
    float2 keyDir = normalize(float2(-0.46, -0.89));
    float ndl = dot(normal, keyDir);
    float arcTop = pow(max(ndl, 0.0001), 3.6) * lip * (0.85 + 0.15 * rippleVar);
    float arcBot = pow(max(-ndl, 0.0001), 4.2) * lip * 0.56 * (0.85 + 0.15 * rippleVar);
    // Faint tangential grazing Fresnel along curved left/right shoulders during motion
    float graze = pow(max(1.0 - abs(normal.y), 0.0001), 3.2) * lip * (0.14 + 0.18 * motionSpeed);

    // Subtle refractive caustic accent woven delicately into the outer water meniscus
    float causticArc = pow(max(-ndl, 0.0001), 2.4) * edgeBand * (1.0 - smoothstep(0.0, safeRim * 0.65, distIn));
    float3 accentLight = accentColor * ((causticArc * 0.16 + graze * 0.34) * mix(0.75, 0.92, isDark));

    float specWhite = (arcTop * 0.50 + arcBot * 0.30 + graze * 0.14) * mix(0.95, 0.90, isDark);
    rgb = clamp(rgb + float3(specWhite) + accentLight, float3(0.0), float3(1.0));

    // Soft center luminosity whisper so active icon pops cleanly without any milky haze
    float centerGlow = (1.0 - r2) * mix(0.045, 0.055, isDark);
    rgb = clamp(rgb + float3(centerGlow), float3(0.0), float3(1.0));

    return half4(half3(rgb), half(1.0));
}
"""

/**
 * Lightweight non-Snapshot lifecycle coordination state between the backdrop recorder
 * and its Liquid Glass consumers so sampling never races with recording or teardown.
 */
class BackdropLayerState {
    // Draw-phase Snapshot counter incremented strictly on isReady edge transitions so consumers
    // whose display list was first recorded while isReady == false re-draw immediately once ready,
    // with zero recompositions and zero frame loops.
    internal var readyVersion by mutableIntStateOf(0)
        private set

    @Volatile
    var isReady: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                readyVersion++
            }
        }

    @Volatile
    var isRecording: Boolean = false

    // Non-Snapshot pulse emitted when the backdrop redraws so Android 10–11 cropped-strip
    // capture refreshes cleanly without triggering Compose Snapshot writes during draw.
    private val _contentUpdatedFlow = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val contentUpdatedFlow: SharedFlow<Unit> = _contentUpdatedFlow.asSharedFlow()

    fun notifyContentUpdated() {
        _contentUpdatedFlow.tryEmit(Unit)
    }

    fun reset() {
        isReady = false
        isRecording = false
    }
}

internal data class PerimeterLensState(
    val focusX: Float = 0f,
    val focusMagStrength: Float = 1f,
    val rippleOriginX: Float = 0f,
    val ripplePhase: Float = 1f,
    val rippleStrength: Float = 0f
)

internal fun Float.safeFinite(fallback: Float = 0f): Float =
    if (isFinite()) this else fallback

internal fun Float.safeRoundToInt(fallback: Int = 0): Int =
    if (isFinite()) roundToInt() else fallback

internal interface BackdropBlurHandle
internal interface OpticalShaderHandle

/**
 * Isolated API 31+ RenderEffect helper so ART on Android 11 (API 30) and older never verifies
 * or resolves unavailable `android.graphics.RenderEffect` classes inside composables.
 */
private const val LIQUID_GLASS_NAV_LOG_TAG = "LiquidGlass"

@RequiresApi(Build.VERSION_CODES.S)
internal object LiquidGlassRenderEffectApi31 {
    class BlurHandle(val effect: RenderEffect) : BackdropBlurHandle

    @Volatile
    private var loggedBlurError = false

    @Volatile
    private var loggedVibranceError = false

    fun createBlur(blurRadiusPx: Float): BackdropBlurHandle? {
        val safeRadius = blurRadiusPx.safeFinite(0f).coerceAtMost(160f)
        if (safeRadius <= 0f) return null
        return runCatching {
            BlurHandle(RenderEffect.createBlurEffect(safeRadius, safeRadius, Shader.TileMode.CLAMP))
        }.onFailure { err ->
            if (!loggedBlurError) {
                loggedBlurError = true
                Log.w(LIQUID_GLASS_NAV_LOG_TAG, "createBlur failed (radius=$safeRadius)", err)
            }
        }.getOrNull()
    }

    fun createVibranceBlurChain(
        blurHandle: BackdropBlurHandle?,
        saturation: Float
    ): ComposeRenderEffect? {
        val blur = (blurHandle as? BlurHandle)?.effect ?: return null
        val safeSat = saturation.safeFinite(1f).coerceAtLeast(0f)
        return runCatching {
            val matrix = ColorMatrix().apply { setSaturation(safeSat) }
            val vibrance = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix))
            RenderEffect.createChainEffect(vibrance, blur).asComposeRenderEffect()
        }.onFailure { err ->
            if (!loggedVibranceError) {
                loggedVibranceError = true
                Log.w(LIQUID_GLASS_NAV_LOG_TAG, "createVibranceBlurChain failed", err)
            }
        }.getOrNull()
    }
}

/**
 * Isolated API 33+ RuntimeShader helper so ART on Android 11–12L (API 30–32) never verifies
 * or resolves unavailable `android.graphics.RuntimeShader` classes inside composables.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object LiquidGlassOpticalShaderApi33 {
    class ShaderHandle(val shader: RuntimeShader) : OpticalShaderHandle

    @Volatile
    private var loggedDiscCompileError = false

    @Volatile
    private var loggedPerimeterCompileError = false

    @Volatile
    private var loggedDiscEffectError = false

    @Volatile
    private var loggedIconEffectError = false

    @Volatile
    private var loggedPerimeterEffectError = false

    fun compileSelectionDiscShader(): OpticalShaderHandle? {
        return runCatching {
            ShaderHandle(RuntimeShader(SELECTION_DISC_OPTICAL_LENS_SHADER))
        }.onFailure { err ->
            if (!loggedDiscCompileError) {
                loggedDiscCompileError = true
                Log.w(LIQUID_GLASS_NAV_LOG_TAG, "Selection disc AGSL compile failed", err)
            }
        }.getOrNull()
    }

    fun compilePerimeterLensShader(): OpticalShaderHandle? {
        return runCatching {
            ShaderHandle(RuntimeShader(LIQUID_GLASS_PERIMETER_LENS_SHADER))
        }.onFailure { err ->
            if (!loggedPerimeterCompileError) {
                loggedPerimeterCompileError = true
                Log.w(LIQUID_GLASS_NAV_LOG_TAG, "Perimeter lens AGSL compile failed", err)
            }
        }.getOrNull()
    }

    fun buildSelectionDiscLensEffect(
        blurHandle: BackdropBlurHandle?,
        shaderHandle: OpticalShaderHandle?,
        widthPx: Int,
        heightPx: Int,
        rimPx: Float,
        edgeRefractPx: Float,
        chromaPx: Float,
        motionSpeed: Float,
        motionDir: Float,
        isDark: Boolean,
        accentColor: Color
    ): ComposeRenderEffect? {
        val blur = (blurHandle as? LiquidGlassRenderEffectApi31.BlurHandle)?.effect ?: return null
        val shader = (shaderHandle as? ShaderHandle)?.shader ?: return null
        if (widthPx <= 0 || heightPx <= 0) return null
        return runCatching {
            shader.setFloatUniform("size", widthPx.toFloat(), heightPx.toFloat())
            shader.setFloatUniform("rimPx", rimPx.safeFinite(1f).coerceAtLeast(1f))
            shader.setFloatUniform("edgeRefractPx", edgeRefractPx.safeFinite(0f).coerceAtLeast(0f))
            shader.setFloatUniform("chromaPx", chromaPx.safeFinite(0f).coerceAtLeast(0f))
            shader.setFloatUniform("motionSpeed", motionSpeed.safeFinite(0f).coerceIn(0f, 1f))
            shader.setFloatUniform("motionDir", motionDir.safeFinite(0f).coerceIn(-1f, 1f))
            shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
            shader.setFloatUniform(
                "accentColor",
                accentColor.red.safeFinite(0f).coerceIn(0f, 1f),
                accentColor.green.safeFinite(0f).coerceIn(0f, 1f),
                accentColor.blue.safeFinite(0f).coerceIn(0f, 1f)
            )
            shader.setFloatUniform("preserveAlpha", 0f)
            val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
            RenderEffect.createChainEffect(lensEffect, blur).asComposeRenderEffect()
        }.onFailure { err ->
            if (!loggedDiscEffectError) {
                loggedDiscEffectError = true
                Log.w(LIQUID_GLASS_NAV_LOG_TAG, "buildSelectionDiscLensEffect failed (${widthPx}x${heightPx})", err)
            }
        }.getOrNull()
    }

    fun buildSelectionDiscIconLensEffect(
        shaderHandle: OpticalShaderHandle?,
        widthPx: Int,
        heightPx: Int,
        rimPx: Float,
        edgeRefractPx: Float,
        chromaPx: Float,
        motionSpeed: Float,
        motionDir: Float,
        isDark: Boolean,
        accentColor: Color
    ): ComposeRenderEffect? {
        val shader = (shaderHandle as? ShaderHandle)?.shader ?: return null
        if (widthPx <= 0 || heightPx <= 0) return null
        return runCatching {
            shader.setFloatUniform("size", widthPx.toFloat(), heightPx.toFloat())
            shader.setFloatUniform("rimPx", rimPx.safeFinite(1f).coerceAtLeast(1f))
            shader.setFloatUniform("edgeRefractPx", edgeRefractPx.safeFinite(0f).coerceAtLeast(0f))
            shader.setFloatUniform("chromaPx", chromaPx.safeFinite(0f).coerceAtLeast(0f))
            shader.setFloatUniform("motionSpeed", motionSpeed.safeFinite(0f).coerceIn(0f, 1f))
            shader.setFloatUniform("motionDir", motionDir.safeFinite(0f).coerceIn(-1f, 1f))
            shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
            shader.setFloatUniform(
                "accentColor",
                accentColor.red.safeFinite(0f).coerceIn(0f, 1f),
                accentColor.green.safeFinite(0f).coerceIn(0f, 1f),
                accentColor.blue.safeFinite(0f).coerceIn(0f, 1f)
            )
            shader.setFloatUniform("preserveAlpha", 1f)
            RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }.onFailure { err ->
            if (!loggedIconEffectError) {
                loggedIconEffectError = true
                Log.w(LIQUID_GLASS_NAV_LOG_TAG, "buildSelectionDiscIconLensEffect failed (${widthPx}x${heightPx})", err)
            }
        }.getOrNull()
    }

    fun buildPerimeterLensEffect(
        blurHandle: BackdropBlurHandle?,
        shaderHandle: OpticalShaderHandle?,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        rimPx: Float,
        rimRefractionPx: Float,
        rimChromaPx: Float,
        focusX: Float,
        focusMagStrength: Float,
        rippleOriginX: Float,
        ripplePhase: Float,
        rippleStrength: Float,
        isDark: Boolean
    ): ComposeRenderEffect? {
        val blur = (blurHandle as? LiquidGlassRenderEffectApi31.BlurHandle)?.effect ?: return null
        val shader = (shaderHandle as? ShaderHandle)?.shader ?: return null
        if (widthPx <= 0 || heightPx <= 0) return null
        return runCatching {
            shader.setFloatUniform("size", widthPx.toFloat(), heightPx.toFloat())
            shader.setFloatUniform("cornerRadius", cornerRadiusPx.safeFinite(1f).coerceAtLeast(1f))
            shader.setFloatUniform("rimPx", rimPx.safeFinite(1f).coerceAtLeast(1f))
            shader.setFloatUniform("rimRefractionPx", rimRefractionPx.safeFinite(0f).coerceAtLeast(0f))
            shader.setFloatUniform("rimChromaPx", rimChromaPx.safeFinite(0f).coerceAtLeast(0f))
            shader.setFloatUniform("focusX", focusX.safeFinite(widthPx * 0.5f))
            shader.setFloatUniform("focusMagStrength", focusMagStrength.safeFinite(0.45f).coerceIn(0f, 1.35f))
            shader.setFloatUniform("rippleOriginX", rippleOriginX.safeFinite(widthPx * 0.5f))
            shader.setFloatUniform("ripplePhase", ripplePhase.safeFinite(1f).coerceIn(0f, 1f))
            shader.setFloatUniform("rippleStrength", rippleStrength.safeFinite(0f).coerceIn(0f, 1f))
            shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
            val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
            RenderEffect.createChainEffect(lensEffect, blur).asComposeRenderEffect()
        }.onFailure { err ->
            if (!loggedPerimeterEffectError) {
                loggedPerimeterEffectError = true
                Log.w(LIQUID_GLASS_NAV_LOG_TAG, "buildPerimeterLensEffect failed (${widthPx}x${heightPx})", err)
            }
        }.getOrNull()
    }
}

@Volatile
private var loggedDrawBackdropError = false

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBackdropLayerSafely(
    backdropLayer: GraphicsLayer,
    backdropState: BackdropLayerState?,
    translateX: Float,
    translateY: Float
) {
    // Subscribe this draw scope to readyVersion so an early frame drawn while isReady == false
    // immediately invalidates and binds to the live layer once the first record completes.
    @Suppress("UNUSED_VARIABLE")
    val readySignal = backdropState?.readyVersion
    if (backdropLayer.isReleased) return
    if (backdropState != null && (!backdropState.isReady || backdropState.isRecording)) return
    if (backdropLayer.size.width <= 0 || backdropLayer.size.height <= 0) return
    if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return
    if (!translateX.isFinite() || !translateY.isFinite()) return
    runCatching {
        translate(left = translateX, top = translateY) {
            drawLayer(backdropLayer)
        }
    }.onFailure { err ->
        if (!loggedDrawBackdropError) {
            loggedDrawBackdropError = true
            Log.w(LIQUID_GLASS_NAV_LOG_TAG, "drawBackdropLayerSafely failed", err)
        }
    }
}

/**
 * Precision-crafted circular magnifying lens centerpiece for the selected navigation item.
 *
 * Samples the live backdrop layer directly with pixel-exact coordinates (zero lag during
 * 1:1 dragging) and falls back cleanly on Android 11–12 / API 24–30 with matching layered
 * liquid-meniscus depth, broken curved Fresnel arcs, and subtle cyan/teal accent lighting.
 */
@Composable
private fun SelectionLensDisc(
    indicatorWidthDp: androidx.compose.ui.unit.Dp,
    isDark: Boolean,
    liquidAccent: Color,
    backdropBaseColor: Color,
    backdropLayer: GraphicsLayer?,
    backdropState: BackdropLayerState?,
    backdropOriginInRoot: (() -> Offset)?,
    innerContainerOriginInRoot: () -> Offset,
    hasInnerContainerPositioned: () -> Boolean,
    clampedXProvider: () -> Float,
    motionSpeedProvider: () -> Float,
    motionDirProvider: () -> Float,
    isDirectDragging: Boolean,
    lensRimAlpha: Float,
    effectiveTier: LiquidGlassRenderTier,
    isUnderRowFallback: Boolean = false,
    onAgslRuntimeFailure: (() -> Unit)? = null,
    navContentLayer: GraphicsLayer? = null,
    navContentState: BackdropLayerState? = null,
    backdropSnapshot: LiquidBackdropSnapshot? = null,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var discSize by remember { mutableStateOf(IntSize.Zero) }
    val discMeshScratch = remember { BitmapMeshOpticsScratch(cols = 8, rows = 6) }

    val supportsLiveBackdrop = backdropLayer != null &&
        (effectiveTier == LiquidGlassRenderTier.AGSL_SHADER ||
            effectiveTier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR) &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useBitmapOptics = effectiveTier == LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP ||
        effectiveTier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR
    val hasActiveLiveBackdrop = supportsLiveBackdrop || (useBitmapOptics && backdropSnapshot != null)
    val useAgslShader = effectiveTier == LiquidGlassRenderTier.AGSL_SHADER &&
        supportsLiveBackdrop &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val hasLiveIconLayer = navContentLayer != null && useAgslShader && !isUnderRowFallback

    // Intensity-calibrated micro-blur so high-frequency edges visibly refract inside the magnifying lens
    val intensityProfile = resolveGlassIntensityProfile(LocalGlassTokens.current.glassIntensity)
    val discBlurPx = with(density) { (if (useAgslShader) intensityProfile.agslDiscBlurDp.dp else 3.2.dp).toPx() }.safeFinite(0f)
    val rimPx = with(density) { 10.5.dp.toPx() }.safeFinite(1f)
    val edgeRefractPx = with(density) { (6.2f * intensityProfile.refractionScale).dp.toPx() }.safeFinite(0f)
    val chromaPx = with(density) { (0.92f * intensityProfile.chromaScale).dp.toPx() }.safeFinite(0f)
    val iconEdgeRefractPx = with(density) { (1.3f * intensityProfile.refractionScale).dp.toPx() }.safeFinite(0f)
    val iconChromaPx = with(density) { (0.22f * intensityProfile.chromaScale).dp.toPx() }.safeFinite(0f)
    // Match Compose Modifier.padding(vertical = 2.dp) integer layout rounding exactly on fractional DPI phones
    val innerPadTopPx = with(density) { 2.dp.roundToPx().toFloat() }.safeFinite(0f)

    val cachedDiscBlur = remember(supportsLiveBackdrop, discBlurPx) {
        if (!supportsLiveBackdrop || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            null
        } else {
            LiquidGlassRenderEffectApi31.createBlur(discBlurPx)
        }
    }
    val cachedDiscShader = remember(useAgslShader) {
        if (!useAgslShader || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            null
        } else {
            LiquidGlassOpticalShaderApi33.compileSelectionDiscShader()
        }
    }
    val cachedDiscIconShader = remember(hasLiveIconLayer) {
        if (!hasLiveIconLayer || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            null
        } else {
            LiquidGlassOpticalShaderApi33.compileSelectionDiscShader()
        }
    }
    val cachedDiscApi31Effect = remember(cachedDiscBlur, cachedDiscShader, useAgslShader) {
        if (cachedDiscBlur == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            null
        } else if (useAgslShader && cachedDiscShader != null) {
            // Only allocate vibrance fallback on API 33+ if shader compilation failed
            null
        } else {
            LiquidGlassRenderEffectApi31.createVibranceBlurChain(cachedDiscBlur, 1.16f)
        }
    }

    // Fine quantization for 90/120/144Hz fluidity while keeping resting frames allocation-free
    val qSpeed by remember(motionSpeedProvider) {
        derivedStateOf {
            (motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f) * 100f).safeRoundToInt() * 0.01f
        }
    }
    val qDir by remember(motionDirProvider) {
        derivedStateOf {
            (motionDirProvider().safeFinite(0f).coerceIn(-1f, 1f) * 20f).safeRoundToInt() * 0.05f
        }
    }

    val discRenderEffect = remember(
        cachedDiscBlur,
        cachedDiscShader,
        cachedDiscApi31Effect,
        discSize,
        qSpeed,
        qDir,
        isDark,
        liquidAccent,
        rimPx,
        edgeRefractPx,
        chromaPx,
        useAgslShader
    ) {
        if (cachedDiscBlur == null || discSize.width <= 0 || discSize.height <= 0) {
            null
        } else if (useAgslShader && cachedDiscShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LiquidGlassOpticalShaderApi33.buildSelectionDiscLensEffect(
                blurHandle = cachedDiscBlur,
                shaderHandle = cachedDiscShader,
                widthPx = discSize.width,
                heightPx = discSize.height,
                rimPx = rimPx,
                edgeRefractPx = edgeRefractPx,
                chromaPx = chromaPx,
                motionSpeed = qSpeed,
                motionDir = qDir,
                isDark = isDark,
                accentColor = liquidAccent
            ) ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                LiquidGlassRenderEffectApi31.createVibranceBlurChain(cachedDiscBlur, 1.16f)
            } else {
                null
            }
        } else {
            cachedDiscApi31Effect
        }
    }

    val discIconRenderEffect = remember(
        cachedDiscIconShader,
        discSize,
        qSpeed,
        qDir,
        isDark,
        liquidAccent,
        rimPx,
        iconEdgeRefractPx,
        iconChromaPx,
        hasLiveIconLayer
    ) {
        if (!hasLiveIconLayer || cachedDiscIconShader == null || discSize.width <= 0 || discSize.height <= 0 ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        ) {
            null
        } else {
            LiquidGlassOpticalShaderApi33.buildSelectionDiscIconLensEffect(
                shaderHandle = cachedDiscIconShader,
                widthPx = discSize.width,
                heightPx = discSize.height,
                rimPx = rimPx,
                edgeRefractPx = iconEdgeRefractPx,
                chromaPx = iconChromaPx,
                motionSpeed = qSpeed,
                motionDir = qDir,
                isDark = isDark,
                accentColor = liquidAccent
            )
        }
    }

    // If AGSL shader compilation/effect creation failed on an API 33+ device, notify parent
    // immediately so the safe unoccluded two-pass layout takes over cleanly.
    val agslUnavailableAtRuntime = useAgslShader && !isUnderRowFallback &&
        discSize.width > 0 && discSize.height > 0 &&
        (cachedDiscShader == null || discRenderEffect == null ||
            (hasLiveIconLayer && (cachedDiscIconShader == null || discIconRenderEffect == null)))
    LaunchedEffect(agslUnavailableAtRuntime) {
        if (agslUnavailableAtRuntime) {
            Log.w(LIQUID_GLASS_NAV_LOG_TAG, "AGSL unavailable at runtime on API ${Build.VERSION.SDK_INT}; activating RenderEffect fallback")
            onAgslRuntimeFailure?.invoke()
        }
    }

    val transparentTint = when {
        supportsLiveBackdrop && isDark -> Color(0x140E1622)
        supportsLiveBackdrop -> Color(0x20FFFFFF)
        isDark -> Color(0x22162230)
        else -> Color(0x3CFFFFFF)
    }

    Box(
        modifier = modifier
            .width(indicatorWidthDp)
            .fillMaxHeight()
            .padding(vertical = 2.dp)
            .onSizeChanged { discSize = it }
            .graphicsLayer {
                val clampedX = clampedXProvider().safeFinite(0f)
                val speed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f)
                val dir = motionDirProvider().safeFinite(0f).coerceIn(-1f, 1f)
                // Subtle constant-area elastic stretch during movement (calm, non-cartoon)
                val stretchX = (1f + speed * 0.14f).coerceAtLeast(1f)
                val squashY = (1f / sqrt(stretchX)).safeFinite(1f)
                translationX = clampedX
                scaleX = stretchX
                scaleY = squashY
                transformOrigin = TransformOrigin(
                    pivotFractionX = (0.5f - dir * speed * 0.08f).safeFinite(0.5f).coerceIn(0.36f, 0.64f),
                    pivotFractionY = 0.5f
                )
            }
            .clip(CircleShape)
            .testTag("nav_selection_indicator")
    ) {
        // Layer 1 & 2: Pixel-locked live backdrop magnification + curved water-meniscus shader (Tier 1 AGSL)
        // or real rounded-pill drawBitmapMesh refraction + edge chromatic dispersion (Tier 2 & Tier 3).
        if (useAgslShader && supportsLiveBackdrop && backdropLayer != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = discRenderEffect
                        clip = true
                        shape = CircleShape
                    }
                    .drawBehind {
                        drawRect(color = backdropBaseColor)
                        if (!hasInnerContainerPositioned()) return@drawBehind
                        val backdropOrigin = backdropOriginInRoot?.invoke() ?: Offset.Zero
                        if (!backdropOrigin.isSpecified) return@drawBehind
                        val containerOrigin = innerContainerOriginInRoot()
                        val clampedX = clampedXProvider().safeFinite(0f)
                        val discXInRoot = containerOrigin.x + clampedX
                        val discYInRoot = containerOrigin.y + innerPadTopPx
                        // Counter-scale around the same pivot as the parent droplet stretch so the
                        // sampled backdrop stays 1:1 pixel-aligned with the real screen during motion.
                        val speed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f)
                        val dir = motionDirProvider().safeFinite(0f).coerceIn(-1f, 1f)
                        val stretchX = (1f + speed * 0.14f).coerceAtLeast(1f)
                        val squashY = (1f / sqrt(stretchX)).safeFinite(1f).coerceAtLeast(0.5f)
                        val pivotFracX = (0.5f - dir * speed * 0.08f).safeFinite(0.5f).coerceIn(0.36f, 0.64f)
                        val pivot = Offset(size.width * pivotFracX, size.height * 0.5f)
                        scale(
                            scaleX = 1f / stretchX,
                            scaleY = 1f / squashY,
                            pivot = pivot
                        ) {
                            drawBackdropLayerSafely(
                                backdropLayer = backdropLayer,
                                backdropState = backdropState,
                                translateX = backdropOrigin.x - discXInRoot,
                                translateY = backdropOrigin.y - discYInRoot
                            )
                        }
                    }
            )
        } else if (useBitmapOptics && backdropSnapshot != null && !isUnderRowFallback) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(color = backdropBaseColor)
                        if (!hasInnerContainerPositioned()) return@drawBehind
                        val containerOrigin = innerContainerOriginInRoot()
                        val clampedX = clampedXProvider().safeFinite(0f)
                        val discOrigin = Offset(
                            x = containerOrigin.x + clampedX,
                            y = containerOrigin.y + innerPadTopPx
                        )
                        val speed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f)
                        val dir = motionDirProvider().safeFinite(0f).coerceIn(-1f, 1f)
                        val stretchX = (1f + speed * 0.14f).coerceAtLeast(1f)
                        val squashY = (1f / sqrt(stretchX)).safeFinite(1f).coerceAtLeast(0.5f)
                        val pivotFracX = (0.5f - dir * speed * 0.08f).safeFinite(0.5f).coerceIn(0.36f, 0.64f)
                        val pivot = Offset(size.width * pivotFracX, size.height * 0.5f)
                        scale(
                            scaleX = 1f / stretchX,
                            scaleY = 1f / squashY,
                            pivot = pivot
                        ) {
                            drawRefractedBackdropMesh(
                                snapshot = backdropSnapshot,
                                surfaceOriginInRoot = discOrigin,
                                scratch = discMeshScratch,
                                magnification = 1.07f + 0.03f * intensityProfile.refractionScale,
                                meniscusRefractPx = with(density) { (5.2f * intensityProfile.refractionScale).dp.toPx() }.safeFinite(5.2f),
                                chromaPx = with(density) { (0.85f * intensityProfile.chromaScale).dp.toPx() }.safeFinite(0f),
                                focusXFraction = 0.5f,
                                focusStrength = if (isDirectDragging) 0.90f else 0.45f,
                                motionSpeed = speed,
                                isCircular = true,
                                cornerRadiusPx = minOf(size.width, size.height) * 0.5f,
                                rimBandPx = with(density) { 9.dp.toPx() }.safeFinite(9f)
                            )
                        }
                    }
            )
        } else if (supportsLiveBackdrop && backdropLayer != null) {
            // Instant first-frame RenderEffect blur + optical zoom on Tier 2 before the first strip snapshot arrives
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = discRenderEffect
                        clip = true
                        shape = CircleShape
                    }
                    .drawBehind {
                        drawRect(color = backdropBaseColor)
                        if (!hasInnerContainerPositioned()) return@drawBehind
                        val backdropOrigin = backdropOriginInRoot?.invoke() ?: Offset.Zero
                        if (!backdropOrigin.isSpecified) return@drawBehind
                        val containerOrigin = innerContainerOriginInRoot()
                        val clampedX = clampedXProvider().safeFinite(0f)
                        val discXInRoot = containerOrigin.x + clampedX
                        val discYInRoot = containerOrigin.y + innerPadTopPx
                        val speed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f)
                        val dir = motionDirProvider().safeFinite(0f).coerceIn(-1f, 1f)
                        val stretchX = (1f + speed * 0.14f).coerceAtLeast(1f)
                        val squashY = (1f / sqrt(stretchX)).safeFinite(1f).coerceAtLeast(0.5f)
                        val pivotFracX = (0.5f - dir * speed * 0.08f).safeFinite(0.5f).coerceIn(0.36f, 0.64f)
                        val pivot = Offset(size.width * pivotFracX, size.height * 0.5f)
                        scale(
                            scaleX = 1.045f / stretchX,
                            scaleY = 1.045f / squashY,
                            pivot = pivot
                        ) {
                            drawBackdropLayerSafely(
                                backdropLayer = backdropLayer,
                                backdropState = backdropState,
                                translateX = backdropOrigin.x - discXInRoot,
                                translateY = backdropOrigin.y - discYInRoot
                            )
                        }
                    }
            )
        }

        // Layer 3: Optical base tint & subtle internal depth underneath the crisp refracted icons
        if (isUnderRowFallback) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        if (useBitmapOptics && backdropSnapshot != null && hasInnerContainerPositioned()) {
                            drawRect(color = backdropBaseColor)
                            val containerOrigin = innerContainerOriginInRoot()
                            val clampedX = clampedXProvider().safeFinite(0f)
                            val discOrigin = Offset(
                                x = containerOrigin.x + clampedX,
                                y = containerOrigin.y + innerPadTopPx
                            )
                            drawRefractedBackdropMesh(
                                snapshot = backdropSnapshot,
                                surfaceOriginInRoot = discOrigin,
                                scratch = discMeshScratch,
                                magnification = 1.07f + 0.03f * intensityProfile.refractionScale,
                                meniscusRefractPx = with(density) { (5.2f * intensityProfile.refractionScale).dp.toPx() }.safeFinite(5.2f),
                                chromaPx = with(density) { (0.85f * intensityProfile.chromaScale).dp.toPx() }.safeFinite(0f),
                                focusXFraction = 0.5f,
                                focusStrength = if (isDirectDragging) 0.90f else 0.45f,
                                motionSpeed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f),
                                isCircular = true,
                                cornerRadiusPx = minOf(size.width, size.height) * 0.5f,
                                rimBandPx = with(density) { 9.dp.toPx() }.safeFinite(9f)
                            )
                        }
                        drawSelectionDiscBodyFallback(
                            isDark = isDark,
                            liquidAccent = liquidAccent,
                            isDirectDragging = isDirectDragging,
                            hasLiveBlurBackdrop = hasActiveLiveBackdrop
                        )
                    }
            )
            return@Box
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(transparentTint)
        )

        // Layer 3.5: Real-time sharp icon & label magnification/refraction through the moving lens (API 33+ AGSL only)
        if (navContentLayer != null && hasLiveIconLayer && discIconRenderEffect != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = discIconRenderEffect
                        clip = true
                        shape = CircleShape
                    }
                    .drawBehind {
                        // Counter-scale around the same pivot as the parent droplet stretch so
                        // refracted icons remain 1:1 locked to the Row pixels across the cutout edge.
                        val speed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f)
                        val dir = motionDirProvider().safeFinite(0f).coerceIn(-1f, 1f)
                        val stretchX = (1f + speed * 0.14f).coerceAtLeast(1f)
                        val squashY = (1f / sqrt(stretchX)).safeFinite(1f).coerceAtLeast(0.5f)
                        val pivotFracX = (0.5f - dir * speed * 0.08f).safeFinite(0.5f).coerceIn(0.36f, 0.64f)
                        val pivot = Offset(size.width * pivotFracX, size.height * 0.5f)
                        scale(scaleX = 1f / stretchX, scaleY = 1f / squashY, pivot = pivot) {
                            drawBackdropLayerSafely(
                                backdropLayer = navContentLayer,
                                backdropState = navContentState,
                                translateX = -clampedXProvider().safeFinite(0f),
                                translateY = -innerPadTopPx
                            )
                        }
                    }
            )
        }

        // Layer 4–7: Subtle edge-thickness depth, soft accent lighting,
        // and broken curved Fresnel highlights (never a continuous white ring or flat bubble)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val radius = minOf(w, h) * 0.5f
                    val corner = CornerRadius(radius, radius)

                    // Very subtle internal depth (center crystal-clear, edge softly thicker)
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = if (isDark) 0.16f else 0.05f)
                            ),
                            center = Offset(w * 0.5f, h * 0.5f),
                            radius = maxOf(w, h) * 0.54f
                        ),
                        cornerRadius = corner
                    )

                    // Subtle selected-state optical tint along the lower meniscus curve
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                liquidAccent.copy(
                                    alpha = when {
                                        isDirectDragging && isDark -> 0.11f
                                        isDirectDragging -> 0.08f
                                        isDark -> 0.07f
                                        else -> 0.05f
                                    }
                                )
                            ),
                            startY = h * 0.54f,
                            endY = h
                        ),
                        cornerRadius = corner
                    )

                    drawSelectionDiscRimOverlay(
                        density = density,
                        isDark = isDark,
                        liquidAccent = liquidAccent,
                        lensRimAlpha = lensRimAlpha,
                        motionSpeed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f),
                        useSubtleAgslReinforce = useAgslShader && cachedDiscShader != null
                    )
                }
        )
    }
}

/**
 * Transparent-center front rim overlay for fallback tiers (API 24–32, software canvas, or
 * AGSL shader failure). Drawn above the navigation Row so water-drop meniscus, spectral rim,
 * and broken Fresnel highlights wrap over the lens perimeter without ever obscuring icons.
 */
@Composable
private fun SelectionLensDiscFrontOverlay(
    indicatorWidthDp: androidx.compose.ui.unit.Dp,
    isDark: Boolean,
    liquidAccent: Color,
    clampedXProvider: () -> Float,
    motionSpeedProvider: () -> Float,
    motionDirProvider: () -> Float,
    lensRimAlpha: Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    Box(
        modifier = modifier
            .width(indicatorWidthDp)
            .fillMaxHeight()
            .padding(vertical = 2.dp)
            .graphicsLayer {
                val clampedX = clampedXProvider().safeFinite(0f)
                val speed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f)
                val dir = motionDirProvider().safeFinite(0f).coerceIn(-1f, 1f)
                val stretchX = (1f + speed * 0.14f).coerceAtLeast(1f)
                val squashY = (1f / sqrt(stretchX)).safeFinite(1f)
                translationX = clampedX
                scaleX = stretchX
                scaleY = squashY
                transformOrigin = TransformOrigin(
                    pivotFractionX = (0.5f - dir * speed * 0.08f).safeFinite(0.5f).coerceIn(0.36f, 0.64f),
                    pivotFractionY = 0.5f
                )
            }
            .clip(CircleShape)
            .drawBehind {
                drawSelectionDiscRimOverlay(
                    density = density,
                    isDark = isDark,
                    liquidAccent = liquidAccent,
                    lensRimAlpha = lensRimAlpha,
                    motionSpeed = motionSpeedProvider().safeFinite(0f).coerceIn(0f, 1f),
                    useSubtleAgslReinforce = false
                )
            }
    )
}

@Composable
private fun LiquidGlassBackdropLayer(
    shape: Shape,
    cornerRadiusPx: Float,
    isDark: Boolean,
    tintFill: Color,
    backdropBaseColor: Color,
    backdropLayer: GraphicsLayer?,
    backdropState: BackdropLayerState?,
    backdropOriginInRoot: (() -> Offset)?,
    lensStateProvider: (IntSize) -> PerimeterLensState,
    effectiveTier: LiquidGlassRenderTier = LiquidGlassCapabilities.detect().tier,
    modifier: Modifier = Modifier,
    isCircularDroplet: Boolean = false,
    accentWashColor: Color? = null,
    backdropSnapshot: LiquidBackdropSnapshot? = null
) {
    val density = LocalDensity.current
    var surfaceSize by remember { mutableStateOf(IntSize.Zero) }
    var surfaceOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var hasSurfacePositioned by remember { mutableStateOf(false) }
    val meshScratch = remember(isCircularDroplet) {
        BitmapMeshOpticsScratch(
            cols = if (isCircularDroplet) 8 else 10,
            rows = if (isCircularDroplet) 6 else 4
        )
    }

    val supportsLiveBackdrop = backdropLayer != null &&
        (effectiveTier == LiquidGlassRenderTier.AGSL_SHADER ||
            effectiveTier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR) &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useBitmapOptics = effectiveTier == LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP ||
        effectiveTier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR
    val useAgslShader = effectiveTier == LiquidGlassRenderTier.AGSL_SHADER &&
        supportsLiveBackdrop &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    // Intensity-calibrated blur lets high-frequency edges survive into the refraction pass
    val intensityProfile = resolveGlassIntensityProfile(LocalGlassTokens.current.glassIntensity)
    val blurRadiusPx = with(density) {
        (if (useAgslShader) intensityProfile.agslCapsuleBlurDp.dp else intensityProfile.fallbackBlurDp.dp).toPx()
    }.safeFinite(0f)
    val rimPx = with(density) { (if (isCircularDroplet) 11.dp else 13.dp).toPx() }.safeFinite(1f)
    val rimRefractionPx = with(density) {
        ((if (isCircularDroplet) 5.5f else 6.8f) * intensityProfile.refractionScale).dp.toPx()
    }.safeFinite(0f)
    val rimChromaPx = with(density) { (0.85f * intensityProfile.chromaScale).dp.toPx() }.safeFinite(0f)

    // Cache Gaussian blur RenderEffect and compiled RuntimeShader once
    val cachedBlurEffect = remember(supportsLiveBackdrop, blurRadiusPx) {
        if (!supportsLiveBackdrop || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            null
        } else {
            LiquidGlassRenderEffectApi31.createBlur(blurRadiusPx)
        }
    }
    val cachedShader = remember(useAgslShader) {
        if (!useAgslShader || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            null
        } else {
            LiquidGlassOpticalShaderApi33.compilePerimeterLensShader()
        }
    }
    val cachedFallbackEffect = remember(cachedBlurEffect, cachedShader, useAgslShader) {
        if (cachedBlurEffect == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            null
        } else if (useAgslShader && cachedShader != null) {
            null
        } else {
            LiquidGlassRenderEffectApi31.createVibranceBlurChain(cachedBlurEffect, 1.10f)
        }
    }

    // Quantize dynamic uniforms via derivedStateOf so resting frames perform ZERO recompositions/allocations
    val quantizedLens by remember(surfaceSize, lensStateProvider) {
        derivedStateOf {
            val rawLens = if (surfaceSize.width > 0 && surfaceSize.height > 0) {
                lensStateProvider(surfaceSize)
            } else {
                PerimeterLensState()
            }
            PerimeterLensState(
                focusX = (rawLens.focusX.safeFinite(surfaceSize.width * 0.5f) * 2f).safeRoundToInt() * 0.5f,
                focusMagStrength = (rawLens.focusMagStrength.safeFinite(0.45f).coerceIn(0f, 1.35f) * 100f).safeRoundToInt() * 0.01f,
                rippleOriginX = (rawLens.rippleOriginX.safeFinite(surfaceSize.width * 0.5f) * 2f).safeRoundToInt() * 0.5f,
                ripplePhase = (rawLens.ripplePhase.safeFinite(1f).coerceIn(0f, 1f) * 100f).safeRoundToInt() * 0.01f,
                rippleStrength = (rawLens.rippleStrength.safeFinite(0f).coerceIn(0f, 1f) * 100f).safeRoundToInt() * 0.01f
            )
        }
    }

    val composeRenderEffect = remember(
        cachedBlurEffect,
        cachedShader,
        cachedFallbackEffect,
        surfaceSize,
        cornerRadiusPx,
        quantizedLens,
        isDark,
        rimPx,
        rimRefractionPx,
        rimChromaPx,
        useAgslShader
    ) {
        if (cachedBlurEffect == null || surfaceSize.width <= 0 || surfaceSize.height <= 0) {
            null
        } else if (useAgslShader && cachedShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Clamp corner radius to the actual laid-out half-dimension so SDF matches Compose clip on every DPI
            val effectiveCornerPx = minOf(
                cornerRadiusPx,
                minOf(surfaceSize.width, surfaceSize.height) * 0.5f
            ).coerceAtLeast(1f)
            LiquidGlassOpticalShaderApi33.buildPerimeterLensEffect(
                blurHandle = cachedBlurEffect,
                shaderHandle = cachedShader,
                widthPx = surfaceSize.width,
                heightPx = surfaceSize.height,
                cornerRadiusPx = effectiveCornerPx,
                rimPx = rimPx,
                rimRefractionPx = rimRefractionPx,
                rimChromaPx = rimChromaPx,
                focusX = quantizedLens.focusX,
                focusMagStrength = quantizedLens.focusMagStrength,
                rippleOriginX = quantizedLens.rippleOriginX,
                ripplePhase = quantizedLens.ripplePhase,
                rippleStrength = quantizedLens.rippleStrength,
                isDark = isDark
            ) ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                LiquidGlassRenderEffectApi31.createVibranceBlurChain(cachedBlurEffect, 1.10f)
            } else {
                null
            }
        } else {
            cachedFallbackEffect
        }
    }

    val isUsingActiveAgsl = useAgslShader && cachedShader != null && composeRenderEffect != null

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { surfaceSize = it }
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                if (!hasSurfacePositioned) {
                    hasSurfacePositioned = true
                }
                if (surfaceOriginInRoot != pos) {
                    surfaceOriginInRoot = pos
                }
            }
            .clip(shape)
    ) {
        // Layer 1: Live optically magnified + edge-refracted backdrop (isolated from crisp icons/text).
        // Tier 1 uses AGSL per-pixel refraction; Tier 2 & 3 use rounded-pill BitmapMesh refraction +
        // edge chromatic shimmer (with instant RenderEffect blur on Tier 2 before the first strip arrives).
        if (useAgslShader && supportsLiveBackdrop && backdropLayer != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = composeRenderEffect
                        clip = true
                        this.shape = shape
                    }
                    .drawBehind {
                        drawRect(color = backdropBaseColor)
                        if (!hasSurfacePositioned) return@drawBehind
                        val origin = backdropOriginInRoot?.invoke() ?: Offset.Zero
                        if (!origin.isSpecified) return@drawBehind
                        drawBackdropLayerSafely(
                            backdropLayer = backdropLayer,
                            backdropState = backdropState,
                            translateX = origin.x - surfaceOriginInRoot.x,
                            translateY = origin.y - surfaceOriginInRoot.y
                        )
                    }
            )
        } else if (useBitmapOptics && backdropSnapshot != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(color = backdropBaseColor)
                        if (!hasSurfacePositioned) return@drawBehind
                        val effectiveCorner = minOf(
                            cornerRadiusPx,
                            minOf(size.width, size.height) * 0.5f
                        ).coerceAtLeast(1f)
                        val focusFrac = if (size.width > 1f) {
                            (quantizedLens.focusX / size.width).coerceIn(0f, 1f)
                        } else {
                            0.5f
                        }
                        val meshMag = if (isCircularDroplet) {
                            1.055f + 0.03f * intensityProfile.refractionScale
                        } else {
                            1.045f + 0.025f * intensityProfile.refractionScale
                        }
                        val meshRefractPx = with(density) {
                            ((if (isCircularDroplet) 5.0f else 4.8f) * intensityProfile.refractionScale).dp.toPx()
                        }.safeFinite(4.8f)
                        val meshChromaPx = with(density) {
                            (0.75f * intensityProfile.chromaScale).dp.toPx()
                        }.safeFinite(0f)
                        drawRefractedBackdropMesh(
                            snapshot = backdropSnapshot,
                            surfaceOriginInRoot = surfaceOriginInRoot,
                            scratch = meshScratch,
                            magnification = meshMag,
                            meniscusRefractPx = meshRefractPx,
                            chromaPx = meshChromaPx,
                            focusXFraction = focusFrac,
                            focusStrength = quantizedLens.focusMagStrength.coerceIn(0f, 1f),
                            isCircular = isCircularDroplet,
                            cornerRadiusPx = effectiveCorner,
                            rimBandPx = with(density) { 10.dp.toPx() }.safeFinite(10f)
                        )
                    }
            )
        } else if (supportsLiveBackdrop && backdropLayer != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = composeRenderEffect
                        clip = true
                        this.shape = shape
                    }
                    .drawBehind {
                        drawRect(color = backdropBaseColor)
                        if (!hasSurfacePositioned) return@drawBehind
                        val origin = backdropOriginInRoot?.invoke() ?: Offset.Zero
                        if (!origin.isSpecified) return@drawBehind
                        drawBackdropLayerSafely(
                            backdropLayer = backdropLayer,
                            backdropState = backdropState,
                            translateX = origin.x - surfaceOriginInRoot.x,
                            translateY = origin.y - surfaceOriginInRoot.y
                        )
                    }
            )
        }

        // Layer 2: Crystal-clear transparent dark glass body (calm center, zero interior droplets)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(tintFill)
                .drawBehind {
                    val effectiveCorner = minOf(cornerRadiusPx, minOf(size.width, size.height) * 0.5f).coerceAtLeast(1f)
                    val corner = CornerRadius(effectiveCorner, effectiveCorner)
                    if (accentWashColor != null) {
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(accentWashColor, Color.Transparent),
                                center = Offset(size.width * 0.5f, size.height * 0.5f),
                                radius = maxOf(size.width, size.height) * 0.72f
                            ),
                            cornerRadius = corner
                        )
                    }
                    // Keep front-surface meniscus lip highlights, delicate chromatic rim glint, and
                    // traveling caustic ripple cleanly ABOVE the translucent glass tint on every tier
                    // so optical reflections are never buried under dark tint fill.
                    if (isUsingActiveAgsl) {
                        drawLiquidGlassFrontSpecularOverlay(
                            density = density,
                            cornerRadiusPx = effectiveCorner,
                            isDark = isDark,
                            rippleOriginX = quantizedLens.rippleOriginX,
                            ripplePhase = quantizedLens.ripplePhase,
                            rippleStrength = quantizedLens.rippleStrength,
                            isCircularDroplet = isCircularDroplet
                        )
                    } else {
                        drawLiquidGlassPerimeterFallback(
                            density = density,
                            cornerRadiusPx = effectiveCorner,
                            isDark = isDark,
                            focusX = quantizedLens.focusX,
                            focusMagStrength = quantizedLens.focusMagStrength,
                            rippleOriginX = quantizedLens.rippleOriginX,
                            ripplePhase = quantizedLens.ripplePhase,
                            rippleStrength = quantizedLens.rippleStrength,
                            isCircularDroplet = isCircularDroplet
                        )
                    }
                }
        )
    }
}

/**
 * Whisper-thin hairline border so the AGSL liquid meniscus and curved upper/lower
 * edge highlights read as transparent glass rather than a thick white outline.
 */
internal fun liquidGlassBorderBrush(isDark: Boolean, isAmoled: Boolean): Brush {
    return if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isAmoled) 0.36f else 0.34f),
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.20f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.62f),
                Color(0x160F172A),
                Color.White.copy(alpha = 0.38f)
            )
        )
    }
}

/**
 * Compact, minimal floating Liquid Glass pill navigation bar featuring:
 *  - Dynamic water-drop optical lens refraction and magnification (API 33+ AGSL)
 *    with fast cached RenderEffect blur (API 31–32) and clean translucent fallback (API 24–30).
 *  - Direct 1:1 finger tracking across all five destinations
 *    (HOME -> IMAGES -> VIDEOS -> FILES -> SETTINGS).
 *  - Fluid velocity-driven droplet elongation (constant-area stretch & squash)
 *    and controlled spring settling without excessive bouncing.
 *  - Continuous optical icon magnification and gentle neighbor refraction displacement.
 *  - Independent matching Liquid Glass Swipe Cleaner floating button.
 */
@Composable
fun FloatingCapsuleNavigationBar(
    tabs: List<BottomNavTab>,
    selectedIndex: Int,
    hapticFeedbackEnabled: Boolean,
    animationsEnabled: Boolean,
    onTabSelected: (BottomNavTab) -> Unit,
    onSwipeClearClick: () -> Unit,
    modifier: Modifier = Modifier,
    liquidGlassEnabled: Boolean = false,
    gestureConfig: CapsuleGestureConfig = CapsuleGestureConfig(),
    backdropLayer: GraphicsLayer? = null,
    backdropOriginInRoot: (() -> Offset)? = null,
    backdropState: BackdropLayerState? = null,
    morphController: LiquidMorphController? = null
) {
    if (tabs.isEmpty()) return

    val glass = LocalGlassTokens.current
    val intensityProfile = remember(glass.glassIntensity) {
        resolveGlassIntensityProfile(glass.glassIntensity)
    }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val frameMonitor = remember { LiquidGlassFrameMonitor() }
    var gpuInfo by remember { mutableStateOf(LiquidGlassGpuProbe.currentInfo()) }
    LaunchedEffect(liquidGlassEnabled) {
        if (liquidGlassEnabled && gpuInfo == null) {
            gpuInfo = LiquidGlassGpuProbe.probeOnceAsync().also {
                LiquidGlassDiagnostics.recordGpuProbe(it)
            }
        }
    }
    val glassCapabilities = remember(liquidGlassEnabled, gpuInfo) {
        LiquidGlassCapabilities.detect(
            gpuInfo = gpuInfo,
            retryIfPreviouslyFailed = liquidGlassEnabled
        )
    }
    var runtimeAgslFailed by remember(liquidGlassEnabled) { mutableStateOf(false) }
    val stripCapturer = remember { LiquidBackdropStripCapturer() }
    val effectiveBackdropLayer = if (liquidGlassEnabled) backdropLayer else null
    val effectiveTier = LiquidGlassCapabilities.resolveEffectiveTier(
        baseTier = glassCapabilities.tier,
        hasLiveBackdrop = effectiveBackdropLayer != null,
        runtimeAgslFailed = runtimeAgslFailed,
        bitmapCaptureFailed = stripCapturer.captureFailed
    )
    val usesBitmapMeshRefraction = effectiveTier == LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP ||
        effectiveTier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR
    val stripLayer = if (liquidGlassEnabled && usesBitmapMeshRefraction) {
        rememberGraphicsLayer()
    } else {
        null
    }
    val activeBitmapSnapshot = if (usesBitmapMeshRefraction) {
        stripCapturer.snapshot
    } else {
        null
    }
    val isAgslActiveTier = effectiveTier == LiquidGlassRenderTier.AGSL_SHADER
    val effectiveLiquidMotion = liquidGlassEnabled && animationsEnabled

    // Shared scroll-triggered liquid-morph state (0f = expanded 5-tab pill, 1f = Home + Swipe droplets)
    val morphProgressProvider: () -> Float = remember(morphController) {
        { morphController?.progress ?: 0f }
    }
    val morphEnergyProvider: () -> Float = remember(morphController) {
        { morphController?.motionEnergy ?: 0f }
    }
    val isMorphing = morphController?.isMorphing == true
    val isCompressedInteractive = morphController?.isCompressedInteractive == true
    val morphConfig = morphController?.config ?: remember { LiquidMorphConfig() }
    val morphArcHeightPx = with(density) { morphConfig.arcHeightDp.dp.toPx() }
    val navGapPx = with(density) { NAV_CAPSULE_SWIPE_GAP.toPx() }
    val swipeSizePx = with(density) { SWIPE_CLEAR_SIZE.toPx() }
    val capsuleHeightPx = with(density) { CAPSULE_HEIGHT.toPx() }
    val swipeRadiusPx = swipeSizePx * 0.5f
    val compressedTouchPadPx = with(density) { 6.dp.toPx() }

    val clampedSelected = selectedIndex.coerceIn(0, tabs.lastIndex)
    val latestSelectedIndex by rememberUpdatedState(clampedSelected)
    val latestOnTabSelected by rememberUpdatedState(onTabSelected)
    val latestHapticsEnabled by rememberUpdatedState(hapticFeedbackEnabled)
    val latestAnimationsEnabled by rememberUpdatedState(animationsEnabled)

    // Controlled spring-driven resting indicator X offset inside the inner capsule box
    val indicatorOffsetPx = remember { Animatable(0f) }

    // Direct 1:1 pointer-driven X position in pixels during active drag (zero lag)
    var isDirectDragging by remember { mutableStateOf(false) }
    var awaitingSettleSnap by remember { mutableStateOf(false) }
    var directDragXPx by remember { mutableFloatStateOf(0f) }
    var dragSpeedNorm by remember { mutableFloatStateOf(0f) }
    var dragDirection by remember { mutableFloatStateOf(0f) }

    val gestureSession = remember(gestureConfig) { CapsuleGestureSession(gestureConfig) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    var liveHoveredIndex by remember { mutableIntStateOf(-1) }
    var pressedTabIndex by remember { mutableIntStateOf(-1) }
    var isSettling by remember { mutableStateOf(false) }
    var handledReleaseTarget by remember { mutableIntStateOf(-1) }
    var hasInitializedIndicator by remember { mutableStateOf(false) }

    // Controlled elastic spring: subtle organic fluid settle without noticeable bounce
    val releaseSpring = remember(gestureConfig) {
        spring<Float>(
            dampingRatio = 0.88f,
            stiffness = gestureConfig.releaseSpringStiffness.coerceAtLeast(430f)
        )
    }

    // Track inner layout geometry at parent scope so the AGSL backdrop lens tracks live movement
    var innerContainerWidthPx by remember { mutableFloatStateOf(1f) }
    var trackedIndicatorWidthPx by remember { mutableFloatStateOf(with(density) { MAX_INDICATOR_WIDTH.roundToPx().toFloat() }) }
    // Match Compose Modifier.padding(CAPSULE_INNER_PADDING) integer layout rounding on fractional DPI screens
    val innerPaddingPx = with(density) { CAPSULE_INNER_PADDING.roundToPx().toFloat() }
    val referenceVelocityPx = with(density) { 520.dp.toPx() }.safeFinite(1000f).coerceAtLeast(1f)

    // Liquid perimeter ripple state triggered on tab change (strictly disabled in Normal Mode)
    val ripplePhase = remember { Animatable(1f) }
    var rippleOriginFraction by remember { mutableFloatStateOf(0.5f) }
    var lastRippleTab by remember { mutableIntStateOf(clampedSelected) }
    LaunchedEffect(clampedSelected, effectiveLiquidMotion) {
        if (lastRippleTab != clampedSelected) {
            lastRippleTab = clampedSelected
            val slotFraction = (clampedSelected + 0.5f) / tabs.size.coerceAtLeast(1)
            rippleOriginFraction = slotFraction.coerceIn(0.08f, 0.92f)
            if (effectiveLiquidMotion) {
                ripplePhase.snapTo(0f)
                ripplePhase.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 520,
                        easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                    )
                )
            } else {
                ripplePhase.snapTo(1f)
            }
        } else if (!effectiveLiquidMotion && ripplePhase.value != 1f) {
            ripplePhase.snapTo(1f)
        }
    }

    val maxDragLift by animateFloatAsState(
        targetValue = when {
            !liquidGlassEnabled -> 1f
            isDirectDragging -> 1.18f
            isSettling -> 1.08f
            pressedTabIndex >= 0 -> 1.04f
            else -> 1f
        },
        animationSpec = tween(
            durationMillis = if (isDirectDragging || !effectiveLiquidMotion) 0 else 190,
            easing = LiquidGlassEase
        ),
        label = "liquidLensEngagement"
    )
    val lensRimAlpha by animateFloatAsState(
        targetValue = when {
            !liquidGlassEnabled -> 0f
            isDirectDragging || isSettling -> 0.22f
            pressedTabIndex >= 0 -> 0.16f
            else -> 0.11f
        },
        animationSpec = tween(
            durationMillis = if (isDirectDragging || !effectiveLiquidMotion) 0 else 180,
            easing = LiquidGlassEase
        ),
        label = "liquidLensRim"
    )

    val capsuleShape = RoundedCornerShape(CAPSULE_CORNER)
    val capsuleCornerPx = with(density) { CAPSULE_CORNER.toPx() }
    val backdropBaseColor = MaterialTheme.colorScheme.background
    val isDark = backdropBaseColor.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.5f
    }
    val hasLiveBlur = effectiveBackdropLayer != null &&
        (effectiveTier == LiquidGlassRenderTier.AGSL_SHADER ||
            effectiveTier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR ||
            (effectiveTier == LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP && activeBitmapSnapshot != null))
    val hasLiveBackdropSample = when (effectiveTier) {
        LiquidGlassRenderTier.AGSL_SHADER,
        LiquidGlassRenderTier.RENDER_EFFECT_BLUR -> effectiveBackdropLayer != null && backdropState?.isReady == true
        LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP -> activeBitmapSnapshot != null
        LiquidGlassRenderTier.CANVAS_OPTICAL -> false
    }
    val navThemeMode = when {
        glass.isAmoled -> com.example.model.ThemeMode.AMOLED
        isDark -> com.example.model.ThemeMode.DARK
        else -> com.example.model.ThemeMode.LIGHT
    }
    val hasRefractionMesh = activeBitmapSnapshot != null
    LaunchedEffect(
        liquidGlassEnabled,
        glass.glassIntensity,
        navThemeMode,
        effectiveTier,
        hasLiveBackdropSample,
        hasRefractionMesh,
        glassCapabilities.isHardwareAccelerated,
        stripCapturer.captureFailed
    ) {
        LiquidGlassDiagnostics.recordActivePipeline(
            liquidGlassEnabled = liquidGlassEnabled,
            glassIntensity = glass.glassIntensity,
            themeMode = navThemeMode,
            hardwareAccelerated = glassCapabilities.isHardwareAccelerated,
            effectiveTier = effectiveTier,
            hasLiveBackdropSample = hasLiveBackdropSample,
            bitmapCaptureFailed = stripCapturer.captureFailed,
            hasRefractionMesh = hasRefractionMesh
        )
    }
    LaunchedEffect(clampedSelected, isDirectDragging, isMorphing, liquidGlassEnabled) {
        if (liquidGlassEnabled && (isDirectDragging || isMorphing)) {
            frameMonitor.pulse(1200L)
        } else if (liquidGlassEnabled) {
            frameMonitor.pulse(750L)
        }
    }
    DisposableEffect(frameMonitor) {
        onDispose { frameMonitor.stop() }
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val liquidAccent = remember(primaryColor, isDark) {
        resolveLiquidAccent(primaryColor, isDark)
    }

    // Intensity-calibrated optical glass body tint when Liquid Glass is ON; clean solid surface when OFF (Normal Mode).
    val capsuleFill = when {
        !liquidGlassEnabled && glass.isAmoled -> Color(0xF511141B)
        !liquidGlassEnabled && isDark -> Color(0xF5161B24)
        !liquidGlassEnabled -> glass.navBarSurface
        hasLiveBlur && glass.isAmoled -> Color(0xFF080B12).copy(alpha = intensityProfile.amoledTintAlpha)
        hasLiveBlur && isDark -> Color(0xFF0B1018).copy(alpha = intensityProfile.darkTintAlpha)
        hasLiveBlur -> Color(0xFFF1F5FA).copy(alpha = intensityProfile.lightTintAlpha)
        glass.isAmoled -> Color(0xFF090D15).copy(alpha = intensityProfile.fallbackAmoledTintAlpha)
        isDark -> Color(0xFF0E1520).copy(alpha = intensityProfile.fallbackDarkTintAlpha)
        else -> Color(0xFFF1F5FA).copy(alpha = intensityProfile.fallbackLightTintAlpha)
    }
    val capsuleBorderBrush = remember(isDark, glass.isAmoled) {
        liquidGlassBorderBrush(isDark = isDark, isAmoled = glass.isAmoled)
    }
    // Theme-colored icons: full theme accent when selected, slightly muted same theme color when inactive
    val activeContentColor = primaryColor
    val inactiveContentColor = primaryColor.copy(
        alpha = if (isDark) 0.56f else 0.52f
    )
    // Optional offscreen layer for real-time sharp icon refraction inside the moving disc (API 33+ AGSL only)
    val navContentLayer = if (liquidGlassEnabled && isAgslActiveTier) rememberGraphicsLayer() else null
    val useAgslCutoutPath = liquidGlassEnabled && isAgslActiveTier && navContentLayer != null
    val navContentState = remember { BackdropLayerState() }
    val discCutoutPath = remember { Path() }
    // Match Compose Modifier.padding(vertical = 2.dp) integer layout rounding exactly on fractional DPI phones
    val discPadTopPx = with(density) { 2.dp.roundToPx().toFloat() }
    val discCutoutInsetPx = with(density) { 0.375.dp.toPx() }.safeFinite(0.75f)
    val navLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(navContentLayer, navLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                // Ensure the first resumed frame after GPU surface recreation records fresh pixels first
                navContentState.isReady = false
            }
        }
        navLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            navLifecycleOwner.lifecycle.removeObserver(observer)
            navContentState.reset()
        }
    }

    val discTouchMarginPx = with(density) { gestureConfig.discTouchMarginDp.dp.toPx() }
    val dragCommitThresholdPx = with(density) { gestureConfig.dragCommitThresholdDp.dp.toPx() }
    val verticalConflictThresholdPx = with(density) { gestureConfig.verticalConflictThresholdDp.dp.toPx() }
    val tapSlopPx = with(density) { gestureConfig.tapSlopDp.dp.toPx() }
    val labelLiftPx = with(density) { 1.5.dp.toPx() }
    val iconLiftPx = with(density) { 1.5.dp.toPx() }
    val maxNeighborDispPx = with(density) { 2.4.dp.toPx() }

    val activeDisplayIndex = if (isDirectDragging && liveHoveredIndex in tabs.indices) {
        liveHoveredIndex
    } else {
        clampedSelected
    }

    // Compute live horizontal droplet position + constant-area liquid stretch/squash
    fun currentIndicatorX(): Float {
        return (if (isDirectDragging || awaitingSettleSnap) directDragXPx else indicatorOffsetPx.value).safeFinite(0f)
    }

    fun currentMotionSpeedNorm(): Float {
        return if (!animationsEnabled) {
            0f
        } else if (isDirectDragging) {
            dragSpeedNorm.safeFinite(0f).coerceIn(0f, 1f)
        } else {
            (abs(indicatorOffsetPx.velocity.safeFinite(0f)) / referenceVelocityPx).safeFinite(0f).coerceIn(0f, 1f)
        }
    }

    fun currentMotionDirection(): Float {
        return if (isDirectDragging) {
            dragDirection.safeFinite(0f).coerceIn(-1f, 1f)
        } else {
            val v = indicatorOffsetPx.velocity.safeFinite(0f)
            when {
                v > 12f -> 1f
                v < -12f -> -1f
                else -> 0f
            }
        }
    }

    // Track inner container root position & full Row geometry for pixel-exact backdrop & liquid morph math
    var rowOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var innerContainerOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var hasInnerContainerPositioned by remember { mutableStateOf(false) }
    var measuredCapsuleLeftPx by remember { mutableFloatStateOf(0f) }
    var measuredCapsuleWidthPx by remember { mutableFloatStateOf(0f) }
    var measuredCapsuleHeightPx by remember { mutableFloatStateOf(capsuleHeightPx) }
    var measuredSwipeCenterXPx by remember { mutableFloatStateOf(0f) }
    var measuredSwipeRadiusPx by remember { mutableFloatStateOf(swipeRadiusPx) }
    var measuredRowWidthPx by remember { mutableFloatStateOf(0f) }
    val rowCapturePaddingPx = with(density) { 12.dp.toPx() }
    val layoutDirection = LocalLayoutDirection.current
    val stripLifecycleOwner = LocalLifecycleOwner.current
    val latestRowOriginInRoot by rememberUpdatedState(rowOriginInRoot)
    val latestRowSize by rememberUpdatedState(rowSize)
    val latestIsMorphing by rememberUpdatedState(isMorphing)
    val latestDensity by rememberUpdatedState(density)
    val latestLayoutDirection by rememberUpdatedState(layoutDirection)
    val latestBackdropOriginProvider by rememberUpdatedState(backdropOriginInRoot)
    var stripResumeTick by remember { mutableIntStateOf(0) }

    DisposableEffect(stripCapturer, liquidGlassEnabled, stripLifecycleOwner) {
        if (!liquidGlassEnabled) {
            stripCapturer.reset()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    // Retain last valid backdrop snapshot across background/resume to avoid dark flashes
                    stripCapturer.markNeedsRecapture()
                }
                Lifecycle.Event.ON_RESUME -> {
                    stripResumeTick++
                }
                else -> Unit
            }
        }
        stripLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            stripLifecycleOwner.lifecycle.removeObserver(observer)
            stripCapturer.reset()
        }
    }

    LaunchedEffect(
        liquidGlassEnabled,
        effectiveTier,
        effectiveBackdropLayer,
        backdropState,
        stripLayer,
        stripResumeTick
    ) {
        if (!liquidGlassEnabled ||
            !usesBitmapMeshRefraction ||
            effectiveBackdropLayer == null ||
            backdropState == null ||
            stripLayer == null
        ) {
            return@LaunchedEffect
        }
        val captureNow: suspend (Boolean) -> Boolean = { force ->
            val curSize = latestRowSize
            val curOrigin = latestRowOriginInRoot
            val srcOrigin = latestBackdropOriginProvider?.invoke() ?: Offset.Zero
            if (curSize.width > 0 && curSize.height > 0 && srcOrigin.isSpecified) {
                stripCapturer.captureStripIfNeeded(
                    sourceLayer = effectiveBackdropLayer,
                    sourceState = backdropState,
                    sourceOriginInRoot = srcOrigin,
                    stripLayer = stripLayer,
                    stripTopInRoot = curOrigin.y - rowCapturePaddingPx,
                    stripLeftInRoot = curOrigin.x - rowCapturePaddingPx,
                    stripWidthPx = curSize.width + rowCapturePaddingPx * 2f,
                    stripHeightPx = curSize.height + rowCapturePaddingPx * 2f,
                    density = latestDensity,
                    layoutDirection = latestLayoutDirection,
                    force = force,
                    isMorphing = latestIsMorphing
                )
            } else {
                false
            }
        }
        if (backdropState.isReady && latestRowSize.width > 0) {
            captureNow(true)
        }
        // Single-flight coalesced capture loop: never cancels an in-flight readback/blur job,
        // and schedules one trailing settle capture after updates pause.
        var trailingJob: Job? = null
        backdropState.contentUpdatedFlow.collect {
            captureNow(false)
            if (trailingJob?.isActive != true) {
                trailingJob = launch {
                    delay(96L)
                    captureNow(true)
                    if (stripCapturer.consumePendingRecapture()) {
                        delay(48L)
                        captureNow(true)
                    }
                }
            }
        }
    }
    val measuredTabCentersInRowPx = remember(tabs.size) {
        mutableStateListOf<Float>().apply { repeat(tabs.size) { add(0f) } }
    }
    var tabCentersVersion by remember(tabs.size) { mutableIntStateOf(0) }
    val effectiveMorphGeometry = remember(
        measuredRowWidthPx,
        measuredCapsuleLeftPx,
        measuredCapsuleWidthPx,
        measuredCapsuleHeightPx,
        measuredSwipeCenterXPx,
        measuredSwipeRadiusPx,
        navGapPx,
        swipeRadiusPx,
        innerPaddingPx,
        tabs.size,
        tabCentersVersion
    ) {
        val capLeft = measuredCapsuleLeftPx.coerceAtLeast(0f)
        val capW = measuredCapsuleWidthPx.coerceAtLeast(1f)
        val capH = measuredCapsuleHeightPx.coerceAtLeast(capsuleHeightPx)
        val effSwipeR = if (measuredSwipeRadiusPx > 0f) measuredSwipeRadiusPx else swipeRadiusPx
        val fallbackSwipeCenter = capLeft + capW + navGapPx + effSwipeR
        val swipeCenter = if (measuredSwipeCenterXPx > 0f) measuredSwipeCenterXPx else fallbackSwipeCenter
        val rowW = measuredRowWidthPx.coerceAtLeast(swipeCenter + effSwipeR)
        val fallbackSlot = ((capW - innerPaddingPx * 2f).coerceAtLeast(1f)) / tabs.size.coerceAtLeast(1)
        val centers = List(tabs.size) { idx ->
            val measured = measuredTabCentersInRowPx[idx]
            if (measured > 0f) measured else capLeft + innerPaddingPx + (idx + 0.5f) * fallbackSlot
        }
        LiquidMorphRowGeometry(
            rowWidthPx = rowW,
            capsuleLeftPx = capLeft,
            capsuleRightPx = capLeft + capW,
            capsuleHeightPx = capH,
            swipeCenterX = swipeCenter,
            swipeRadiusPx = effSwipeR,
            tabCentersInRowPx = centers
        )
    }
    val latestMorphGeometry by rememberUpdatedState(effectiveMorphGeometry)
    val latestIsCompressedInteractive by rememberUpdatedState(isCompressedInteractive)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars
                    .union(WindowInsets.systemGestures.only(WindowInsetsSides.Bottom))
                    .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            )
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    if (rowOriginInRoot != pos) {
                        rowOriginInRoot = pos
                    }
                }
                .onSizeChanged { sz ->
                    val wasEmpty = rowSize.width <= 0 || rowSize.height <= 0
                    if (rowSize != sz) {
                        rowSize = sz
                    }
                    val w = sz.width.toFloat()
                    if (w > 0f && measuredRowWidthPx != w) {
                        measuredRowWidthPx = w
                    }
                    if (wasEmpty && sz.width > 0 && sz.height > 0 && stripCapturer.snapshot == null) {
                        backdropState?.notifyContentUpdated()
                    }
                }
        ) {
            // Unified liquid-morph outer glass contour (active strictly while morphProgress > 0.001f)
            if (isMorphing && measuredCapsuleWidthPx > 1f) {
                LiquidMorphGlassSurface(
                    geometry = effectiveMorphGeometry,
                    progressProvider = morphProgressProvider,
                    motionEnergyProvider = morphEnergyProvider,
                    liquidGlassEnabled = liquidGlassEnabled,
                    isDark = isDark,
                    isAmoled = glass.isAmoled,
                    tintFill = capsuleFill,
                    borderColor = glass.glassBorder,
                    backdropBaseColor = backdropBaseColor,
                    liquidAccent = liquidAccent,
                    backdropLayer = effectiveBackdropLayer,
                    backdropState = backdropState,
                    backdropOriginInRoot = backdropOriginInRoot,
                    effectiveTier = effectiveTier,
                    backdropSnapshot = activeBitmapSnapshot,
                    modifier = Modifier.matchParentSize()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NAV_CAPSULE_SWIPE_GAP),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Compact Floating Liquid Glass Pill Navigation Bar (quiet foundation behind the centerpiece lens disc)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(CAPSULE_HEIGHT)
                        .onGloballyPositioned { coords ->
                            val x = coords.positionInParent().x
                            if (measuredCapsuleLeftPx != x) measuredCapsuleLeftPx = x
                        }
                        .onSizeChanged { sz ->
                            val w = sz.width.toFloat()
                            val h = sz.height.toFloat()
                            if (w > 0f && measuredCapsuleWidthPx != w) measuredCapsuleWidthPx = w
                            if (h > 0f && measuredCapsuleHeightPx != h) measuredCapsuleHeightPx = h
                        }
                        .then(
                            if (!isMorphing) {
                                Modifier
                                    .shadow(
                                        elevation = if (liquidGlassEnabled) 10.dp else 4.dp,
                                        shape = capsuleShape,
                                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.48f else 0.12f),
                                        spotColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.10f)
                                    )
                                    .clip(capsuleShape)
                                    .then(
                                        if (liquidGlassEnabled) {
                                            Modifier.border(
                                                width = 0.5.dp,
                                                brush = capsuleBorderBrush,
                                                shape = capsuleShape
                                            )
                                        } else {
                                            Modifier
                                                .background(capsuleFill, capsuleShape)
                                                .border(
                                                    width = 0.75.dp,
                                                    color = glass.glassBorder,
                                                    shape = capsuleShape
                                                )
                                        }
                                    )
                            } else {
                                Modifier
                            }
                        )
                        .testTag("floating_nav_capsule")
                ) {
                    if (liquidGlassEnabled && !isMorphing) {
                        LiquidGlassBackdropLayer(
                            shape = capsuleShape,
                            cornerRadiusPx = capsuleCornerPx,
                            isDark = isDark,
                            tintFill = capsuleFill,
                            backdropBaseColor = backdropBaseColor,
                            backdropLayer = effectiveBackdropLayer,
                            backdropState = backdropState,
                            backdropOriginInRoot = backdropOriginInRoot,
                            effectiveTier = effectiveTier,
                            backdropSnapshot = activeBitmapSnapshot,
                            lensStateProvider = { surfaceSize ->
                                val maxIndX = (innerContainerWidthPx - trackedIndicatorWidthPx).coerceAtLeast(0f)
                                val clampedX = CapsuleGestureMath.clampIndicatorX(
                                    currentIndicatorX(),
                                    0f,
                                    maxIndX
                                )
                                val activeCenterX = innerPaddingPx + clampedX + trackedIndicatorWidthPx * 0.5f
                                val rp = ripplePhase.value
                                val activeRipple = if (rp < 0.99f && effectiveLiquidMotion) 1f else 0f
                                PerimeterLensState(
                                    focusX = activeCenterX,
                                    focusMagStrength = (maxDragLift - 0.55f).coerceIn(0.42f, 0.72f),
                                    rippleOriginX = surfaceSize.width * rippleOriginFraction,
                                    ripplePhase = rp,
                                    rippleStrength = activeRipple
                                )
                            }
                        )
                    }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(CAPSULE_INNER_PADDING)
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInRoot()
                            if (!hasInnerContainerPositioned) {
                                hasInnerContainerPositioned = true
                            }
                            if (innerContainerOriginInRoot != pos) {
                                innerContainerOriginInRoot = pos
                            }
                        }
                ) {
                    // Use exact integer pixel constraint width to eliminate dp->px->dp rounding drift
                    val containerWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val fallbackSlotWidthPx = containerWidthPx / tabs.size

                    // Measured per-tab layout bounds (actual rendered positions, no equal-spacing assumption)
                    val measuredTabBounds = remember(tabs.size) {
                        mutableStateListOf<TabSlotBounds?>().apply {
                            repeat(tabs.size) { add(null) }
                        }
                    }

                    val effectiveBounds = List(tabs.size) { index ->
                        measuredTabBounds[index]?.takeIf { it.widthPx > 0f }
                            ?: TabSlotBounds(
                                leftPx = index * fallbackSlotWidthPx,
                                widthPx = fallbackSlotWidthPx
                            )
                    }

                    val avgSlotWidthPx = (effectiveBounds.sumOf { it.widthPx.toDouble() } / tabs.size)
                        .toFloat()
                        .coerceAtLeast(1f)
                    val maxIndicatorWidthPx = with(density) { MAX_INDICATOR_WIDTH.roundToPx().toFloat() }
                    // Round indicator width to an exact layout pixel so discSize, cutout, and shader agree 1:1
                    val indicatorWidthPx = minOf(avgSlotWidthPx, maxIndicatorWidthPx)
                        .roundToInt()
                        .coerceAtLeast(1)
                        .toFloat()
                    val indicatorWidthDp = with(density) { indicatorWidthPx.toDp() }
                    val minIndicatorX = 0f
                    val maxIndicatorX = (containerWidthPx - indicatorWidthPx).coerceAtLeast(0f)

                    val latestContainerWidthPx = containerWidthPx
                    val latestIndicatorWidthPxVal = indicatorWidthPx
                    SideEffect {
                        if (innerContainerWidthPx != latestContainerWidthPx) {
                            innerContainerWidthPx = latestContainerWidthPx
                        }
                        if (trackedIndicatorWidthPx != latestIndicatorWidthPxVal) {
                            trackedIndicatorWidthPx = latestIndicatorWidthPxVal
                        }
                    }

                    val latestBounds by rememberUpdatedState(effectiveBounds)
                    val latestIndicatorWidthPx by rememberUpdatedState(indicatorWidthPx)
                    val latestMaxIndicatorX by rememberUpdatedState(maxIndicatorX)

                    // Keep resting indicator synchronized with selectedIndex and measured layout bounds
                    LaunchedEffect(clampedSelected, effectiveBounds, indicatorWidthPx, maxIndicatorX, animationsEnabled) {
                        val targetX = CapsuleGestureMath.indicatorXForTab(
                            tabIndex = clampedSelected,
                            tabBounds = effectiveBounds,
                            indicatorWidthPx = indicatorWidthPx,
                            minX = minIndicatorX,
                            maxX = maxIndicatorX
                        )
                        if (handledReleaseTarget == clampedSelected) {
                            handledReleaseTarget = -1
                            return@LaunchedEffect
                        }
                        if (!isDirectDragging && !awaitingSettleSnap) {
                            val targetMismatch = if (indicatorOffsetPx.isRunning) {
                                abs(indicatorOffsetPx.targetValue - targetX) > 0.5f
                            } else {
                                abs(indicatorOffsetPx.value - targetX) > 0.5f
                            }
                            if (!hasInitializedIndicator) {
                                indicatorOffsetPx.snapTo(targetX)
                                hasInitializedIndicator = true
                                gestureSession.markSettled()
                            } else if (animationsEnabled && targetMismatch) {
                                isSettling = true
                                try {
                                    indicatorOffsetPx.animateTo(
                                        targetValue = targetX,
                                        animationSpec = if (liquidGlassEnabled) {
                                            releaseSpring
                                        } else {
                                            tween(durationMillis = 160, easing = LiquidGlassEase)
                                        }
                                    )
                                } finally {
                                    isSettling = false
                                    gestureSession.markSettled()
                                }
                            } else if (!indicatorOffsetPx.isRunning && targetMismatch) {
                                indicatorOffsetPx.snapTo(targetX)
                                isSettling = false
                                gestureSession.markSettled()
                            }
                        }
                    }

                    // Unified single gesture handler inside the pill
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(tabs.size, gestureConfig) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    // When morphed/compressed, ONLY the stationary Home droplet accepts touches.
                                    // Absorbed tabs and the empty gap pass touches cleanly through to content below.
                                    if (latestIsCompressedInteractive) {
                                        val hit = LiquidMorphMath.hitTestCompressedAnchor(
                                            x = down.position.x + innerPaddingPx,
                                            y = down.position.y + innerPaddingPx,
                                            geometry = latestMorphGeometry,
                                            touchPaddingPx = compressedTouchPadPx
                                        )
                                        if (hit != CompressedAnchorHit.HOME) {
                                            return@awaitEachGesture
                                        }
                                        down.consume()
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                val releaseHit = LiquidMorphMath.hitTestCompressedAnchor(
                                                    x = change.position.x + innerPaddingPx,
                                                    y = change.position.y + innerPaddingPx,
                                                    geometry = latestMorphGeometry,
                                                    touchPaddingPx = compressedTouchPadPx
                                                )
                                                if (releaseHit == CompressedAnchorHit.HOME) {
                                                    if (latestHapticsEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                    morphController?.animateToExpanded()
                                                    latestOnTabSelected(tabs[0])
                                                }
                                                break
                                            }
                                        }
                                        return@awaitEachGesture
                                    }

                                    val boundsNow = latestBounds
                                    val indWidthNow = latestIndicatorWidthPx
                                    val maxXNow = latestMaxIndicatorX
                                    val currentVisualX = if (isDirectDragging || awaitingSettleSnap) {
                                        directDragXPx
                                    } else {
                                        indicatorOffsetPx.value
                                    }

                                    val accepted = gestureSession.beginGesture(
                                        pointerId = down.id.value,
                                        x = down.position.x,
                                        y = down.position.y,
                                        currentSelectedIndex = latestSelectedIndex,
                                        currentVisualIndicatorX = currentVisualX,
                                        indicatorWidthPx = indWidthNow,
                                        tabBounds = boundsNow,
                                        minIndicatorX = minIndicatorX,
                                        maxIndicatorX = maxXNow,
                                        discTouchMarginPx = discTouchMarginPx
                                    )
                                    if (!accepted) {
                                        return@awaitEachGesture
                                    }

                                    var handledRelease = false
                                    var lastHapticTab = gestureSession.liveNearestIndex
                                    var lastPointerX = down.position.x
                                    var lastPointerTime = down.uptimeMillis

                                    if (gestureSession.touchMode == TouchCaptureMode.DISC_DRAG) {
                                        settleJob?.cancel()
                                        isSettling = false
                                        awaitingSettleSnap = false
                                        directDragXPx = gestureSession.currentIndicatorX
                                        dragSpeedNorm = 0f
                                        dragDirection = 0f
                                        isDirectDragging = true
                                        liveHoveredIndex = gestureSession.liveNearestIndex
                                        pressedTabIndex = -1
                                    } else {
                                        pressedTabIndex = gestureSession.downTabIndex
                                    }

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: break

                                        if (!change.pressed) {
                                            pressedTabIndex = -1
                                            dragSpeedNorm = 0f
                                            dragDirection = 0f
                                            val releaseBounds = latestBounds
                                            val releaseIndWidth = latestIndicatorWidthPx
                                            val releaseMaxX = latestMaxIndicatorX

                                            when (
                                                val result = gestureSession.onRelease(
                                                    pointerId = down.id.value,
                                                    x = change.position.x,
                                                    indicatorWidthPx = releaseIndWidth,
                                                    tabBounds = releaseBounds,
                                                    minIndicatorX = minIndicatorX,
                                                    maxIndicatorX = releaseMaxX,
                                                    isConsumed = change.isConsumed
                                                )
                                            ) {
                                                is GestureReleaseResult.Tap -> {
                                                    settleJob?.cancel()
                                                    awaitingSettleSnap = false
                                                    isDirectDragging = false
                                                    liveHoveredIndex = -1
                                                    if (latestHapticsEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                    if (!result.isSameTab) {
                                                        handledReleaseTarget = -1
                                                        latestOnTabSelected(tabs[result.tabIndex])
                                                    } else {
                                                        val targetX = CapsuleGestureMath.indicatorXForTab(
                                                            tabIndex = result.tabIndex,
                                                            tabBounds = releaseBounds,
                                                            indicatorWidthPx = releaseIndWidth,
                                                            minX = minIndicatorX,
                                                            maxX = releaseMaxX
                                                        )
                                                        settleJob = scope.launch {
                                                            if (latestAnimationsEnabled) {
                                                                isSettling = true
                                                                try {
                                                                    indicatorOffsetPx.animateTo(
                                                                        targetValue = targetX,
                                                                        animationSpec = if (liquidGlassEnabled) {
                                                                            releaseSpring
                                                                        } else {
                                                                            tween(durationMillis = 160, easing = LiquidGlassEase)
                                                                        }
                                                                    )
                                                                } finally {
                                                                    isSettling = false
                                                                    gestureSession.markSettled()
                                                                }
                                                            } else {
                                                                indicatorOffsetPx.snapTo(targetX)
                                                                gestureSession.markSettled()
                                                            }
                                                        }
                                                    }
                                                }

                                                is GestureReleaseResult.DragSnap -> {
                                                    settleJob?.cancel()
                                                    directDragXPx = result.releaseIndicatorX
                                                    awaitingSettleSnap = true
                                                    isDirectDragging = false
                                                    liveHoveredIndex = -1

                                                    if (result.targetIndex != result.startIndex) {
                                                        handledReleaseTarget = result.targetIndex
                                                    }

                                                    settleJob = scope.launch {
                                                        indicatorOffsetPx.snapTo(result.releaseIndicatorX)
                                                        awaitingSettleSnap = false
                                                        if (latestAnimationsEnabled) {
                                                            isSettling = true
                                                            try {
                                                                indicatorOffsetPx.animateTo(
                                                                    targetValue = result.targetIndicatorX,
                                                                    animationSpec = if (liquidGlassEnabled) {
                                                                        releaseSpring
                                                                    } else {
                                                                        tween(durationMillis = 160, easing = LiquidGlassEase)
                                                                    }
                                                                )
                                                            } finally {
                                                                isSettling = false
                                                                gestureSession.markSettled()
                                                            }
                                                        } else {
                                                            indicatorOffsetPx.snapTo(result.targetIndicatorX)
                                                            gestureSession.markSettled()
                                                        }
                                                    }

                                                    if (result.targetIndex != result.startIndex) {
                                                        if (latestHapticsEnabled) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                        latestOnTabSelected(tabs[result.targetIndex])
                                                    }
                                                }

                                                GestureReleaseResult.Ignored -> {
                                                    awaitingSettleSnap = false
                                                    isDirectDragging = false
                                                    liveHoveredIndex = -1
                                                }
                                            }
                                            handledRelease = true
                                            break
                                        }

                                        // Pointer still active & moving
                                        if (!gestureSession.hasCommittedDrag && change.isConsumed) {
                                            gestureSession.cancelActiveGesture()
                                            pressedTabIndex = -1
                                            dragSpeedNorm = 0f
                                            dragDirection = 0f
                                            break
                                        }

                                        val outcome = gestureSession.onMove(
                                            pointerId = down.id.value,
                                            x = change.position.x,
                                            y = change.position.y,
                                            indicatorWidthPx = latestIndicatorWidthPx,
                                            tabBounds = latestBounds,
                                            minIndicatorX = minIndicatorX,
                                            maxIndicatorX = latestMaxIndicatorX,
                                            dragCommitThresholdPx = dragCommitThresholdPx,
                                            verticalConflictThresholdPx = verticalConflictThresholdPx,
                                            tapSlopPx = tapSlopPx
                                        )

                                        when (outcome) {
                                            is MoveOutcome.DirectTrack -> {
                                                if (outcome.shouldConsume) {
                                                    change.consume()
                                                }
                                                val dt = (change.uptimeMillis - lastPointerTime).coerceAtLeast(1L)
                                                val dx = change.position.x - lastPointerX
                                                val instVel = (dx / dt) * 1000f
                                                val instNorm = (abs(instVel) / referenceVelocityPx).coerceIn(0f, 1f)
                                                dragSpeedNorm = dragSpeedNorm * 0.55f + instNorm * 0.45f
                                                if (abs(dx) > 0.5f) {
                                                    dragDirection = if (dx > 0f) 1f else -1f
                                                }
                                                lastPointerX = change.position.x
                                                lastPointerTime = change.uptimeMillis

                                                // Direct 1:1 X update with zero lag or easing
                                                directDragXPx = outcome.indicatorX
                                                liveHoveredIndex = outcome.nearestIndex

                                                if (outcome.nearestIndex != lastHapticTab) {
                                                    lastHapticTab = outcome.nearestIndex
                                                    if (latestHapticsEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                            }

                                            MoveOutcome.TapPending -> Unit

                                            MoveOutcome.Cancelled -> {
                                                pressedTabIndex = -1
                                                dragSpeedNorm = 0f
                                                dragDirection = 0f
                                                break
                                            }

                                            MoveOutcome.Ignored -> Unit
                                        }
                                    }

                                    // Safe cleanup on interrupted or cancelled gesture
                                    if (!handledRelease) {
                                        val wasDiscDrag = isDirectDragging
                                        val releaseXNow = directDragXPx
                                        gestureSession.cancelActiveGesture()
                                        pressedTabIndex = -1
                                        liveHoveredIndex = -1
                                        dragSpeedNorm = 0f
                                        dragDirection = 0f
                                        if (wasDiscDrag) {
                                            val fallbackBounds = latestBounds
                                            val fallbackIndWidth = latestIndicatorWidthPx
                                            val fallbackMaxX = latestMaxIndicatorX
                                            val returnTargetX = CapsuleGestureMath.indicatorXForTab(
                                                tabIndex = latestSelectedIndex,
                                                tabBounds = fallbackBounds,
                                                indicatorWidthPx = fallbackIndWidth,
                                                minX = minIndicatorX,
                                                maxX = fallbackMaxX
                                            )
                                            settleJob?.cancel()
                                            directDragXPx = releaseXNow
                                            awaitingSettleSnap = true
                                            isDirectDragging = false
                                            settleJob = scope.launch {
                                                indicatorOffsetPx.snapTo(releaseXNow)
                                                awaitingSettleSnap = false
                                                if (latestAnimationsEnabled) {
                                                    isSettling = true
                                                    try {
                                                        indicatorOffsetPx.animateTo(
                                                            targetValue = returnTargetX,
                                                            animationSpec = if (liquidGlassEnabled) {
                                                                releaseSpring
                                                            } else {
                                                                tween(durationMillis = 160, easing = LiquidGlassEase)
                                                            }
                                                        )
                                                    } finally {
                                                        isSettling = false
                                                        gestureSession.markSettled()
                                                    }
                                                } else {
                                                    indicatorOffsetPx.snapTo(returnTargetX)
                                                    gestureSession.markSettled()
                                                }
                                            }
                                        } else {
                                            isDirectDragging = false
                                            awaitingSettleSnap = false
                                            gestureSession.reset()
                                        }
                                    }
                                }
                            }
                    ) {
                        // In Normal Mode, render a clean lightweight flat theme-colored pill with zero glass effects.
                        if (!liquidGlassEnabled) {
                            Box(
                                modifier = Modifier
                                    .width(indicatorWidthDp)
                                    .fillMaxHeight()
                                    .padding(vertical = 2.dp)
                                    .graphicsLayer {
                                        translationX = CapsuleGestureMath.clampIndicatorX(
                                            currentIndicatorX(),
                                            minIndicatorX,
                                            maxIndicatorX
                                        )
                                        alpha = 1f - LiquidMorphMath.smoothstep(0f, 0.30f, morphProgressProvider())
                                    }
                                    .clip(CircleShape)
                                    .background(primaryColor.copy(alpha = if (isDark) 0.16f else 0.12f))
                                    .testTag("nav_selection_indicator")
                            )
                        }

                        // On RenderEffect/Canvas fallback tiers (API 24–32, software canvas, or AGSL failure),
                        // render the translucent/blurred+magnified disc BODY under the Row so active icons
                        // stay razor-sharp and are NEVER covered by an opaque backdrop sample.
                        if (liquidGlassEnabled && !useAgslCutoutPath && !isMorphing) {
                            SelectionLensDisc(
                                indicatorWidthDp = indicatorWidthDp,
                                isDark = isDark,
                                liquidAccent = liquidAccent,
                                backdropBaseColor = backdropBaseColor,
                                backdropLayer = effectiveBackdropLayer,
                                backdropState = backdropState,
                                backdropOriginInRoot = backdropOriginInRoot,
                                innerContainerOriginInRoot = { innerContainerOriginInRoot },
                                hasInnerContainerPositioned = { hasInnerContainerPositioned },
                                clampedXProvider = {
                                    CapsuleGestureMath.clampIndicatorX(
                                        currentIndicatorX(),
                                        minIndicatorX,
                                        maxIndicatorX
                                    )
                                },
                                motionSpeedProvider = ::currentMotionSpeedNorm,
                                motionDirProvider = ::currentMotionDirection,
                                isDirectDragging = isDirectDragging,
                                lensRimAlpha = lensRimAlpha,
                                effectiveTier = effectiveTier,
                                isUnderRowFallback = true,
                                onAgslRuntimeFailure = { runtimeAgslFailed = true },
                                backdropSnapshot = activeBitmapSnapshot
                            )
                        }

                        // Five destinations rendered cleanly. In Liquid Glass Mode on API 33+ AGSL,
                        // the Row is recorded into navContentLayer and clipped out under the moving
                        // lens disc so the exact icon & label pixels refract sharply through the lens.
                        // While morphing, skip the capsule-bounded cutout so Explorer & Settings flow
                        // unclipped across the gap into the separate Swipe button.
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (useAgslCutoutPath && navContentLayer != null && !isMorphing) {
                                        Modifier.drawWithContent {
                                            val canRecord = !navContentLayer.isReleased &&
                                                !navContentState.isRecording &&
                                                size.width >= 1f &&
                                                size.height >= 1f &&
                                                drawContext.canvas.nativeCanvas.isHardwareAccelerated
                                            if (!canRecord) {
                                                navContentState.isReady = false
                                                drawContent()
                                                return@drawWithContent
                                            }
                                            var recordedOk = false
                                            navContentState.isRecording = true
                                            try {
                                                val recW = size.width.roundToInt().coerceAtLeast(1)
                                                val recH = size.height.roundToInt().coerceAtLeast(1)
                                                navContentLayer.record(size = IntSize(recW, recH)) {
                                                    this@drawWithContent.drawContent()
                                                }
                                                recordedOk = true
                                            } catch (_: Throwable) {
                                                navContentState.isReady = false
                                            } finally {
                                                navContentState.isRecording = false
                                            }
                                            if (recordedOk && !navContentLayer.isReleased) {
                                                navContentState.isReady =
                                                    navContentLayer.size.width > 0 &&
                                                        navContentLayer.size.height > 0
                                                val clampedX = CapsuleGestureMath.clampIndicatorX(
                                                    currentIndicatorX(),
                                                    minIndicatorX,
                                                    maxIndicatorX
                                                )
                                                val speed = currentMotionSpeedNorm()
                                                val dir = currentMotionDirection()
                                                val stretchX = (1f + speed * 0.14f).coerceAtLeast(1f)
                                                val squashY = (1f / sqrt(stretchX)).safeFinite(1f)
                                                val pivotX = (0.5f - dir * speed * 0.08f)
                                                    .safeFinite(0.5f)
                                                    .coerceIn(0.36f, 0.64f)
                                                val discH = (size.height - discPadTopPx * 2f).coerceAtLeast(1f)
                                                val px = clampedX + indicatorWidthPx * pivotX
                                                val py = discPadTopPx + discH * 0.5f
                                                val sLeft = px - (indicatorWidthPx * pivotX) * stretchX + discCutoutInsetPx
                                                val sRight = px + (indicatorWidthPx * (1f - pivotX)) * stretchX - discCutoutInsetPx
                                                val sTop = py - (discH * 0.5f) * squashY + discCutoutInsetPx
                                                val sBottom = py + (discH * 0.5f) * squashY - discCutoutInsetPx
                                                if (sRight > sLeft && sBottom > sTop) {
                                                    val r = minOf(sRight - sLeft, sBottom - sTop).coerceAtLeast(1f) * 0.5f
                                                    discCutoutPath.reset()
                                                    discCutoutPath.addRoundRect(
                                                        RoundRect(
                                                            rect = Rect(sLeft, sTop, sRight, sBottom),
                                                            cornerRadius = CornerRadius(r, r)
                                                        )
                                                    )
                                                    runCatching {
                                                        clipPath(discCutoutPath, ClipOp.Difference) {
                                                            drawLayer(navContentLayer)
                                                        }
                                                    }.onFailure {
                                                        drawContent()
                                                    }
                                                } else {
                                                    drawContent()
                                                }
                                            } else {
                                                drawContent()
                                            }
                                        }
                                    } else {
                                        Modifier
                                    }
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEachIndexed { index, tab ->
                                val isActive = index == activeDisplayIndex
                                val isPressed = index == pressedTabIndex

                                val transition = updateTransition(
                                    targetState = isActive,
                                    label = "tab_${tab.route}"
                                )
                                val itemTint by transition.animateColor(
                                    transitionSpec = {
                                        tween(
                                            durationMillis = if (isDirectDragging || !animationsEnabled) 0 else 160,
                                            easing = LiquidGlassEase
                                        )
                                    },
                                    label = "tabTint"
                                ) { selected ->
                                    if (selected) activeContentColor else inactiveContentColor
                                }
                                val pressFactor by animateFloatAsState(
                                    targetValue = if (isPressed && effectiveLiquidMotion) 0.94f else 1f,
                                    animationSpec = tween(
                                        durationMillis = if (effectiveLiquidMotion) 110 else 0,
                                        easing = LiquidGlassEase
                                    ),
                                    label = "tabPressFactor"
                                )

                                val tabCenterX = effectiveBounds[index].leftPx +
                                    effectiveBounds[index].widthPx * 0.5f

                                val isAbsorbedByMorph = isCompressedInteractive && index != 0

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .onGloballyPositioned { coords ->
                                            val pos = coords.positionInParent()
                                            val measured = TabSlotBounds(
                                                leftPx = pos.x,
                                                widthPx = coords.size.width.toFloat()
                                            )
                                            if (measuredTabBounds[index] != measured) {
                                                measuredTabBounds[index] = measured
                                            }
                                            val centerInRow = innerPaddingPx + pos.x + coords.size.width * 0.5f
                                            if (centerInRow > 0f && measuredTabCentersInRowPx[index] != centerInRow) {
                                                measuredTabCentersInRowPx[index] = centerInRow
                                                tabCentersVersion++
                                            }
                                        }
                                        .graphicsLayer {
                                            val mp = morphProgressProvider()
                                            if (mp > 0.001f) {
                                                val t = LiquidMorphMath.computeTabTransform(
                                                    index = index,
                                                    progress = mp,
                                                    geometry = latestMorphGeometry,
                                                    arcHeightPx = morphArcHeightPx,
                                                    config = morphConfig
                                                )
                                                translationX = t.translationX
                                                translationY = t.translationY
                                                val s = if (!liquidGlassEnabled && index == 0) 1f else t.scale
                                                scaleX = s
                                                scaleY = s
                                                alpha = t.alpha
                                            } else {
                                                translationX = 0f
                                                translationY = 0f
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = 1f
                                            }
                                        }
                                        .minimumInteractiveComponentSize()
                                        .semantics(mergeDescendants = true) {
                                            selected = isActive
                                            role = Role.Tab
                                            contentDescription = tab.label
                                            if (!isAbsorbedByMorph) {
                                                onClick {
                                                    if (latestHapticsEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                    latestOnTabSelected(tab)
                                                    true
                                                }
                                            }
                                        }
                                        .padding(horizontal = 2.dp, vertical = 3.dp)
                                        .testTag("nav_${tab.route}")
                                ) {
                                    Icon(
                                        imageVector = if (isActive) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = null,
                                        tint = itemTint,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .graphicsLayer {
                                                val mp = morphProgressProvider()
                                                if (effectiveLiquidMotion && mp <= 0.001f) {
                                                    val lensCenter = CapsuleGestureMath.clampIndicatorX(
                                                        currentIndicatorX(),
                                                        minIndicatorX,
                                                        maxIndicatorX
                                                    ) + indicatorWidthPx * 0.5f
                                                    val distSlots = (tabCenterX - lensCenter) / avgSlotWidthPx
                                                    val absDist = abs(distSlots)
                                                    // Subtle Gaussian optical magnification following the moving lens smoothly
                                                    val magField = exp(-(distSlots * distSlots) * 2.1f)
                                                    val scale = (1f + 0.045f * magField) * pressFactor
                                                    // Subtle refraction push gently parting neighbors around the droplet
                                                    val pushSign = if (distSlots >= 0f) 1f else -1f
                                                    val dispField = pushSign * absDist *
                                                        exp(-(distSlots * distSlots) * 1.45f)
                                                    scaleX = scale
                                                    scaleY = scale
                                                    translationX = dispField * maxNeighborDispPx
                                                    translationY = -iconLiftPx * magField
                                                } else {
                                                    scaleX = 1f
                                                    scaleY = 1f
                                                    translationX = 0f
                                                    translationY = 0f
                                                }
                                            }
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    val labelDensity = remember(density.density, density.fontScale) {
                                        Density(
                                            density = density.density,
                                            fontScale = density.fontScale.coerceAtMost(1.15f)
                                        )
                                    }
                                    CompositionLocalProvider(LocalDensity provides labelDensity) {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.5.sp,
                                                lineHeight = 12.sp,
                                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = itemTint,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.graphicsLayer {
                                                val mp = morphProgressProvider()
                                                if (effectiveLiquidMotion && mp <= 0.001f) {
                                                    val lensCenter = CapsuleGestureMath.clampIndicatorX(
                                                        currentIndicatorX(),
                                                        minIndicatorX,
                                                        maxIndicatorX
                                                    ) + indicatorWidthPx * 0.5f
                                                    val distSlots = (tabCenterX - lensCenter) / avgSlotWidthPx
                                                    val absDist = abs(distSlots)
                                                    val magField = exp(-(distSlots * distSlots) * 2.1f)
                                                    val pushSign = if (distSlots >= 0f) 1f else -1f
                                                    val dispField = pushSign * absDist *
                                                        exp(-(distSlots * distSlots) * 1.45f)
                                                    translationX = dispField * (maxNeighborDispPx * 0.6f)
                                                    translationY = labelLiftPx * (1f - magField)
                                                } else {
                                                    translationX = 0f
                                                    translationY = 0f
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // SINGLE precision-crafted Liquid Glass magnifying lens centerpiece:
                        // - On API 33+ AGSL: renders over Row with sharp navContentLayer icon refraction.
                        // - On API 24–32 / shader-failure fallback: renders transparent-center water-drop rim
                        //   and Fresnel overlay over Row while the lens body sits cleanly beneath Row.
                        if (liquidGlassEnabled && useAgslCutoutPath && !isMorphing) {
                            SelectionLensDisc(
                                indicatorWidthDp = indicatorWidthDp,
                                isDark = isDark,
                                liquidAccent = liquidAccent,
                                backdropBaseColor = backdropBaseColor,
                                backdropLayer = effectiveBackdropLayer,
                                backdropState = backdropState,
                                backdropOriginInRoot = backdropOriginInRoot,
                                innerContainerOriginInRoot = { innerContainerOriginInRoot },
                                hasInnerContainerPositioned = { hasInnerContainerPositioned },
                                clampedXProvider = {
                                    CapsuleGestureMath.clampIndicatorX(
                                        currentIndicatorX(),
                                        minIndicatorX,
                                        maxIndicatorX
                                    )
                                },
                                motionSpeedProvider = ::currentMotionSpeedNorm,
                                motionDirProvider = ::currentMotionDirection,
                                isDirectDragging = isDirectDragging,
                                lensRimAlpha = lensRimAlpha,
                                effectiveTier = effectiveTier,
                                isUnderRowFallback = false,
                                onAgslRuntimeFailure = { runtimeAgslFailed = true },
                                navContentLayer = navContentLayer,
                                navContentState = navContentState
                            )
                        } else if (liquidGlassEnabled && !isMorphing) {
                            SelectionLensDiscFrontOverlay(
                                indicatorWidthDp = indicatorWidthDp,
                                isDark = isDark,
                                liquidAccent = liquidAccent,
                                clampedXProvider = {
                                    CapsuleGestureMath.clampIndicatorX(
                                        currentIndicatorX(),
                                        minIndicatorX,
                                        maxIndicatorX
                                    )
                                },
                                motionSpeedProvider = ::currentMotionSpeedNorm,
                                motionDirProvider = ::currentMotionDirection,
                                lensRimAlpha = lensRimAlpha
                            )
                        }
                    }
                }
            }

            // Separate Matching SWIPE CLEANER Floating Button (stationary right anchor)
            SwipeClearActionButton(
                hapticFeedbackEnabled = hapticFeedbackEnabled,
                animationsEnabled = animationsEnabled,
                liquidGlassEnabled = liquidGlassEnabled,
                primaryColor = primaryColor,
                liquidAccent = liquidAccent,
                backdropLayer = effectiveBackdropLayer,
                backdropState = backdropState,
                backdropOriginInRoot = backdropOriginInRoot,
                effectiveTier = effectiveTier,
                backdropSnapshot = activeBitmapSnapshot,
                isMorphing = isMorphing,
                morphProgressProvider = morphProgressProvider,
                morphConfig = morphConfig,
                modifier = Modifier.onGloballyPositioned { coords ->
                    val r = coords.size.width * 0.5f
                    val cx = coords.positionInParent().x + r
                    if (r > 0f && measuredSwipeRadiusPx != r) measuredSwipeRadiusPx = r
                    if (cx > 0f && measuredSwipeCenterXPx != cx) measuredSwipeCenterXPx = cx
                },
                onClick = {
                    morphController?.animateToExpanded()
                    onSwipeClearClick()
                }
            )
        }
    }
    }
}

@Composable
private fun SwipeClearActionButton(
    hapticFeedbackEnabled: Boolean,
    animationsEnabled: Boolean,
    liquidGlassEnabled: Boolean,
    primaryColor: Color,
    liquidAccent: Color,
    backdropLayer: GraphicsLayer?,
    backdropState: BackdropLayerState?,
    backdropOriginInRoot: (() -> Offset)?,
    effectiveTier: LiquidGlassRenderTier = LiquidGlassCapabilities.detect().tier,
    backdropSnapshot: LiquidBackdropSnapshot? = null,
    isMorphing: Boolean = false,
    morphProgressProvider: () -> Float = { 0f },
    morphConfig: LiquidMorphConfig = LiquidMorphConfig(),
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val glass = LocalGlassTokens.current
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val backdropBaseColor = MaterialTheme.colorScheme.background
    val isDark = backdropBaseColor.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.5f
    }
    val hasLiveBlur = liquidGlassEnabled && backdropLayer != null &&
        (effectiveTier == LiquidGlassRenderTier.AGSL_SHADER ||
            effectiveTier == LiquidGlassRenderTier.RENDER_EFFECT_BLUR ||
            (effectiveTier == LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP && backdropSnapshot != null))
    val cornerPx = with(density) { (SWIPE_CLEAR_SIZE / 2).toPx() }
    val effectiveLiquidMotion = liquidGlassEnabled && animationsEnabled

    // Calm non-bouncing fade/subtle settle on first appearance (Liquid Glass Mode only)
    val entranceScale = remember { Animatable(if (effectiveLiquidMotion) 0.96f else 1f) }
    val entranceAlpha = remember { Animatable(if (effectiveLiquidMotion) 0f else 1f) }
    LaunchedEffect(effectiveLiquidMotion) {
        if (effectiveLiquidMotion) {
            launch {
                entranceScale.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 200, easing = LiquidGlassEase)
                )
            }
            launch {
                entranceAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 200, easing = LiquidGlassEase)
                )
            }
        } else {
            entranceScale.snapTo(1f)
            entranceAlpha.snapTo(1f)
        }
    }

    // Soft liquid perimeter ripple traveling around the circular edge on press (Liquid Glass Mode only)
    val pressRipplePhase = remember { Animatable(1f) }
    LaunchedEffect(isPressed, effectiveLiquidMotion) {
        if (isPressed && effectiveLiquidMotion) {
            pressRipplePhase.snapTo(0f)
            pressRipplePhase.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 480,
                    easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                )
            )
        } else if (!effectiveLiquidMotion) {
            pressRipplePhase.snapTo(1f)
        }
    }

    // Subtle optical magnification & controlled elastic press response (Liquid Glass Mode only)
    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed && liquidGlassEnabled) 1f else 0f,
        animationSpec = if (effectiveLiquidMotion) {
            spring(dampingRatio = 0.85f, stiffness = 460f)
        } else {
            tween(0)
        },
        label = "swipeClearDropProgress"
    )

    val swipeIntensityProfile = remember(glass.glassIntensity) {
        resolveGlassIntensityProfile(glass.glassIntensity)
    }
    val buttonSurface = when {
        !liquidGlassEnabled && glass.isAmoled -> Color(0xF511141B)
        !liquidGlassEnabled && isDark -> Color(0xF5161B24)
        !liquidGlassEnabled -> glass.navBarSurface
        hasLiveBlur && glass.isAmoled -> Color(0xFF080C14).copy(alpha = swipeIntensityProfile.amoledTintAlpha)
        hasLiveBlur && isDark -> Color(0xFF0B1018).copy(alpha = swipeIntensityProfile.darkTintAlpha)
        hasLiveBlur -> Color(0xFFF1F5FA).copy(alpha = swipeIntensityProfile.lightTintAlpha)
        glass.isAmoled -> Color(0xFF0B0E16).copy(alpha = swipeIntensityProfile.fallbackAmoledTintAlpha)
        isDark -> Color(0xFF10151E).copy(alpha = swipeIntensityProfile.fallbackDarkTintAlpha)
        else -> Color(0xFFF1F5FA).copy(alpha = swipeIntensityProfile.fallbackLightTintAlpha)
    }
    val borderBrush = remember(isDark, liquidAccent) {
        Brush.verticalGradient(
            colors = listOf(
                if (isDark) Color.White.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.60f),
                liquidAccent.copy(alpha = if (isDark) 0.18f else 0.16f),
                if (isDark) Color.White.copy(alpha = 0.18f) else liquidAccent.copy(alpha = 0.18f)
            )
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(SWIPE_CLEAR_SIZE)
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                val pulse = if (liquidGlassEnabled) {
                    LiquidMorphMath.anchorPulse(morphProgressProvider(), morphConfig)
                } else {
                    0f
                }
                // Organic subtle elastic compression/swell on press + symmetrical morph absorption swell
                val sx = (if (liquidGlassEnabled) entranceScale.value * (1f + 0.035f * pressProgress) else 1f) * (1f + pulse)
                val sy = (if (liquidGlassEnabled) entranceScale.value * (1f - 0.020f * pressProgress) else 1f) * (1f + pulse)
                scaleX = sx
                scaleY = sy
                alpha = if (liquidGlassEnabled) entranceAlpha.value else 1f
            }
            .then(
                if (!isMorphing) {
                    Modifier
                        .shadow(
                            elevation = if (liquidGlassEnabled) 10.dp else 4.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = if (isDark) 0.48f else 0.12f),
                            spotColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.10f)
                        )
                        .clip(CircleShape)
                        .then(
                            if (liquidGlassEnabled) {
                                Modifier.border(
                                    width = 0.5.dp,
                                    brush = borderBrush,
                                    shape = CircleShape
                                )
                            } else {
                                Modifier
                                    .background(buttonSurface, CircleShape)
                                    .border(
                                        width = 0.75.dp,
                                        color = glass.glassBorder,
                                        shape = CircleShape
                                    )
                            }
                        )
                } else {
                    Modifier.clip(CircleShape)
                }
            )
            .semantics {
                role = Role.Button
                contentDescription = "Swipe Cleaner"
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (hapticFeedbackEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                }
            )
            .testTag("nav_swipe_clear_button")
    ) {
        if (liquidGlassEnabled && !isMorphing) {
            LiquidGlassBackdropLayer(
                shape = CircleShape,
                cornerRadiusPx = cornerPx,
                isDark = isDark,
                tintFill = buttonSurface,
                backdropBaseColor = backdropBaseColor,
                backdropLayer = backdropLayer,
                backdropState = backdropState,
                backdropOriginInRoot = backdropOriginInRoot,
                effectiveTier = effectiveTier,
                backdropSnapshot = backdropSnapshot,
                isCircularDroplet = true,
                accentWashColor = liquidAccent.copy(
                    alpha = if (isDark) 0.08f + 0.08f * pressProgress else 0.06f + 0.06f * pressProgress
                ),
                lensStateProvider = { surfaceSize ->
                    val rp = pressRipplePhase.value
                    PerimeterLensState(
                        focusX = surfaceSize.width * 0.5f,
                        focusMagStrength = 0.72f + 0.55f * pressProgress,
                        rippleOriginX = surfaceSize.width * 0.5f,
                        ripplePhase = rp,
                        rippleStrength = if (rp < 0.99f && effectiveLiquidMotion) 1f else 0f
                    )
                }
            )
        }
        Icon(
            imageVector = Icons.Rounded.Swipe,
            contentDescription = null,
            tint = if (liquidGlassEnabled) {
                lerp(primaryColor, Color.White, if (isDark) 0.14f + 0.16f * pressProgress else 0f)
            } else {
                primaryColor
            },
            modifier = Modifier
                .size(25.dp)
                .graphicsLayer {
                    val iconMag = if (liquidGlassEnabled) 1f + 0.10f * pressProgress else 1f
                    scaleX = iconMag
                    scaleY = iconMag
                }
        )
    }
}
