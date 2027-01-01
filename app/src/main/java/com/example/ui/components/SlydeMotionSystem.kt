package com.example.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.AnimationIntensity
import com.example.model.MotionPerformanceMode
import com.example.ui.theme.LocalGlassTokens

/**
 * Calibrated motion easing curves for SLYDE.
 */
object SlydeEasing {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val StandardSmooth = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
}

/**
 * Reads the device's system reduced-motion setting (`Settings.Global.ANIMATOR_DURATION_SCALE`).
 * Returns `true` when the user has disabled system animations (scale == 0f).
 */
fun isSystemReducedMotionEnabled(context: Context): Boolean {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)
}

/**
 * Cohesive runtime motion & performance configuration consumed across navigation,
 * classic scrolling, popups, press interactions, and collapsible sections.
 */
@Immutable
data class SlydeMotionConfig(
    val animationsEnabled: Boolean = true,
    val intensity: AnimationIntensity = AnimationIntensity.BALANCED,
    val performanceMode: MotionPerformanceMode = MotionPerformanceMode.AUTO,
    val hapticsEnabled: Boolean = true,
    val isLifecycleActive: Boolean = true,
    val systemReducedMotion: Boolean = false
) {
    /** True when nonessential transitions should animate cleanly instead of snapping. */
    val effectiveAnimationsEnabled: Boolean
        get() = animationsEnabled &&
            isLifecycleActive &&
            !systemReducedMotion &&
            performanceMode != MotionPerformanceMode.BATTERY_SAVER

    /** Multiplier applied to classic scroll emphasis (always calm, never exaggerated). */
    val scrollAmplitudeScale: Float
        get() = when {
            !effectiveAnimationsEnabled -> 0f
            intensity == AnimationIntensity.MINIMAL -> 0.50f
            intensity == AnimationIntensity.BALANCED -> 0.85f
            else -> 1.0f
        }

    /** Multiplier applied to non-spring transition durations. */
    val durationScale: Float
        get() = when {
            !effectiveAnimationsEnabled -> 0f
            intensity == AnimationIntensity.MINIMAL -> 0.72f
            intensity == AnimationIntensity.BALANCED -> 1.0f
            else -> 1.12f
        }

    /** Subtle navigation slide fraction scaled by intensity. */
    val navSlideFraction: Float
        get() = when {
            !effectiveAnimationsEnabled -> 0f
            intensity == AnimationIntensity.MINIMAL -> 0.02f
            intensity == AnimationIntensity.BALANCED -> 0.045f
            else -> 0.065f
        }

    /** Restrained scale-down factor for small buttons & chips. */
    val buttonPressedScale: Float
        get() = when {
            !effectiveAnimationsEnabled -> 1f
            intensity == AnimationIntensity.MINIMAL -> 0.994f
            intensity == AnimationIntensity.BALANCED -> 0.988f
            else -> 0.982f
        }

    /** Gentle scale-down factor for larger interactive cards. */
    val cardPressedScale: Float
        get() = when {
            !effectiveAnimationsEnabled -> 1f
            intensity == AnimationIntensity.MINIMAL -> 0.990f
            intensity == AnimationIntensity.BALANCED -> 0.982f
            else -> 0.974f
        }

    fun scaledDuration(baseMs: Int): Int {
        if (!effectiveAnimationsEnabled) return 0
        return (baseMs * durationScale).toInt().coerceIn(70, 420)
    }

    /** Crisp, nearly critically-damped spring for small controls (no wobble). */
    fun <T> buttonSpring(): FiniteAnimationSpec<T> {
        if (!effectiveAnimationsEnabled) return tween(0)
        return when (intensity) {
            AnimationIntensity.MINIMAL -> tween(100, easing = SlydeEasing.StandardSmooth)
            AnimationIntensity.BALANCED -> spring(dampingRatio = 0.95f, stiffness = Spring.StiffnessHigh)
            AnimationIntensity.EXPRESSIVE -> spring(dampingRatio = 0.90f, stiffness = Spring.StiffnessMedium)
        }
    }

    /** Calm, smooth spring for cards, selection states, and expanding sections. */
    fun <T> cardSpring(): FiniteAnimationSpec<T> {
        if (!effectiveAnimationsEnabled) return tween(0)
        return when (intensity) {
            AnimationIntensity.MINIMAL -> tween(130, easing = SlydeEasing.StandardSmooth)
            AnimationIntensity.BALANCED -> spring(dampingRatio = 0.94f, stiffness = Spring.StiffnessMediumLow)
            AnimationIntensity.EXPRESSIVE -> spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)
        }
    }

    /** Calm entrance/dismissal spring for dialogs, popups, and floating sheets. */
    fun <T> popupSpring(): FiniteAnimationSpec<T> {
        if (!effectiveAnimationsEnabled) return tween(0)
        return when (intensity) {
            AnimationIntensity.MINIMAL -> tween(130, easing = SlydeEasing.EmphasizedDecelerate)
            AnimationIntensity.BALANCED -> spring(dampingRatio = 0.94f, stiffness = 460f)
            AnimationIntensity.EXPRESSIVE -> spring(dampingRatio = 0.88f, stiffness = 400f)
        }
    }

    fun popupEnterTransition(): EnterTransition {
        if (!effectiveAnimationsEnabled) return EnterTransition.None
        val initialScale = when (intensity) {
            AnimationIntensity.MINIMAL -> 0.985f
            AnimationIntensity.BALANCED -> 0.965f
            AnimationIntensity.EXPRESSIVE -> 0.945f
        }
        return fadeIn(tween(scaledDuration(160), easing = SlydeEasing.EmphasizedDecelerate)) +
            scaleIn(animationSpec = popupSpring(), initialScale = initialScale)
    }

    fun popupExitTransition(): ExitTransition {
        if (!effectiveAnimationsEnabled) return ExitTransition.None
        return fadeOut(tween(scaledDuration(125), easing = SlydeEasing.EmphasizedAccelerate)) +
            scaleOut(tween(scaledDuration(125), easing = SlydeEasing.EmphasizedAccelerate), targetScale = 0.97f)
    }
}

