package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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
 * into the three signature stages:
 *   1. SUN (`0f..0.28f`)
 *   2. ECLIPSE (`>0.28f..<0.72f`, peaking at totality `0.50f` with golden-white corona)
 *   3. CRESCENT_MOON (`0.72f..1.0f`)
 *
 * When [liquidGlassEnabled] is `false`, optical lens/capsule deformation is locked to `1f`
 * while the Sun → Eclipse → Moon visual sequence remains fully intact.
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

    // Sun core/rays fade out smoothly into the eclipse
    val sunAlpha = when {
        p <= 0.22f -> 1f
        p < 0.44f -> (1f - (p - 0.22f) / 0.22f).coerceIn(0f, 1f)
        else -> 0f
    }
    val sunRayFactor = when {
        p <= 0.16f -> 1f
        p < 0.40f -> (1f - (p - 0.16f) / 0.24f).coerceIn(0f, 1f)
        else -> 0f
    }

    // Eclipse totality bell centered tightly at 0.50f
    val eclipseAmount = when {
        p <= 0.18f || p >= 0.82f -> 0f
        else -> {
            val u = ((p - 0.18f) / 0.64f).coerceIn(0f, 1f)
            sin(u * PI).toFloat().coerceIn(0f, 1f)
        }
    }
    val coronaAlpha = (eclipseAmount * eclipseAmount).let { sq ->
        // Keep corona rich around totality while dropping cleanly to 0 at endpoints
        maxOf(sq, eclipseAmount * 0.75f).coerceIn(0f, 1f)
    }

    // Crescent moon emerges cleanly after eclipse peak
    val moonAlpha = when {
        p <= 0.56f -> 0f
        p < 0.78f -> ((p - 0.56f) / 0.22f).coerceIn(0f, 1f)
        else -> 1f
    }

    // Dark eclipsing moon sweeps across center during totality
    val occluderNormalizedOffset = when {
        p <= 0.18f -> 1.85f
        p >= 0.82f -> -0.62f
        else -> {
            val u = ((p - 0.18f) / 0.64f).coerceIn(0f, 1f)
            // Sweeps right -> center (0.0 at u=0.5) -> slightly left to morph into crescent
            1.85f * (1f - u * 2f).coerceAtLeast(0f) + (-0.62f) * ((u - 0.5f) * 2f).coerceAtLeast(0f)
        }
    }

    val motionBell = sin(p * PI).toFloat().coerceIn(0f, 1f)
    val velNorm = (abs(velocity) / 3.8f).coerceIn(0f, 1f)
    val energy = maxOf(motionBell * 0.90f, velNorm).coerceIn(0f, 1f)

    val lensScaleX = if (liquidGlassEnabled) {
        (1f + 0.16f * energy).coerceIn(0.94f, 1.22f)
    } else 1f
    val lensScaleY = if (liquidGlassEnabled) {
        (1f + 0.05f * eclipseAmount - 0.06f * velNorm).coerceIn(0.90f, 1.10f)
    } else 1f
    val capsuleScaleX = if (liquidGlassEnabled) 1f + 0.018f * energy else 1f
    val capsuleScaleY = if (liquidGlassEnabled) 1f - 0.012f * energy else 1f
    val iconMagnification = if (liquidGlassEnabled) 1f + 0.10f * energy else 1f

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

