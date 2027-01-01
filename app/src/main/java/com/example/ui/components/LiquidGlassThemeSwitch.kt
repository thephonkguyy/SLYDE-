package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val UNIT_MOON_RADIUS = 100f

internal enum class EclipseThemeStage {
    SUN,
    ECLIPSE,
    CRESCENT_MOON
}

internal data class EclipseThemeVisualState(
    val progress: Float,
    val stage: EclipseThemeStage,
    val sunAlpha: Float,
    val sunRayFactor: Float,
    val eclipseAmount: Float,
    val coronaAlpha: Float,
    val moonAlpha: Float,
    val lensScaleX: Float,
    val lensScaleY: Float,
    val capsuleScaleX: Float,
    val capsuleScaleY: Float,
    val iconMagnification: Float,
    val occluderNormalizedOffset: Float
)

/**
 * Pure deterministic mapping from continuous switch [progress] (`0f` = Light/Sun, `1f` = Dark/Moon)
 * into the three signature visual stages:
 *   1. SUN (`0f..0.28f`)
 *   2. ECLIPSE (`>0.28f..<0.72f`, peaking smoothly at totality `0.50f` with golden-white corona)
 *   3. CRESCENT_MOON (`0.72f..1.0f`)
 *
 * When [liquidGlassEnabled] is `false`, optical lens/capsule deformation is locked to `1f`
 * while the exact same Sun → Eclipse → Crescent Moon animation remains intact.
 */
internal fun computeEclipseThemeTransition(
    progress: Float,
    velocity: Float = 0f,
    liquidGlassEnabled: Boolean = true
): EclipseThemeVisualState {
    val p = progress.coerceIn(0f, 1f)

    val stage = when {
        p <= 0.28f -> EclipseThemeStage.SUN
        p >= 0.72f -> EclipseThemeStage.CRESCENT_MOON
        else -> EclipseThemeStage.ECLIPSE
    }

    // Smooth overlapping fades prevent sudden icon disappearing or jumping
    val sunAlpha = when {
        p <= 0.20f -> 1f
        p < 0.46f -> smoothStep(1f - (p - 0.20f) / 0.26f)
        else -> 0f
    }
    val sunRayFactor = when {
        p <= 0.14f -> 1f
        p < 0.42f -> smoothStep(1f - (p - 0.14f) / 0.28f)
        else -> 0f
    }

    // Continuous sine bell peaked exactly at totality (0.50f); zero at both endpoints
    val eclipseAmount = when {
        p <= 0.16f || p >= 0.84f -> 0f
        else -> {
            val u = ((p - 0.16f) / 0.68f).coerceIn(0f, 1f)
            sin(u * PI).toFloat().coerceIn(0f, 1f)
        }
    }
    val coronaAlpha = (eclipseAmount * eclipseAmount).let { sq ->
        maxOf(sq, eclipseAmount * 0.72f).coerceIn(0f, 1f)
    }

    // Crescent moon emerges cleanly and continuously past eclipse peak
    val moonAlpha = when {
        p <= 0.54f -> 0f
        p < 0.80f -> smoothStep((p - 0.54f) / 0.26f)
        else -> 1f
    }

    // Smooth continuous cosine sweep of dark moon across the sun (0.0 at p=0.50 totality)
    val occluderNormalizedOffset = when {
        p <= 0.16f -> 1.75f
        p >= 0.84f -> -0.68f
        else -> {
            val u = ((p - 0.16f) / 0.68f).coerceIn(0f, 1f)
            if (u <= 0.5f) {
                lerp(1.75f, 0f, smoothStep(u * 2f))
            } else {
                lerp(0f, -0.68f, smoothStep((u - 0.5f) * 2f))
            }
        }
    }

    val motionBell = sin(p * PI).toFloat().coerceIn(0f, 1f)
    val velNorm = (abs(velocity) / 4.2f).coerceIn(0f, 1f)
    val energy = maxOf(motionBell * 0.85f, velNorm).coerceIn(0f, 1f)

    // Keep the lens crisp & nearly circular throughout movement with only a subtle optical breath
    val lensScaleX = if (liquidGlassEnabled) {
        (1f + 0.042f * energy).coerceIn(0.985f, 1.048f)
    } else 1f
    val lensScaleY = if (liquidGlassEnabled) {
        (1f + 0.014f * eclipseAmount - 0.016f * velNorm).coerceIn(0.980f, 1.022f)
    } else 1f
    val capsuleScaleX = if (liquidGlassEnabled) 1f + 0.012f * energy else 1f
    val capsuleScaleY = if (liquidGlassEnabled) 1f - 0.008f * energy else 1f
    val iconMagnification = if (liquidGlassEnabled) 1f + 0.06f * eclipseAmount else 1f

    return EclipseThemeVisualState(
        progress = p,
        stage = stage,
        sunAlpha = sunAlpha,
        sunRayFactor = sunRayFactor,
        eclipseAmount = eclipseAmount,
        coronaAlpha = coronaAlpha,
        moonAlpha = moonAlpha,
        lensScaleX = lensScaleX,
        lensScaleY = lensScaleY,
        capsuleScaleX = capsuleScaleX,
        capsuleScaleY = capsuleScaleY,
        iconMagnification = iconMagnification,
        occluderNormalizedOffset = occluderNormalizedOffset
    )
}