val LocalSlydeMotion = staticCompositionLocalOf { SlydeMotionConfig() }

/**
 * Adds a role-calibrated press scale response using a GPU-only [graphicsLayer] transform.
 * Small controls stay crisp; larger cards receive a gentler, deeper cushion.
 */
fun Modifier.slydePressScale(
    interactionSource: MutableInteractionSource,
    isCard: Boolean = false,
    enabled: Boolean = true
): Modifier = composed {
    val motion = LocalSlydeMotion.current
    if (!enabled || !motion.effectiveAnimationsEnabled) return@composed this

    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = if (isPressed) {
        if (isCard) motion.cardPressedScale else motion.buttonPressedScale
    } else {
        1f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (isCard) motion.cardSpring() else motion.buttonSpring(),
        label = if (isCard) "cardPressScale" else "buttonPressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Optional helper for triggering a subtle tactile tick when haptics are enabled.
 */
@Composable
fun rememberSlydeHapticClick(onClick: () -> Unit): () -> Unit {
    val motion = LocalSlydeMotion.current
    val haptic = LocalHapticFeedback.current
    return remember(onClick, motion.hapticsEnabled, haptic) {
        {
            if (motion.hapticsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
    }
}

/**
 * Unified premium popup dialog surface with smooth dimmed backdrop,
 * rounded corners, subtle glass elevation/border, and spring scale + fade entrance.
 */
@Composable
fun SlydePremiumDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    maxWidth: Dp = 440.dp,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    content: @Composable () -> Unit
) {
    val motion = LocalSlydeMotion.current
    val glass = LocalGlassTokens.current
    var visible by remember { mutableStateOf(!motion.effectiveAnimationsEnabled) }

    LaunchedEffect(motion.effectiveAnimationsEnabled) {
        visible = true
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
            usePlatformDefaultWidth = false
        )
    ) {
        val backdropAlpha by animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(motion.scaledDuration(180), easing = SlydeEasing.StandardSmooth),
            label = "popupBackdropAlpha"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .background(Color.Black.copy(alpha = (if (glass.isDark) 0.56f else 0.36f) * backdropAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = dismissOnClickOutside,
                    onClick = onDismissRequest
                )
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = motion.popupEnterTransition(),
                exit = motion.popupExitTransition()
            ) {
                Surface(
                    modifier = modifier
                        .fillMaxWidth()
                        .widthIn(max = maxWidth)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    shape = RoundedCornerShape(cornerRadius),
                    color = glass.glassSurfaceElevated,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, glass.glassBorderStrong),
                    tonalElevation = 10.dp,
                    shadowElevation = 18.dp,
                    content = content
                )
            }
        }
    }
}

/**
 * Motion-aware AlertDialog backed by [SlydePremiumDialog].
 * Provides consistent spring scale+fade entrance, dimmed backdrop, keyboard-safe padding,
 * and bounded scrollable body support while keeping compact dimensions.
 */
@Composable
fun SlydeAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    cornerRadius: Dp = 24.dp,
    maxWidth: Dp = 420.dp,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true
) {
    SlydePremiumDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        cornerRadius = cornerRadius,
        maxWidth = maxWidth,
        dismissOnBackPress = dismissOnBackPress,
        dismissOnClickOutside = dismissOnClickOutside
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null || title != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (icon != null) {
                        Box(contentAlignment = Alignment.Center) {
                            icon()
                        }
                    }
                    if (title != null) {
                        Box(modifier = Modifier.weight(1f)) {
                            ProvideTextStyle(
                                value = MaterialTheme.typography.titleLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            ) {
                                title()
                            }
                        }
                    }
                }
            }
            if (text != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    ProvideTextStyle(
                        value = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        text()
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

