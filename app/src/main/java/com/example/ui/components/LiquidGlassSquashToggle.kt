package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalGlassTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

internal enum class ToggleVisualMode {
    FLAT,
    OPTICAL_LIQUID_GLASS
}

internal fun resolveToggleVisualMode(liquidGlassEnabled: Boolean): ToggleVisualMode =
    if (liquidGlassEnabled) ToggleVisualMode.OPTICAL_LIQUID_GLASS else ToggleVisualMode.FLAT

/**
 * Pure physics snapshot computing the squash-and-stretch geometry of the moving thumb
 * inside [LiquidGlassSquashToggle].
 *
 * In Optical mode:
 * 1. Start of motion: slight cross-axis compression, horizontal stretch begins.
 * 2. Mid-flight: pronounced horizontal liquid stretch + trailing meniscus wake.
 * 3. Arrival: brief inward compression near the opposite edge.
 * 4. Settle: gentle elastic finish back into a true circle (1.0f, 1.0f).
 *
 * In Flat mode (Liquid Glass OFF):
 * - Strictly rigid (1.0f, 1.0f) circular thumb and capsule with zero meniscus trail.
 */
internal data class SquashLensKinematics(
    val normalizedX: Float,
    val lensScaleX: Float,
    val lensScaleY: Float,
    val capsuleScaleX: Float,
    val capsuleScaleY: Float,
    val meniscusTailOffset: Float,
    val meniscusAlpha: Float
)

internal fun computeSquashLensKinematics(
    progress: Float,
    velocity: Float,
    liquidGlassEnabled: Boolean = true
): SquashLensKinematics {
    if (!liquidGlassEnabled) {
        return SquashLensKinematics(
            normalizedX = progress.coerceIn(0f, 1f),
            lensScaleX = 1f,
            lensScaleY = 1f,
            capsuleScaleX = 1f,
            capsuleScaleY = 1f,
            meniscusTailOffset = 0f,
            meniscusAlpha = 0f
        )
    }

    val clampedP = progress.coerceIn(-0.08f, 1.08f)
    val unitP = clampedP.coerceIn(0f, 1f)
    val bell = sin(unitP * PI).toFloat().coerceIn(0f, 1f)
    val velNorm = (abs(velocity) / 4.2f).coerceIn(0f, 1f)
    val energy = maxOf(bell * 0.85f, velNorm).coerceIn(0f, 1f)

    // Brief compression near the start/end, elongated stretch through the middle
    val edgeCompress = when {
        unitP in 0.01f..0.14f -> sin(((unitP - 0.01f) / 0.13f) * PI).toFloat() * 0.08f
        unitP in 0.84f..0.98f -> sin(((unitP - 0.84f) / 0.14f) * PI).toFloat() * 0.09f
        else -> 0f
    }
    val stretch = (0.34f * energy - edgeCompress).coerceIn(-0.10f, 0.36f)
    val scaleX = (1f + stretch).coerceIn(0.88f, 1.36f)
    val scaleY = (1f / (1f + stretch * 0.78f)).coerceIn(0.76f, 1.12f)

    // Subtle capsule breathing reacting to the thumb traveling inside
    val capScaleX = 1f + 0.028f * energy
    val capScaleY = 1f - 0.020f * energy

    val dir = when {
        velocity > 0.05f -> 1f
        velocity < -0.05f -> -1f
        else -> 0f
    }

    return SquashLensKinematics(
        normalizedX = clampedP,
        lensScaleX = scaleX,
        lensScaleY = scaleY,
        capsuleScaleX = capScaleX,
        capsuleScaleY = capScaleY,
        meniscusTailOffset = -dir * energy * 0.38f,
        meniscusAlpha = energy * 0.42f
    )
}

/**
 * SYLDE's unified custom toggle component used across every screen.
 *
 * Always features a clean, solid white circular thumb with NO outer ring, NO checkmark/tick,
 * and NO inner symbols or outlines.
 *
 * - **Liquid Glass OFF (Flat Mode)**: Simple flat track and solid white circular thumb with
 *   smooth linear/eased sliding transition and zero refraction, Fresnel highlights, reflections,
 *   glow pools, meniscus trails, or squash/stretch deformation.
 * - **Liquid Glass ON (Optical Mode)**: Reuses SYLDE's existing optical Liquid Glass perimeter
 *   refraction, chromatic edge dispersion, caustic waves, Fresnel highlights, front meniscus
 *   reflections, trailing liquid wake, and elastic squash-and-stretch thumb kinematics—running
 *   smoothly on Android 11+ (including Adreno 612) through Android 16+.
 */