private fun smoothStep(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun buildUnitCrescentMoonPath(): Path {
    val outer = Path().apply {
        addOval(Rect(-UNIT_MOON_RADIUS, -UNIT_MOON_RADIUS, UNIT_MOON_RADIUS, UNIT_MOON_RADIUS))
    }
    val cutoutR = UNIT_MOON_RADIUS * 0.84f
    val cutoutCx = UNIT_MOON_RADIUS * 0.44f
    val cutoutCy = -UNIT_MOON_RADIUS * 0.18f
    val cutout = Path().apply {
        addOval(Rect(cutoutCx - cutoutR, cutoutCy - cutoutR, cutoutCx + cutoutR, cutoutCy + cutoutR))
    }
    return Path().apply {
        op(outer, cutout, PathOperation.Difference)
    }
}

/**
 * Interactive iOS-inspired Liquid Glass Dark / Light Theme Switch with the signature
 * continuous three-stage **Sun ↔ Eclipse (with golden-white corona) ↔ Crescent Moon** spring animation.
 *
 * Engineered for stable 60 FPS on Android 11+ (including Vivo V15 Pro / Qualcomm Adreno 612
 * OpenGL ES 3.2):
 * - Zero per-frame Compose recompositions (`progress.value` is read only inside Draw/Layer phases).
 * - Zero per-frame bitmap or `Path.op` allocations (crescent moon silhouette is precomputed once).
 * - Hardware rounded-rect clipping (`Modifier.clip(RoundedCornerShape(percent = 50))`) eliminates
 *   jagged path-clip fringes along capsule boundaries.
 * - Continuous color blending eliminates midpoint `t == 0.5` black flashes.
 * - Single spring animation supports smooth reversal on rapid repeated taps with no stalls.
 */
@Composable
fun LiquidGlassThemeSwitch(
    isDarkMode: Boolean,
    onToggleTheme: (targetIsDark: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    liquidGlassEnabled: Boolean = LocalGlassTokens.current.liquidGlassEnabled,
    animationsEnabled: Boolean = LocalSlydeMotion.current.effectiveAnimationsEnabled
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val latestOnToggle by rememberUpdatedState(onToggleTheme)
    val latestIsDark by rememberUpdatedState(isDarkMode)
    val latestAnimationsEnabled by rememberUpdatedState(animationsEnabled)

    val progress = remember { Animatable(if (isDarkMode) 1f else 0f) }
    val unitCrescentPath = remember { buildUnitCrescentMoonPath() }

    var transitionJob by remember { mutableStateOf<Job?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    var logicalTargetDark by remember { mutableStateOf(isDarkMode) }

    // Keep logical target synced when theme changes externally (e.g., AMOLED toggle or restore)
    LaunchedEffect(isDarkMode) {
        if (!isDragging && (transitionJob?.isActive != true)) {
            logicalTargetDark = isDarkMode
            val target = if (isDarkMode) 1f else 0f
            if (abs(progress.value - target) > 0.004f) {
                if (latestAnimationsEnabled) {
                    progress.animateTo(
                        targetValue = target,
                        animationSpec = spring(
                            dampingRatio = 0.84f,
                            stiffness = 260f
                        )
                    )
                } else {
                    progress.snapTo(target)
                }
            }
        }
    }

    val startSpringTo: (Boolean) -> Unit = { targetDark ->
        val targetValue = if (targetDark) 1f else 0f
        logicalTargetDark = targetDark
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        transitionJob?.cancel()
        transitionJob = scope.launch {
            if (!latestAnimationsEnabled) {
                progress.snapTo(targetValue)
                latestOnToggle(targetDark)
                return@launch
            }
            var dispatched = false
            try {
                progress.animateTo(
                    targetValue = targetValue,
                    animationSpec = spring(
                        dampingRatio = 0.80f,
                        stiffness = 210f
                    )
                ) {
                    if (!dispatched) {
                        val crossedCenter = if (targetDark) value >= 0.50f else value <= 0.50f
                        if (crossedCenter) {
                            dispatched = true
                            latestOnToggle(targetDark)
                        }
                    }
                }
                if (!dispatched) {
                    latestOnToggle(targetDark)
                }
            } catch (_: CancellationException) {
                // Smoothly superseded by a rapid reverse tap or drag; no error, no glitch.
            }
        }
    }

    val trackW = 122.dp
    val trackH = 54.dp
    val capsuleShape = remember { RoundedCornerShape(percent = 50) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                stateDescription = if (isDarkMode) "Dark mode" else "Light mode"
                contentDescription = if (isDarkMode) {
                    "Theme switch, Dark mode active. Tap to switch to Light mode."
                } else {
                    "Theme switch, Light mode active. Tap to switch to Dark mode."
                }
                onClick {
                    startSpringTo(!logicalTargetDark)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val currentRef = if (transitionJob?.isActive == true) logicalTargetDark else latestIsDark
                    val tappedRightHalf = offset.x >= size.width * 0.5f
                    val targetDark = if (tappedRightHalf == currentRef) !currentRef else tappedRightHalf
                    startSpringTo(targetDark)
                }
            }
            .pointerInput(Unit) {
                var startX = 0f
                var startProgress = 0f
                var dragRange = 1f
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        transitionJob?.cancel()
                        isDragging = true
                        startX = offset.x
                        startProgress = progress.value
                        val insetPx = size.height * 0.085f
                        val lensDPx = size.height - insetPx * 2f
                        dragRange = (size.width - insetPx * 2f - lensDPx).coerceAtLeast(1f)
                    },
                    onDragCancel = {
                        if (!isDragging) return@detectHorizontalDragGestures
                        isDragging = false
                        startSpringTo(progress.value >= 0.5f)
                    },
                    onDragEnd = {
                        if (!isDragging) return@detectHorizontalDragGestures
                        isDragging = false
                        startSpringTo(progress.value >= 0.5f)
                    },
                    onHorizontalDrag = { change, _ ->
                        if (!isDragging) return@detectHorizontalDragGestures
                        change.consume()
                        val delta = change.position.x - startX
                        val next = (startProgress + delta / dragRange).coerceIn(0f, 1f)
                        scope.launch { progress.snapTo(next) }
                    }
                )
            }
    ) {
        Canvas(
            modifier = Modifier
                .width(trackW)
                .height(trackH)
                .graphicsLayer {
                    val v = computeEclipseThemeTransition(
                        progress = progress.value,
                        velocity = progress.velocity,
                        liquidGlassEnabled = liquidGlassEnabled
                    )
                    scaleX = v.capsuleScaleX
                    scaleY = v.capsuleScaleY
                }
                .clip(capsuleShape)
        ) {
            val w = size.width
            val h = size.height
            val r = h * 0.5f
            val corner = CornerRadius(r, r)
            val vis = computeEclipseThemeTransition(
                progress = progress.value,
                velocity = progress.velocity,
                liquidGlassEnabled = liquidGlassEnabled
            )
            val t = vis.progress

            val inset = h * 0.085f
            val baseLensD = h - inset * 2f
            val baseLensR = baseLensD * 0.5f
            val leftCenterX = inset + baseLensR
            val rightCenterX = w - inset - baseLensR
            val centerX = leftCenterX + (rightCenterX - leftCenterX) * t
            val centerY = h * 0.5f

            // === TRACK BACKGROUND ===
            if (!liquidGlassEnabled) {
                // Clean Flat Mode capsule (zero optical reflections, refraction, or Fresnel rim)
                val flatColor = lerp(Color(0xFFE3E8F0), Color(0xFF101319), t)
                drawRect(color = flatColor)
            } else {
                // Continuous optical Liquid Glass capsule (zero hard midpoint flip, zero black flash)
                val trackTop = lerp(Color(0xFFEBF0F8), Color(0xFF0E121B), t)
                val trackBot = lerp(Color(0xFFD5DEEC), Color(0xFF04060A), t)
                drawRect(
                    brush = Brush.verticalGradient(listOf(trackTop, trackBot))
                )

                // Internal glass depth absorption strictly along top & bottom margins
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = lerp(0.045f, 0.16f, t)),
                        0.26f to Color.Transparent,
                        0.74f to Color.Transparent,
                        1.00f to Color.Black.copy(alpha = lerp(0.060f, 0.22f, t))
                    )
                )

                // Continuous optical focal luminosity swell tracking the moving lens
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = lerp(0.28f, 0.14f, t) * (0.75f + 0.35f * vis.eclipseAmount)),
                            Color(0xFF9BE7FF).copy(alpha = lerp(0.09f, 0.07f, t)),
                            Color.Transparent
                        ),
                        center = Offset(centerX, centerY),
                        radius = h * 1.15f
                    ),
                    radius = h * 1.15f,
                    center = Offset(centerX, centerY)
                )

                // Subtle golden atmospheric corona glow warming the capsule center during totality
                if (vis.coronaAlpha > 0.02f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFCA62).copy(alpha = 0.28f * vis.coronaAlpha),
                                Color(0xFFFFF4D2).copy(alpha = 0.10f * vis.coronaAlpha),
                                Color.Transparent
                            ),
                            center = Offset(centerX, centerY),
                            radius = h * 0.90f
                        ),
                        radius = h * 0.90f,
                        center = Offset(centerX, centerY)
                    )
                }

                // Delicate chromatic dispersion lip along outer capsule curves
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF8BE2FF).copy(alpha = lerp(0.18f, 0.14f, t)),
                            Color.Transparent,
                            Color(0xFFFFD8B2).copy(alpha = lerp(0.10f, 0.08f, t)),
                            Color(0xFF70D6FF).copy(alpha = lerp(0.16f, 0.12f, t))
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    ),
                    alpha = 0.65f
                )
            }

            // === AMBIENT INACTIVE SIDE ICONS ON TRACK ===
            // Fade completely before the moving lens ever touches them to avoid ghosting
            val trackSunAlpha = smoothStep((t - 0.34f) / 0.38f) * 0.44f
            if (trackSunAlpha > 0.01f) {
                drawSunIcon(
                    center = Offset(leftCenterX, centerY),
                    radius = baseLensR * 0.45f,
                    color = lerp(Color(0xFF475569), Color(0xFFB8C4D8), t).copy(alpha = trackSunAlpha),
                    rayScale = 1f
                )
            }
            val trackMoonAlpha = smoothStep((0.66f - t) / 0.38f) * 0.40f
            if (trackMoonAlpha > 0.01f) {
                rotate(degrees = -20f, pivot = Offset(rightCenterX, centerY)) {
                    drawCrescentMoonPath(
                        unitPath = unitCrescentPath,
                        center = Offset(rightCenterX, centerY),
                        radius = baseLensR * 0.45f,
                        color = lerp(Color(0xFF475569), Color.White, t).copy(alpha = trackMoonAlpha)
                    )
                }
            }

            // === MOVABLE CIRCULAR LENS / THUMB ===
            val lensW = (baseLensD * vis.lensScaleX).coerceAtMost(w - inset * 1.2f)
            val lensH = (baseLensD * vis.lensScaleY).coerceAtMost(h - inset * 0.5f)
            val isEffectivelyCircle = abs(lensW - lensH) < 0.75f
            val lensR = minOf(lensW, lensH) * 0.5f
            val clampedCenterX = centerX.coerceIn(
                inset * 0.6f + lensW * 0.5f,
                w - inset * 0.6f - lensW * 0.5f
            )
            val topLeft = Offset(clampedCenterX - lensW * 0.5f, centerY - lensH * 0.5f)
            val lensSize = Size(lensW, lensH)
            val lensCenter = Offset(clampedCenterX, centerY)

            if (!liquidGlassEnabled) {
                // Clean Flat circular thumb
                val shadowColor = Color.Black.copy(alpha = lerp(0.14f, 0.30f, t))
                val thumbColor = lerp(Color.White, Color(0xFF202634), t)
                drawCircle(
                    color = shadowColor,
                    radius = baseLensR,
                    center = Offset(clampedCenterX, centerY + 1.dp.toPx())
                )
                drawCircle(
                    color = thumbColor,
                    radius = baseLensR,
                    center = lensCenter
                )
            } else {
                // Soft grounding optical shadow
                if (isEffectivelyCircle) {
                    drawCircle(
                        color = Color.Black.copy(alpha = lerp(0.16f, 0.46f, t)),
                        radius = lensR,
                        center = Offset(clampedCenterX, centerY + 1.8.dp.toPx())
                    )
                } else {
                    drawOval(
                        color = Color.Black.copy(alpha = lerp(0.16f, 0.46f, t)),
                        topLeft = Offset(topLeft.x, topLeft.y + 1.8.dp.toPx()),
                        size = lensSize
                    )
                }

                // Opaque-enough refractive glass core so track never bleeds/ghosts through icons
                val lensTop = lerp(Color(0xFFFFFFFF), Color(0xFF2E384C), t)
                val lensBot = lerp(Color(0xFFEEF3FA), Color(0xFF101622), t)
                val lensFillBrush = Brush.verticalGradient(
                    colors = listOf(lensTop, lensBot),
                    startY = topLeft.y,
                    endY = topLeft.y + lensH
                )
                if (isEffectivelyCircle) {
                    drawCircle(brush = lensFillBrush, radius = lensR, center = lensCenter)
                } else {
                    drawOval(brush = lensFillBrush, topLeft = topLeft, size = lensSize)
                }

                // Soft convex dome magnification sheen inside the glass bubble
                val domeBrush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = lerp(0.42f, 0.22f, t)),
                        Color.Transparent
                    ),
                    center = Offset(clampedCenterX - lensW * 0.14f, centerY - lensH * 0.22f),
                    radius = maxOf(lensW, lensH) * 0.58f
                )
                if (isEffectivelyCircle) {
                    drawCircle(brush = domeBrush, radius = lensR, center = lensCenter)
                } else {
                    drawOval(brush = domeBrush, topLeft = topLeft, size = lensSize)
                }

                // Curved upper glass specular highlight
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = lerp(0.66f, 0.34f, t)),
                            Color.Transparent
                        ),
                        startY = topLeft.y + lensH * 0.08f,
                        endY = topLeft.y + lensH * 0.42f
                    ),
                    topLeft = Offset(topLeft.x + lensW * 0.19f, topLeft.y + lensH * 0.08f),
                    size = Size(lensW * 0.62f, lensH * 0.30f)
                )
            }

            // === SIGNATURE THREE-STAGE SYMBOL: SUN ↔ ECLIPSE (CORONA) ↔ CRESCENT MOON ===
            val glyphR = minOf(lensW, lensH) * 0.30f * vis.iconMagnification

            // Stage 1: Crisp Sun icon (dark slate ink in Light Mode for high contrast)
            if (vis.sunAlpha > 0.01f) {
                val sunTint = lerp(Color(0xFF1A202C), Color(0xFFFFD166), vis.eclipseAmount * 0.85f)
                    .copy(alpha = vis.sunAlpha)
                drawSunIcon(
                    center = lensCenter,
                    radius = glyphR,
                    color = sunTint,
                    rayScale = vis.sunRayFactor
                )
            }

            // Stage 2: Solar Eclipse moment with dark circular moon & thin luminous golden-white corona
            if (vis.eclipseAmount > 0.01f) {
                drawEclipseMoment(
                    center = lensCenter,
                    radius = glyphR * (0.94f + 0.08f * vis.eclipseAmount),
                    eclipseAmount = vis.eclipseAmount,
                    coronaAlpha = vis.coronaAlpha,
                    occluderOffsetNorm = vis.occluderNormalizedOffset,
                    lensBackgroundColor = if (liquidGlassEnabled) {
                        lerp(Color(0xFFF6F9FD), Color(0xFF171E2C), t)
                    } else {
                        lerp(Color.White, Color(0xFF202634), t)
                    }
                )
            }

            // Stage 3: Clean white Crescent Moon (Dark Mode), zero per-frame Path.op
            if (vis.moonAlpha > 0.01f) {
                val moonAngle = -20f - (1f - vis.moonAlpha) * 22f
                rotate(degrees = moonAngle, pivot = lensCenter) {
                    drawCrescentMoonPath(
                        unitPath = unitCrescentPath,
                        center = lensCenter,
                        radius = glyphR * (0.90f + 0.10f * vis.moonAlpha),
                        color = Color.White.copy(alpha = vis.moonAlpha)
                    )
                }
            }

            // === OPTICAL GLASS RIM, FRESNEL HIGHLIGHTS & FRONT MENISCUS (Liquid Glass ON only) ===
            if (liquidGlassEnabled) {
                val rimInset = 0.65.dp.toPx()
                val rimStrokeW = 1.15.dp.toPx()
                val rimTopLeft = Offset(topLeft.x + rimInset, topLeft.y + rimInset)
                val rimSize = Size(
                    (lensW - rimInset * 2f).coerceAtLeast(1f),
                    (lensH - rimInset * 2f).coerceAtLeast(1f)
                )
                val lensRimBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = lerp(0.86f, 0.56f, t)),
                        lerp(Color(0x669BE7FF), Color(0x44C8D8F0), t),
                        Color.White.copy(alpha = lerp(0.28f, 0.24f, t))
                    ),
                    startY = rimTopLeft.y,
                    endY = rimTopLeft.y + rimSize.height
                )
                if (isEffectivelyCircle) {
                    drawCircle(
                        brush = lensRimBrush,
                        radius = (lensR - rimInset).coerceAtLeast(1f),
                        center = lensCenter,
                        style = Stroke(width = rimStrokeW)
                    )
                } else {
                    drawOval(
                        brush = lensRimBrush,
                        topLeft = rimTopLeft,
                        size = rimSize,
                        style = Stroke(width = rimStrokeW)
                    )
                }

                // Golden edge bounce lighting hugging the glass bubble during eclipse totality
                if (vis.coronaAlpha > 0.05f) {
                    val bounceColor = Color(0xFFFFD878).copy(alpha = 0.34f * vis.coronaAlpha)
                    if (isEffectivelyCircle) {
                        drawCircle(
                            color = bounceColor,
                            radius = (lensR - rimInset).coerceAtLeast(1f),
                            center = lensCenter,
                            style = Stroke(width = 1.35.dp.toPx())
                        )
                    } else {
                        drawOval(
                            color = bounceColor,
                            topLeft = rimTopLeft,
                            size = rimSize,
                            style = Stroke(width = 1.35.dp.toPx())
                        )
                    }
                }

                // Upper & lower smooth meniscus lip reflections on outer capsule
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = lerp(0.46f, 0.20f, t)),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = h * 0.16f
                    )
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = lerp(0.22f, 0.10f, t))
                        ),
                        startY = h * 0.84f,
                        endY = h
                    )
                )

                // Crisp inset silver Fresnel border inside the hardware-clipped capsule boundary
                val borderW = 1.1.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = lerp(0.84f, 0.44f, t)),
                            Color(0xFFBAC8DC).copy(alpha = lerp(0.32f, 0.18f, t)),
                            Color.White.copy(alpha = lerp(0.56f, 0.28f, t))
                        )
                    ),
                    topLeft = Offset(borderW * 0.5f, borderW * 0.5f),
                    size = Size(w - borderW, h - borderW),
                    cornerRadius = CornerRadius(r - borderW * 0.5f, r - borderW * 0.5f),
                    style = Stroke(width = borderW)
                )
            } else {
                // Crisp subtle hairline border for Flat Mode
                val borderW = 1.0.dp.toPx()
                drawRoundRect(
                    color = lerp(Color(0x220F172A), Color(0x2EFFFFFF), t),
                    topLeft = Offset(borderW * 0.5f, borderW * 0.5f),
                    size = Size(w - borderW, h - borderW),
                    cornerRadius = CornerRadius(r - borderW * 0.5f, r - borderW * 0.5f),
                    style = Stroke(width = borderW)
                )
            }
        }
    }
}