/**
 * Interactive iOS-inspired Liquid Glass Dark / Light Theme Switch with the signature
 * three-stage **Sun ↔ Eclipse (with golden-white corona) ↔ Crescent Moon** animation.
 *
 * - Light Mode (`isDarkMode == false`): Lens rests on the LEFT showing a crisp dark-ink sun.
 * - Dark Mode (`isDarkMode == true`): Lens rests on the RIGHT showing a crisp white crescent moon.
 * - Transition: Moves smoothly through center where a dark moon occludes the sun inside a
 *   luminous golden-white corona, before settling elastically into the target shape.
 * - Automatically reads [LocalGlassTokens.current.liquidGlassEnabled]:
 *   - ON: Genuine SYLDE optical glass perimeter refraction, Fresnel highlights, chromatic lip,
 *     specular bubble reflections, magnification, and droplet expansion (Android 11+ GLES/Canvas
 *     compatible — zero AGSL/RenderEffect dependency, zero per-frame bitmap allocations).
 *   - OFF: Clean flat capsule & solid circular thumb with the exact same Eclipse animation.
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
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val latestOnToggle by rememberUpdatedState(onToggleTheme)
    val latestIsDark by rememberUpdatedState(isDarkMode)
    val latestAnimationsEnabled by rememberUpdatedState(animationsEnabled)

    val progress = remember { Animatable(if (isDarkMode) 1f else 0f) }
    var isTransitioning by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var themeDispatchedForRun by remember { mutableStateOf(false) }
    var pendingTargetDark by remember { mutableStateOf<Boolean?>(null) }

    // Reusable zero-allocation paths for geometric eclipse/crescent rendering
    val capsuleClipPath = remember { Path() }
    val moonOuterPath = remember { Path() }
    val moonCutoutPath = remember { Path() }
    val crescentPath = remember { Path() }

    val runTransition: (Boolean) -> Unit = { targetDark ->
        if (!isTransitioning) {
            val targetValue = if (targetDark) 1f else 0f
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (!latestAnimationsEnabled) {
                scope.launch {
                    progress.snapTo(targetValue)
                    latestOnToggle(targetDark)
                }
            } else {
                isTransitioning = true
                themeDispatchedForRun = false
                pendingTargetDark = targetDark
                val startValue = progress.value
                scope.launch {
                    try {
                        // Choreographed 3-stage eclipse curve:
                        // depart swiftly -> brief dramatic totality dwell at 0.50 -> settle elastically
                        progress.animateTo(
                            targetValue = targetValue,
                            animationSpec = keyframes {
                                durationMillis = 760
                                startValue at 0 using FastOutSlowInEasing
                                val approach = if (targetDark) 0.44f else 0.56f
                                val depart = if (targetDark) 0.56f else 0.44f
                                approach at 210 using FastOutSlowInEasing
                                0.50f at 330 using FastOutSlowInEasing
                                depart at 450 using FastOutSlowInEasing
                                targetValue at 660 using FastOutSlowInEasing
                                // Tiny crisp overshoot feel before exact settle
                                val settle = (targetValue + if (targetDark) 0.015f else -0.015f).coerceIn(0f, 1f)
                                settle at 700
                                targetValue at 760
                            }
                        )
                        // Guarantee theme callback always fires even if frame jumped past midpoint
                        if (!themeDispatchedForRun) {
                            themeDispatchedForRun = true
                            latestOnToggle(targetDark)
                        }
                    } finally {
                        pendingTargetDark = null
                        isTransitioning = false
                    }
                }
            }
        }
    }

    // Dispatch actual app theme change right as the eclipse crosses totality (0.50f)
    // so the corona blooms seamlessly during the Light ↔ Dark shift.
    val currentVal = progress.value
    LaunchedEffect(isTransitioning, currentVal, pendingTargetDark) {
        val targetDark = pendingTargetDark
        if (isTransitioning && !themeDispatchedForRun && targetDark != null) {
            val crossedCenter = if (targetDark) currentVal >= 0.49f else currentVal <= 0.51f
            if (crossedCenter) {
                themeDispatchedForRun = true
                latestOnToggle(targetDark)
            }
        }
    }

    // Keep resting position synchronized if theme changed externally (e.g. AMOLED toggle or restore)
    LaunchedEffect(isDarkMode, isTransitioning, isDragging) {
        if (!isTransitioning && !isDragging) {
            val target = if (isDarkMode) 1f else 0f
            if (abs(progress.value - target) > 0.005f) {
                if (latestAnimationsEnabled) {
                    progress.animateTo(
                        targetValue = target,
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                } else {
                    progress.snapTo(target)
                }
            }
        }
    }

    val trackW = 122.dp
    val trackH = 54.dp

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
                    runTransition(!latestIsDark)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val tappedRightHalf = offset.x >= size.width * 0.5f
                    val targetDark = if (tappedRightHalf == latestIsDark) {
                        // Tapping the already-active half still toggles cleanly so entire capsule works
                        !latestIsDark
                    } else {
                        tappedRightHalf
                    }
                    runTransition(targetDark)
                }
            }
            .pointerInput(Unit) {
                var startX = 0f
                var startProgress = 0f
                var dragRange = 1f
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (isTransitioning) return@detectHorizontalDragGestures
                        isDragging = true
                        startX = offset.x
                        startProgress = progress.value
                        val insetPx = size.height * 0.08f
                        val lensDPx = size.height - insetPx * 2f
                        dragRange = (size.width - insetPx * 2f - lensDPx).coerceAtLeast(1f)
                    },
                    onDragCancel = {
                        if (!isDragging) return@detectHorizontalDragGestures
                        isDragging = false
                        val snapTarget = if (progress.value >= 0.5f) 1f else 0f
                        scope.launch {
                            progress.animateTo(
                                targetValue = snapTarget,
                                animationSpec = spring(
                                    dampingRatio = 0.72f,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    },
                    onDragEnd = {
                        if (!isDragging) return@detectHorizontalDragGestures
                        isDragging = false
                        val targetDark = progress.value >= 0.5f
                        val targetValue = if (targetDark) 1f else 0f
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch {
                            isTransitioning = true
                            themeDispatchedForRun = true
                            try {
                                latestOnToggle(targetDark)
                                progress.animateTo(
                                    targetValue = targetValue,
                                    animationSpec = spring(
                                        dampingRatio = 0.70f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            } finally {
                                isTransitioning = false
                            }
                        }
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
            val isDarkBlend = t >= 0.5f

            val inset = h * 0.08f
            val baseLensD = h - inset * 2f
            val baseLensR = baseLensD * 0.5f
            val leftCenterX = inset + baseLensR
            val rightCenterX = w - inset - baseLensR
            val centerX = leftCenterX + (rightCenterX - leftCenterX) * t
            val centerY = h * 0.5f

            // === TRACK BACKGROUND ===
            if (!liquidGlassEnabled) {
                // Clean Flat Mode capsule (no glass reflections, refraction, or Fresnel rim)
                val flatColor = lerp(Color(0xFFE3E8F0), Color(0xFF101319), t)
                drawRoundRect(color = flatColor, cornerRadius = corner)
                // Subtle hairline outline so light/dark flat edges stay crisp
                drawRoundRect(
                    color = lerp(Color(0x220F172A), Color(0x2EFFFFFF), t),
                    topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                    size = Size(w - 1.dp.toPx(), h - 1.dp.toPx()),
                    cornerRadius = CornerRadius(r - 0.5.dp.toPx(), r - 0.5.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx())
                )
            } else {
                // Genuine Optical Liquid Glass capsule (compatible with Android 11+ / Adreno 612)
                val lightTrackTop = Color(0xD8EDF2FA)
                val lightTrackBot = Color(0xE8D8E0EE)
                val darkTrackTop = Color(0xEB0E121B)
                val darkTrackBot = Color(0xF504060A)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            lerp(lightTrackTop, darkTrackTop, t),
                            lerp(lightTrackBot, darkTrackBot, t)
                        )
                    ),
                    cornerRadius = corner
                )
            }

            capsuleClipPath.rewind()
            capsuleClipPath.addRoundRect(RoundRect(Rect(0f, 0f, w, h), corner))
            clipPath(capsuleClipPath) {
                if (liquidGlassEnabled) {
                    // Existing SYLDE optical perimeter refraction, absorption, chromatic edges & caustic swell
                    drawLiquidGlassPerimeterFallback(
                        density = density,
                        cornerRadiusPx = r,
                        isDark = isDarkBlend,
                        focusX = centerX,
                        focusMagStrength = 0.65f + 0.55f * vis.eclipseAmount,
                        rippleOriginX = centerX,
                        ripplePhase = (vis.eclipseAmount * 0.90f).coerceIn(0f, 0.98f),
                        rippleStrength = (vis.eclipseAmount * 0.92f).coerceIn(0f, 1f),
                        isCircularDroplet = false
                    )

                    // Subtle eclipse sky glow warming the capsule center during totality
                    if (vis.coronaAlpha > 0.02f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFFCA62).copy(alpha = 0.28f * vis.coronaAlpha),
                                    Color(0xFFFFF4D2).copy(alpha = 0.12f * vis.coronaAlpha),
                                    Color.Transparent
                                ),
                                center = Offset(centerX, centerY),
                                radius = h * 0.88f
                            ),
                            radius = h * 0.88f,
                            center = Offset(centerX, centerY)
                        )
                    }
                }

                // === AMBIENT INACTIVE SIDE ICONS ON TRACK ===
                // Faint sun resting on the left when lens moves right
                val trackSunAlpha = ((t - 0.16f) / 0.50f).coerceIn(0f, 1f) * 0.42f
                if (trackSunAlpha > 0.02f) {
                    drawSunIcon(
                        center = Offset(leftCenterX, centerY),
                        radius = baseLensR * 0.46f,
                        color = lerp(Color(0xFF334155), Color(0xFFB8C4D8), t).copy(alpha = trackSunAlpha),
                        rayScale = 1f
                    )
                }
                // Faint crescent moon resting on the right when lens moves left
                val trackMoonAlpha = ((0.84f - t) / 0.50f).coerceIn(0f, 1f) * 0.38f
                if (trackMoonAlpha > 0.02f) {
                    drawCrescentMoonIcon(
                        center = Offset(rightCenterX, centerY),
                        radius = baseLensR * 0.46f,
                        color = lerp(Color(0xFF334155), Color.White, t).copy(alpha = trackMoonAlpha),
                        outerPath = moonOuterPath,
                        cutoutPath = moonCutoutPath,
                        resultPath = crescentPath
                    )
                }

                // === MOVABLE CIRCULAR LENS / THUMB ===
                val lensW = (baseLensD * vis.lensScaleX).coerceAtMost(w - inset * 1.2f)
                val lensH = (baseLensD * vis.lensScaleY).coerceAtMost(h - inset * 0.5f)
                val clampedCenterX = centerX.coerceIn(
                    inset * 0.6f + lensW * 0.5f,
                    w - inset * 0.6f - lensW * 0.5f
                )
                val topLeft = Offset(clampedCenterX - lensW * 0.5f, centerY - lensH * 0.5f)
                val lensSize = Size(lensW, lensH)
                val lensCenter = Offset(clampedCenterX, centerY)

                if (!liquidGlassEnabled) {
                    // Clean Flat circular thumb
                    drawOval(
                        color = Color.Black.copy(alpha = lerp(0.14f, 0.34f, t)),
                        topLeft = Offset(topLeft.x, topLeft.y + 1.dp.toPx()),
                        size = lensSize
                    )
                    val flatThumbColor = lerp(Color.White, Color(0xFF202634), t)
                    drawOval(
                        color = flatThumbColor,
                        topLeft = topLeft,
                        size = lensSize
                    )
                } else {
                    // Optical Liquid Glass bubble lens
                    drawOval(
                        color = Color.Black.copy(alpha = lerp(0.16f, 0.46f, t)),
                        topLeft = Offset(topLeft.x, topLeft.y + 2.dp.toPx()),
                        size = lensSize
                    )

                    val lightLensTop = Color(0xFAFFFFFF)
                    val lightLensBot = Color(0xE8EEF3FA)
                    val darkLensTop = Color(0xE82A3346)
                    val darkLensBot = Color(0xF00F1420)
                    drawOval(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lerp(lightLensTop, darkLensTop, t),
                                lerp(lightLensBot, darkLensBot, t)
                            ),
                            startY = topLeft.y,
                            endY = topLeft.y + lensH
                        ),
                        topLeft = topLeft,
                        size = lensSize
                    )

                    // Internal dome magnification sheen on the glass bubble
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = lerp(0.46f, 0.24f, t)),
                                Color.Transparent
                            ),
                            center = Offset(clampedCenterX - lensW * 0.14f, centerY - lensH * 0.20f),
                            radius = maxOf(lensW, lensH) * 0.62f
                        ),
                        topLeft = topLeft,
                        size = lensSize
                    )

                    // Curved upper glass reflection crescent inside bubble
                    drawOval(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = lerp(0.68f, 0.36f, t)),
                                Color.Transparent
                            ),
                            startY = topLeft.y + lensH * 0.08f,
                            endY = topLeft.y + lensH * 0.44f
                        ),
                        topLeft = Offset(topLeft.x + lensW * 0.18f, topLeft.y + lensH * 0.07f),
                        size = Size(lensW * 0.64f, lensH * 0.34f)
                    )
                }

                // === SIGNATURE THREE-STAGE SYMBOL: SUN -> ECLIPSE (CORONA) -> CRESCENT MOON ===
                val glyphR = minOf(lensW, lensH) * 0.30f * vis.iconMagnification

                // Stage 1: Clean Sun icon (dark ink on Light Mode lens)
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

                // Stage 2: Solar Eclipse moment with dark moon disk & thin golden-white corona
                if (vis.eclipseAmount > 0.01f) {
                    drawEclipseMoment(
                        center = lensCenter,
                        radius = glyphR * (0.94f + 0.10f * vis.eclipseAmount),
                        eclipseAmount = vis.eclipseAmount,
                        coronaAlpha = vis.coronaAlpha,
                        occluderOffsetNorm = vis.occluderNormalizedOffset,
                        lensBackgroundColor = if (liquidGlassEnabled) {
                            lerp(Color(0xFFF6F9FD), Color(0xFF151B27), t)
                        } else {
                            lerp(Color.White, Color(0xFF202634), t)
                        }
                    )
                }

                // Stage 3: Clean white Crescent Moon icon (Dark Mode)
                if (vis.moonAlpha > 0.01f) {
                    val moonAngle = -20f + (1f - vis.moonAlpha) * -28f
                    rotate(degrees = moonAngle, pivot = lensCenter) {
                        drawCrescentMoonIcon(
                            center = lensCenter,
                            radius = glyphR * (0.88f + 0.12f * vis.moonAlpha),
                            color = Color.White.copy(alpha = vis.moonAlpha),
                            outerPath = moonOuterPath,
                            cutoutPath = moonCutoutPath,
                            resultPath = crescentPath
                        )
                    }
                }

                // Optical glass rim & Fresnel arcs over the moving lens (Liquid Glass ON only)
                if (liquidGlassEnabled) {
                    val lensRimInset = 0.6.dp.toPx()
                    val rimTopLeft = Offset(topLeft.x + lensRimInset, topLeft.y + lensRimInset)
                    val rimSize = Size(
                        (lensW - lensRimInset * 2f).coerceAtLeast(1f),
                        (lensH - lensRimInset * 2f).coerceAtLeast(1f)
                    )
                    // Specular Fresnel edge around moving glass bubble
                    drawOval(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = lerp(0.86f, 0.56f, t)),
                                lerp(Color(0x669BE7FF), Color(0x44C8D8F0), t),
                                lerp(Color(0x40FFFFFF), Color(0x36FFFFFF), t)
                            ),
                            startY = rimTopLeft.y,
                            endY = rimTopLeft.y + rimSize.height
                        ),
                        topLeft = rimTopLeft,
                        size = rimSize,
                        style = Stroke(width = 1.15.dp.toPx())
                    )

                    // Golden edge bounce lighting on glass rim during eclipse totality
                    if (vis.coronaAlpha > 0.05f) {
                        drawOval(
                            color = Color(0xFFFFD878).copy(alpha = 0.36f * vis.coronaAlpha),
                            topLeft = rimTopLeft,
                            size = rimSize,
                            style = Stroke(width = 1.4.dp.toPx())
                        )
                    }

                    // Front-surface meniscus lip reflections on outer capsule
                    drawLiquidGlassFrontSpecularOverlay(
                        density = density,
                        cornerRadiusPx = r,
                        isDark = isDarkBlend,
                        rippleOriginX = clampedCenterX,
                        ripplePhase = (vis.eclipseAmount * 0.90f).coerceIn(0f, 0.98f),
                        rippleStrength = (vis.eclipseAmount * 0.85f).coerceIn(0f, 1f),
                        isCircularDroplet = false
                    )
                }
            }

            // Outer capsule silver Fresnel border (Liquid Glass ON only)
            if (liquidGlassEnabled) {
                val strokeW = 1.1.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = lerp(0.82f, 0.42f, t)),
                            Color(0xFFBAC8DC).copy(alpha = lerp(0.32f, 0.16f, t)),
                            Color.White.copy(alpha = lerp(0.56f, 0.28f, t))
                        )
                    ),
                    topLeft = Offset(strokeW * 0.5f, strokeW * 0.5f),
                    size = Size(w - strokeW, h - strokeW),
                    cornerRadius = CornerRadius(r - strokeW * 0.5f, r - strokeW * 0.5f),
                    style = Stroke(width = strokeW)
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
    val coreR = radius * 0.46f
    drawCircle(
        color = color,
        radius = coreR,
        center = center
    )
    if (rayScale > 0.05f) {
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

    // 1. Soft golden-white radiant corona halo behind the eclipsing moon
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

    // 2. Luminous solar disk being covered
    drawCircle(
        color = lerp(Color(0xFFFFC145), Color(0xFFFFF6D6), coronaAlpha)
            .copy(alpha = (0.92f * eclipseAmount).coerceIn(0f, 1f)),
        radius = diskR,
        center = center
    )

    // 3. Crisp thin luminous golden-white corona ring tracing the rim at totality
    if (coronaAlpha > 0.04f) {
        drawCircle(
            color = Color(0xFFFFD166).copy(alpha = 0.50f * coronaAlpha),
            radius = diskR * 1.07f,
            center = center,
            style = Stroke(width = maxOf(diskR * 0.20f, 2.2.dp.toPx()))
        )
        drawCircle(
            color = Color(0xFFFFFBE6).copy(alpha = 0.92f * coronaAlpha),
            radius = diskR * 1.02f,
            center = center,
            style = Stroke(width = maxOf(diskR * 0.09f, 1.1.dp.toPx()))
        )
    }

    // 4. Dark circular moon occluder sweeping across the sun
    val occluderCenter = Offset(center.x + occluderOffsetNorm * diskR, center.y)
    drawCircle(
        color = lerp(lensBackgroundColor, Color(0xFF090C12), (eclipseAmount * 1.15f).coerceIn(0f, 1f)),
        radius = diskR * 0.96f,
        center = occluderCenter
    )

    // 5. Subtle diamond-ring glints on opposing corona tangents near peak totality
    if (coronaAlpha > 0.45f) {
        val glintAlpha = ((coronaAlpha - 0.45f) / 0.55f).coerceIn(0f, 1f) * 0.95f
        val glintPos1 = Offset(center.x + diskR * 0.72f, center.y - diskR * 0.70f)
        val glintPos2 = Offset(center.x - diskR * 0.78f, center.y + diskR * 0.62f)
        drawCircle(
            color = Color(0xFFFFFCEB).copy(alpha = glintAlpha),
            radius = maxOf(diskR * 0.11f, 1.2.dp.toPx()),
            center = glintPos1
        )
        drawCircle(
            color = Color(0xFFFFE599).copy(alpha = glintAlpha * 0.72f),
            radius = maxOf(diskR * 0.07f, 0.9.dp.toPx()),
            center = glintPos2
        )
    }
}

private fun DrawScope.drawCrescentMoonIcon(
    center: Offset,
    radius: Float,
    color: Color,
    outerPath: Path,
    cutoutPath: Path,
    resultPath: Path
) {
    val moonR = radius * 0.78f
    outerPath.reset()
    outerPath.addOval(
        Rect(
            left = center.x - moonR,
            top = center.y - moonR,
            right = center.x + moonR,
            bottom = center.y + moonR
        )
    )

    val cutoutR = moonR * 0.84f
    val cutoutCenter = Offset(center.x + moonR * 0.44f, center.y - moonR * 0.18f)
    cutoutPath.reset()
    cutoutPath.addOval(
        Rect(
            left = cutoutCenter.x - cutoutR,
            top = cutoutCenter.y - cutoutR,
            right = cutoutCenter.x + cutoutR,
            bottom = cutoutCenter.y + cutoutR
        )
    )

    resultPath.reset()
    resultPath.op(outerPath, cutoutPath, PathOperation.Difference)
    drawPath(path = resultPath, color = color)
}