@Composable
fun LiquidGlassSquashToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    liquidGlassEnabled: Boolean = LocalGlassTokens.current.liquidGlassEnabled
) {
    val glass = LocalGlassTokens.current
    val motion = LocalSlydeMotion.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val accent = MaterialTheme.colorScheme.primary
    val isDark = glass.isDark
    val isAmoled = glass.isAmoled
    val animationsEnabled = motion.effectiveAnimationsEnabled
    val interactionSource = remember { MutableInteractionSource() }

    val progress = remember { Animatable(if (checked) 1f else 0f) }

    LaunchedEffect(checked, animationsEnabled, liquidGlassEnabled) {
        val target = if (checked) 1f else 0f
        if (!animationsEnabled) {
            progress.snapTo(target)
        } else if (liquidGlassEnabled) {
            progress.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        } else {
            progress.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = 160,
                    easing = FastOutSlowInEasing
                )
            )
        }
    }

    val capsuleClipPath = remember { Path() }
    val trackW = 58.dp
    val trackH = 32.dp
    val alphaEnabled = if (enabled) 1f else 0.44f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics { role = Role.Switch }
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = { next ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(next)
                }
            )
            .graphicsLayer { alpha = alphaEnabled }
    ) {
        Canvas(
            modifier = Modifier
                .width(trackW)
                .height(trackH)
                .graphicsLayer {
                    val kin = computeSquashLensKinematics(
                        progress = progress.value,
                        velocity = progress.velocity,
                        liquidGlassEnabled = liquidGlassEnabled
                    )
                    scaleX = kin.capsuleScaleX
                    scaleY = kin.capsuleScaleY
                }
        ) {
            val w = size.width
            val h = size.height
            val r = h * 0.5f
            val corner = CornerRadius(r, r)
            val kin = computeSquashLensKinematics(
                progress = progress.value,
                velocity = progress.velocity,
                liquidGlassEnabled = liquidGlassEnabled
            )
            val t = kin.normalizedX.coerceIn(0f, 1f)

            val inset = h * 0.13f
            val baseThumbD = h - inset * 2f
            val baseThumbR = baseThumbD * 0.5f
            val minCenterX = inset + baseThumbR
            val maxCenterX = w - inset - baseThumbR
            val centerX = (minCenterX + (maxCenterX - minCenterX) * kin.normalizedX)
                .coerceIn(baseThumbR * 0.7f, w - baseThumbR * 0.7f)
            val centerY = h * 0.5f

            if (!liquidGlassEnabled) {
                // === FLAT MODE (Liquid Glass OFF) ===
                // Simple solid track + clean solid white circular thumb. No reflections,
                // no Fresnel highlights, no refraction, no meniscus, no squash/stretch.
                val flatOffTrack = when {
                    isAmoled -> Color(0xFF262A34)
                    isDark -> Color(0xFF333947)
                    else -> Color(0xFFC8D0DC)
                }
                val flatTrackColor = lerp(flatOffTrack, accent, t)
                drawRoundRect(
                    color = flatTrackColor,
                    cornerRadius = corner
                )

                val thumbLeft = centerX - baseThumbR
                val thumbTop = centerY - baseThumbR
                val thumbSize = Size(baseThumbD, baseThumbD)

                // Subtle flat grounding shadow only (no optical glow)
                drawOval(
                    color = Color.Black.copy(alpha = if (isDark) 0.24f else 0.14f),
                    topLeft = Offset(thumbLeft, thumbTop + 1.dp.toPx()),
                    size = thumbSize
                )

                // Clean solid white circular thumb — no ring, no tick, no inner outline
                drawCircle(
                    color = Color.White,
                    radius = baseThumbR,
                    center = Offset(centerX, centerY)
                )
            } else {
                // === OPTICAL LIQUID GLASS MODE (Liquid Glass ON) ===
                val motionEnergy = sin(t * PI).toFloat().coerceIn(0f, 1f)
                val rippleStrength = maxOf(motionEnergy, (abs(progress.velocity) / 4.2f).coerceIn(0f, 1f))
                    .coerceIn(0f, 1f)

                // 1. Translucent optical glass capsule body
                val offBodyTop = when {
                    isAmoled -> Color(0xCC11131A)
                    isDark -> Color(0xC2171D28)
                    else -> Color(0xB8DCE3EE)
                }
                val offBodyBot = when {
                    isAmoled -> Color(0xD80A0C12)
                    isDark -> Color(0xD00F141C)
                    else -> Color(0xCCE6ECF5)
                }
                val onBodyTop = lerp(
                    offBodyTop,
                    accent.copy(alpha = if (isDark) 0.56f else 0.50f),
                    0.82f
                )
                val onBodyBot = lerp(
                    offBodyBot,
                    accent.copy(alpha = if (isDark) 0.36f else 0.34f),
                    0.76f
                )
                val bodyTop = lerp(offBodyTop, onBodyTop, t)
                val bodyBot = lerp(offBodyBot, onBodyBot, t)

                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(bodyTop, bodyBot)),
                    cornerRadius = corner
                )

                // Clip internal optics, caustics, meniscus wake, and squashing thumb inside capsule
                capsuleClipPath.rewind()
                capsuleClipPath.addRoundRect(RoundRect(Rect(0f, 0f, w, h), corner))
                clipPath(capsuleClipPath) {
                    // Genuine SYLDE optical perimeter refraction, chromatic edge dispersion,
                    // internal thickness absorption & traveling caustic wave tracking the thumb.
                    drawLiquidGlassPerimeterFallback(
                        density = density,
                        cornerRadiusPx = r,
                        isDark = isDark,
                        focusX = centerX,
                        focusMagStrength = 0.55f + 0.55f * rippleStrength,
                        rippleOriginX = centerX,
                        ripplePhase = (motionEnergy * 0.85f).coerceIn(0f, 0.98f),
                        rippleStrength = rippleStrength * 0.85f,
                        isCircularDroplet = false
                    )

                    // Subtle theme-colored optical refraction pool glowing beneath active thumb
                    if (t > 0.02f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    accent.copy(alpha = (if (isDark) 0.44f else 0.32f) * t),
                                    Color.Transparent
                                ),
                                center = Offset(centerX, centerY),
                                radius = h * 0.98f
                            ),
                            radius = h * 0.98f,
                            center = Offset(centerX, centerY)
                        )
                    }

                    // 2. Trailing liquid meniscus wake during squash-and-stretch motion
                    if (kin.meniscusAlpha > 0.01f) {
                        val tailX = centerX + kin.meniscusTailOffset * baseThumbD
                        val tailW = baseThumbD * (0.95f + kin.meniscusAlpha * 0.55f)
                        val tailH = baseThumbD * 0.86f
                        val tailColor = lerp(
                            if (isDark) Color.White else accent,
                            accent,
                            t
                        ).copy(alpha = kin.meniscusAlpha * (if (isDark) 0.38f else 0.30f))
                        drawOval(
                            brush = Brush.radialGradient(
                                colors = listOf(tailColor, Color.Transparent),
                                center = Offset(tailX, centerY),
                                radius = maxOf(tailW, tailH) * 0.65f
                            ),
                            topLeft = Offset(tailX - tailW * 0.5f, centerY - tailH * 0.5f),
                            size = Size(tailW, tailH)
                        )
                    }

                    // 3. Clean solid white thumb with liquid squash & stretch (NO ring, NO tick, NO outline)
                    val thumbW = (baseThumbD * kin.lensScaleX).coerceAtMost(w - inset * 1.4f)
                    val thumbH = (baseThumbD * kin.lensScaleY).coerceAtMost(h - inset * 0.8f)
                    val clampedCenterX = centerX.coerceIn(
                        inset * 0.7f + thumbW * 0.5f,
                        w - inset * 0.7f - thumbW * 0.5f
                    )
                    val topLeft = Offset(clampedCenterX - thumbW * 0.5f, centerY - thumbH * 0.5f)
                    val thumbSize = Size(thumbW, thumbH)

                    // Soft optical contact shadow beneath thumb
                    drawOval(
                        color = Color.Black.copy(alpha = if (isDark) 0.34f else 0.16f),
                        topLeft = Offset(topLeft.x, topLeft.y + 1.5.dp.toPx()),
                        size = thumbSize
                    )

                    // Pure solid white circular/squashing thumb — zero ring, zero tick, zero symbol
                    drawOval(
                        color = Color.White,
                        topLeft = topLeft,
                        size = thumbSize
                    )

                    // Front-surface glass meniscus lip highlights & subtle spectral hairline on the track
                    drawLiquidGlassFrontSpecularOverlay(
                        density = density,
                        cornerRadiusPx = r,
                        isDark = isDark,
                        rippleOriginX = clampedCenterX,
                        ripplePhase = (motionEnergy * 0.85f).coerceIn(0f, 0.98f),
                        rippleStrength = rippleStrength * 0.75f,
                        isCircularDroplet = false
                    )
                }

                // Outer glass capsule Fresnel edge highlight border
                val borderStroke = 1.0.dp.toPx()
                val borderBrush = Brush.verticalGradient(
                    colors = listOf(
                        lerp(
                            Color.White.copy(alpha = if (isDark) 0.30f else 0.76f),
                            accent.copy(alpha = 0.82f),
                            t * 0.65f
                        ),
                        lerp(
                            Color.White.copy(alpha = if (isDark) 0.10f else 0.30f),
                            accent.copy(alpha = 0.38f),
                            t * 0.6f
                        ),
                        lerp(
                            Color.White.copy(alpha = if (isDark) 0.22f else 0.56f),
                            accent.copy(alpha = 0.68f),
                            t * 0.65f
                        )
                    )
                )
                drawRoundRect(
                    brush = borderBrush,
                    topLeft = Offset(borderStroke * 0.5f, borderStroke * 0.5f),
                    size = Size(w - borderStroke, h - borderStroke),
                    cornerRadius = CornerRadius(r - borderStroke * 0.5f, r - borderStroke * 0.5f),
                    style = Stroke(width = borderStroke)
                )
            }
        }
    }
}