private fun DrawScope.drawSunIcon(
    center: Offset,
    radius: Float,
    color: Color,
    rayScale: Float
) {
    drawCircle(
        color = color,
        radius = radius * 0.46f,
        center = center
    )
    if (rayScale > 0.04f) {
        val rayInner = radius * 0.68f
        val rayOuter = rayInner + (radius * 0.30f) * rayScale
        val strokeW = maxOf(radius * 0.14f, 1.4.dp.toPx())
        for (i in 0 until 8) {
            val angleRad = (i * 45.0) * PI / 180.0
            val dx = cos(angleRad).toFloat()
            val dy = sin(angleRad).toFloat()
            drawLine(
                color = color,
                start = Offset(center.x + dx * rayInner, center.y + dy * rayInner),
                end = Offset(center.x + dx * rayOuter, center.y + dy * rayOuter),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawEclipseMoment(
    center: Offset,
    radius: Float,
    eclipseAmount: Float,
    coronaAlpha: Float,
    occluderOffsetNorm: Float,
    lensBackgroundColor: Color
) {
    val diskR = radius * 0.62f

    // 1. Soft radiant golden-white corona halo
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFF8DC).copy(alpha = 0.85f * coronaAlpha),
                Color(0xFFFFCE67).copy(alpha = 0.58f * coronaAlpha),
                Color(0xFFFFA726).copy(alpha = 0.22f * coronaAlpha),
                Color.Transparent
            ),
            center = center,
            radius = diskR * 1.95f
        ),
        radius = diskR * 1.95f,
        center = center
    )

    // 2. Solar disk
    drawCircle(
        color = lerp(Color(0xFFFFC145), Color(0xFFFFF6D6), coronaAlpha)
            .copy(alpha = (0.94f * eclipseAmount).coerceIn(0f, 1f)),
        radius = diskR,
        center = center
    )

    // 3. Thin luminous golden-white corona rim at totality
    if (coronaAlpha > 0.04f) {
        drawCircle(
            color = Color(0xFFFFD166).copy(alpha = 0.50f * coronaAlpha),
            radius = diskR * 1.07f,
            center = center,
            style = Stroke(width = maxOf(diskR * 0.19f, 2.0.dp.toPx()))
        )
        drawCircle(
            color = Color(0xFFFFFBE6).copy(alpha = 0.94f * coronaAlpha),
            radius = diskR * 1.02f,
            center = center,
            style = Stroke(width = maxOf(diskR * 0.085f, 1.1.dp.toPx()))
        )
    }

    // 4. Dark circular moon occluder gliding smoothly across the sun
    val occluderCenter = Offset(center.x + occluderOffsetNorm * diskR, center.y)
    drawCircle(
        color = lerp(lensBackgroundColor, Color(0xFF090C12), (eclipseAmount * 1.15f).coerceIn(0f, 1f)),
        radius = diskR * 0.96f,
        center = occluderCenter
    )

    // 5. Delicate tangent diamond-ring glints near totality
    if (coronaAlpha > 0.45f) {
        val glintAlpha = ((coronaAlpha - 0.45f) / 0.55f).coerceIn(0f, 1f) * 0.95f
        drawCircle(
            color = Color(0xFFFFFCEB).copy(alpha = glintAlpha),
            radius = maxOf(diskR * 0.11f, 1.2.dp.toPx()),
            center = Offset(center.x + diskR * 0.72f, center.y - diskR * 0.70f)
        )
        drawCircle(
            color = Color(0xFFFFE599).copy(alpha = glintAlpha * 0.72f),
            radius = maxOf(diskR * 0.07f, 0.9.dp.toPx()),
            center = Offset(center.x - diskR * 0.78f, center.y + diskR * 0.62f)
        )
    }
}

private fun DrawScope.drawCrescentMoonPath(
    unitPath: Path,
    center: Offset,
    radius: Float,
    color: Color
) {
    val scaleFactor = (radius * 0.78f) / UNIT_MOON_RADIUS
    translate(left = center.x, top = center.y) {
        scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = Offset.Zero) {
            drawPath(path = unitPath, color = color)
        }
    }
}
