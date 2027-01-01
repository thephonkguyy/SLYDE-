package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.ui.util.lerp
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalGlassTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Pure physics snapshot computing the squash-and-stretch geometry of the moving optical lens
 * inside [LiquidGlassSquashToggle].
 *
 * Animation sequence:
 * 1. Start of motion: slight cross-axis compression, horizontal stretch begins.
 * 2. Mid-flight: pronounced horizontal liquid stretch + trailing meniscus wake.
 * 3. Arrival: brief inward compression near the opposite edge.
 * 4. Settle: gentle elastic finish back into a true circle (1.0f, 1.0f).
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
    velocity: Float
): SquashLensKinematics {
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

    // Subtle capsule breathing reacting to the optical lens traveling inside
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
 * SYLDE's unified Liquid Glass Squash Toggle.
 *
 * Replaces standard Material switches globally with a rounded transparent glass capsule and a
 * movable optical circular lens featuring real-time horizontal squash/stretch physics, liquid
 * meniscus trail, specular rim highlights, controlled refraction tint, and crisp ON/OFF glyphs.
 *
 * Designed strictly with GPU-friendly Compose Canvas drawing (zero expensive offscreen bitmaps
 * or full-buffer blurs) so it renders smoothly at 60/90/120 Hz on Android 11+ (including Adreno 612).
 */
@Composable
fun LiquidGlassSquashToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val glass = LocalGlassTokens.current
    val motion = LocalSlydeMotion.current
    val haptics = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    val isDark = glass.isDark
    val isAmoled = glass.isAmoled
    val animationsEnabled = motion.effectiveAnimationsEnabled
    val interactionSource = remember { MutableInteractionSource() }

    val progress = remember { Animatable(if (checked) 1f else 0f) }

    LaunchedEffect(checked, animationsEnabled) {
        val target = if (checked) 1f else 0f
        if (!animationsEnabled) {
            progress.snapTo(target)
        } else {
            progress.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = Spring.StiffnessMediumLow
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
                    val kin = computeSquashLensKinematics(progress.value, progress.velocity)
                    scaleX = kin.capsuleScaleX
                    scaleY = kin.capsuleScaleY
                }
        ) {
            val w = size.width
            val h = size.height
            val r = h * 0.5f
            val corner = CornerRadius(r, r)
            val kin = computeSquashLensKinematics(progress.value, progress.velocity)
            val t = kin.normalizedX.coerceIn(0f, 1f)

            // 1. Horizontal rounded glass capsule body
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
                accent.copy(alpha = if (isDark) 0.42f else 0.36f),
                0.78f
            )
            val onBodyBot = lerp(
                offBodyBot,
                accent.copy(alpha = if (isDark) 0.28f else 0.26f),
                0.72f
            )
            val bodyTop = lerp(offBodyTop, onBodyTop, t)
            val bodyBot = lerp(offBodyBot, onBodyBot, t)

            drawRoundRect(
                brush = Brush.verticalGradient(listOf(bodyTop, bodyBot)),
                cornerRadius = corner
            )

            // Clip internal refraction, meniscus, and moving lens cleanly inside the capsule
            capsuleClipPath.rewind()
            capsuleClipPath.addRoundRect(RoundRect(Rect(0f, 0f, w, h), corner))
            clipPath(capsuleClipPath) {
                // Subtle internal accent illumination radiating behind the active lens
                val inset = h * 0.13f
                val baseLensD = h - inset * 2f
                val baseLensR = baseLensD * 0.5f
                val minCenterX = inset + baseLensR
                val maxCenterX = w - inset - baseLensR
                val centerX = (minCenterX + (maxCenterX - minCenterX) * kin.normalizedX)
                    .coerceIn(baseLensR * 0.7f, w - baseLensR * 0.7f)
                val centerY = h * 0.5f

                // Controlled background distortion bands (subtle optical caustic lines inside capsule)
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = if (isDark) 0.12f else 0.38f),
                        0.32f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to Color.White.copy(alpha = if (isDark) 0.06f else 0.24f)
                    )
                )

                // Soft theme-colored glow pool under the lens (stronger when ON)
                if (t > 0.02f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = (if (isDark) 0.40f else 0.30f) * t),
                                Color.Transparent
                            ),
                            center = Offset(centerX, centerY),
                            radius = h * 0.95f
                        ),
                        radius = h * 0.95f,
                        center = Offset(centerX, centerY)
                    )
                }

                // 2. Trailing liquid meniscus wake during squash-and-stretch motion
                if (kin.meniscusAlpha > 0.01f) {
                    val tailX = centerX + kin.meniscusTailOffset * baseLensD
                    val tailW = baseLensD * (0.95f + kin.meniscusAlpha * 0.55f)
                    val tailH = baseLensD * (0.86f)
                    val tailColor = lerp(
                        if (isDark) Color.White else accent,
                        accent,
                        t
                    ).copy(alpha = kin.meniscusAlpha * (if (isDark) 0.34f else 0.28f))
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

                // 3. Movable circular optical lens with horizontal squash & stretch
                val lensW = (baseLensD * kin.lensScaleX).coerceAtMost(w - inset * 1.4f)
                val lensH = (baseLensD * kin.lensScaleY).coerceAtMost(h - inset * 0.8f)
                val clampedCenterX = centerX.coerceIn(inset * 0.7f + lensW * 0.5f, w - inset * 0.7f - lensW * 0.5f)
                val topLeft = Offset(clampedCenterX - lensW * 0.5f, centerY - lensH * 0.5f)
                val lensSize = Size(lensW, lensH)

                // Soft optical contact shadow beneath lens
                drawOval(
                    color = Color.Black.copy(alpha = if (isDark) 0.34f else 0.16f),
                    topLeft = Offset(topLeft.x, topLeft.y + 1.5.dp.toPx()),
                    size = lensSize
                )

                // Lens refractive glass core
                val lensTopOff = if (isDark) Color(0xD82A3342) else Color(0xF5FFFFFF)
                val lensBotOff = if (isDark) Color(0xCE19202C) else Color(0xECEBF0F7)
                val lensTopOn = lerp(
                    if (isDark) Color(0xF0FFFFFF) else Color(0xFFFFFFFF),
                    accent,
                    if (isDark) 0.14f else 0.12f
                )
                val lensBotOn = lerp(
                    if (isDark) Color(0xE0E8F4FF) else Color(0xF0F4F8FF),
                    accent,
                    if (isDark) 0.28f else 0.22f
                )

                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(lerp(lensTopOff, lensTopOn, t), lerp(lensBotOff, lensBotOn, t)),
                        startY = topLeft.y,
                        endY = topLeft.y + lensH
                    ),
                    topLeft = topLeft,
                    size = lensSize
                )

                // Subtle rim dispersion / Fresnel edge on the optical lens
                val rimBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = lerp(if (isDark) 0.42f else 0.85f, 0.92f, t)),
                        lerp(Color.White.copy(alpha = 0.08f), accent.copy(alpha = 0.55f), t),
                        Color.White.copy(alpha = lerp(0.18f, 0.50f, t))
                    ),
                    startY = topLeft.y,
                    endY = topLeft.y + lensH
                )
                drawOval(
                    brush = rimBrush,
                    topLeft = topLeft,
                    size = lensSize,
                    style = Stroke(width = 1.15.dp.toPx())
                )

                // Curved upper specular glint inside the lens dome
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = lerp(if (isDark) 0.34f else 0.65f, 0.72f, t)),
                            Color.Transparent
                        ),
                        startY = topLeft.y + lensH * 0.08f,
                        endY = topLeft.y + lensH * 0.46f
                    ),
                    topLeft = Offset(topLeft.x + lensW * 0.18f, topLeft.y + lensH * 0.08f),
                    size = Size(lensW * 0.64f, lensH * 0.34f)
                )

                // 4. Crisp minimal active/inactive optical glyph inside the moving lens
                val iconColor = lerp(
                    if (isDark) Color.White.copy(alpha = 0.58f) else Color(0xFF64748B),
                    if (accent.luminance() > 0.62f && !isDark) Color(0xFF0F172A) else accent,
                    t
                )
                drawToggleGlyph(
                    center = Offset(clampedCenterX, centerY),
                    radius = minOf(lensW, lensH) * 0.24f,
                    progress = t,
                    color = iconColor
                )
            }

            // Outer glass capsule specular border + Fresnel edge highlight
            val borderStroke = 1.0.dp.toPx()
            val borderBrush = Brush.verticalGradient(
                colors = listOf(
                    lerp(
                        Color.White.copy(alpha = if (isDark) 0.26f else 0.72f),
                        accent.copy(alpha = 0.78f),
                        t * 0.65f
                    ),
                    lerp(
                        Color.White.copy(alpha = if (isDark) 0.08f else 0.28f),
                        accent.copy(alpha = 0.36f),
                        t * 0.6f
                    ),
                    lerp(
                        Color.White.copy(alpha = if (isDark) 0.18f else 0.52f),
                        accent.copy(alpha = 0.64f),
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

private fun DrawScope.drawToggleGlyph(
    center: Offset,
    radius: Float,
    progress: Float,
    color: Color
) {
    val strokeW = 1.8.dp.toPx()
    if (progress < 0.45f) {
        // Inactive crisp hollow ring / dot
        val fade = (1f - progress / 0.45f).coerceIn(0f, 1f)
        drawCircle(
            color = color.copy(alpha = color.alpha * fade),
            radius = radius * 0.72f,
            center = center,
            style = Stroke(width = strokeW * 0.9f)
        )
    } else {
        // Active crisp checkmark morphing smoothly into view
        val drawProgress = ((progress - 0.45f) / 0.55f).coerceIn(0f, 1f)
        val p1 = Offset(center.x - radius * 0.85f, center.y + radius * 0.05f)
        val p2 = Offset(center.x - radius * 0.20f, center.y + radius * 0.72f)
        val p3 = Offset(center.x + radius * 0.95f, center.y - radius * 0.68f)

        val alpha = color.alpha * drawProgress
        if (drawProgress <= 0.45f) {
            val f = (drawProgress / 0.45f).coerceIn(0f, 1f)
            drawLine(
                color = color.copy(alpha = alpha),
                start = p1,
                end = Offset(p1.x + (p2.x - p1.x) * f, p1.y + (p2.y - p1.y) * f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        } else {
            val f = ((drawProgress - 0.45f) / 0.55f).coerceIn(0f, 1f)
            drawLine(
                color = color.copy(alpha = alpha),
                start = p1,
                end = p2,
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color.copy(alpha = alpha),
                start = p2,
                end = Offset(p2.x + (p3.x - p2.x) * f, p2.y + (p3.y - p2.y) * f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }
}
