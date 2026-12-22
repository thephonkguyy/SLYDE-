package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmoledBackground
import com.example.ui.theme.AmoledTextPrimary
import kotlinx.coroutines.delay

/**
 * Minimalist animated launch splash overlay for SLYDE:
 * displays only the SLYDE wordmark with a subtle fade-in animation
 * (no logo, no icon, no tagline).
 */
@Composable
fun SlydeFixSplashOverlay(
    animationsEnabled: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val titleAlpha = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            titleAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
            )
            delay(380)
            overlayAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        } else {
            delay(350)
        }
        onFinished()
    }

    val noRipple = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(AmoledBackground)
            .clickable(
                interactionSource = noRipple,
                indication = null,
                onClick = onFinished
            )
            .testTag("sylde_splash"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "SLYDE",
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = 36.sp,
                letterSpacing = 7.sp,
                fontWeight = FontWeight.Bold
            ),
            color = AmoledTextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .graphicsLayer { alpha = titleAlpha.value }
        )
    }
}
