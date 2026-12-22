package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AmoledAccent
import com.example.ui.theme.AmoledSecondaryAccent
import com.example.ui.theme.LocalGlassTokens

data class TutorialStep(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val primaryColor: Color,
    val secondaryColor: Color
)

private val TUTORIAL_STEPS = listOf(
    TutorialStep(
        title = "Home",
        description = "Everything starts here. Check your storage and find your recent files.",
        icon = Icons.Outlined.Home,
        primaryColor = AmoledAccent,
        secondaryColor = Color(0xFF0099FF)
    ),
    TutorialStep(
        title = "Explorer",
        description = "Browse your folders, find files and manage everything in one place.",
        icon = Icons.Outlined.Folder,
        primaryColor = AmoledSecondaryAccent,
        secondaryColor = Color(0xFF6D28D9)
    ),
    TutorialStep(
        title = "Gallery",
        description = "View your photos and videos in a beautiful, full-screen experience.",
        icon = Icons.Outlined.PhotoLibrary,
        primaryColor = AmoledAccent,
        secondaryColor = Color(0xFF38BDF8)
    ),
    TutorialStep(
        title = "Media Player",
        description = "Play your videos and enjoy your media with simple, powerful controls.",
        icon = Icons.Outlined.PlayCircle,
        primaryColor = AmoledSecondaryAccent,
        secondaryColor = Color(0xFFA855F7)
    ),
    TutorialStep(
        title = "Swipe Cleaner",
        description = "Swipe right to keep a file or left to add it to your deletion list. You decide what stays.",
        icon = Icons.Outlined.Swipe,
        primaryColor = AmoledAccent,
        secondaryColor = AmoledSecondaryAccent
    ),
    TutorialStep(
        title = "Private Vault",
        description = "Keep your personal files protected in your private space.",
        icon = Icons.Outlined.Lock,
        primaryColor = AmoledSecondaryAccent,
        secondaryColor = Color(0xFF7C3AED)
    ),
    TutorialStep(
        title = "Trash",
        description = "Review files waiting to be deleted and manage your previous actions.",
        icon = Icons.Outlined.Delete,
        primaryColor = AmoledAccent,
        secondaryColor = Color(0xFFFF526D)
    )
)

@Composable
fun FirstTimeTutorialDialog(
    animationsEnabled: Boolean,
    onDismiss: (dontShowAgain: Boolean) -> Unit
) {
    var currentStepIndex by remember { mutableIntStateOf(0) }
    var dontShowAgain by remember { mutableStateOf(false) }
    var isTransitioning by remember { mutableStateOf(false) }

    val totalSteps = TUTORIAL_STEPS.size
    val currentStep = TUTORIAL_STEPS[currentStepIndex]
    val glass = LocalGlassTokens.current

    LaunchedEffect(currentStepIndex) {
        if (isTransitioning) {
            delay(100L)
            isTransitioning = false
        }
    }

    val onNextClick: () -> Unit = {
        if (!isTransitioning) {
            if (currentStepIndex < totalSteps - 1) {
                isTransitioning = true
                currentStepIndex++
            } else {
                onDismiss(dontShowAgain)
            }
        }
    }

    val motion = LocalSlydeMotion.current
    var dialogVisible by remember { mutableStateOf(!(animationsEnabled && motion.effectiveAnimationsEnabled)) }
    LaunchedEffect(Unit) {
        dialogVisible = true
    }

    Dialog(
        onDismissRequest = { onDismiss(dontShowAgain) },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .testTag("tutorial_dialog"),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = dialogVisible,
                enter = motion.popupEnterTransition(),
                exit = motion.popupExitTransition()
            ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = glass.glassSurfaceElevated,
                border = BorderStroke(
                    1.dp,
                    Brush.verticalGradient(
                        colors = listOf(
                            currentStep.primaryColor.copy(alpha = 0.5f),
                            glass.glassBorder,
                            currentStep.secondaryColor.copy(alpha = 0.25f)
                        )
                    )
                ),
                shadowElevation = 16.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Header Brand Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = currentStep.primaryColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, currentStep.primaryColor.copy(alpha = 0.28f))
                        ) {
                            Text(
                                text = "Step ${currentStepIndex + 1} of $totalSteps",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.5.sp
                                ),
                                color = currentStep.primaryColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        TextButton(
                            onClick = { onDismiss(dontShowAgain) },
                            modifier = Modifier.testTag("tutorial_skip_button")
                        ) {
                            Text(
                                text = "Skip",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Title & Subtitle
                    Text(
                        text = "Welcome to SLYDE!",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "Your files, your space. Let's show you around.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    // Animated Step Card Content
                    AnimatedContent(
                        targetState = currentStepIndex,
                        transitionSpec = {
                            if (!animationsEnabled) {
                                (fadeIn(tween(0))) togetherWith (fadeOut(tween(0)))
                            } else {
                                val direction = if (targetState > initialState) 1 else -1
                                (slideInHorizontally(
                                    animationSpec = tween(280, easing = FastOutSlowInEasing),
                                    initialOffsetX = { fullWidth -> fullWidth * direction }
                                ) + fadeIn(tween(240))) togetherWith
                                (slideOutHorizontally(
                                    animationSpec = tween(240, easing = FastOutSlowInEasing),
                                    targetOffsetX = { fullWidth -> -fullWidth * direction }
                                ) + fadeOut(tween(200)))
                            }
                        },
                        label = "tutorial_step_content",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tutorial_step_card")
                    ) { targetIndex ->
                        val step = TUTORIAL_STEPS[targetIndex]
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(glass.glassSurface)
                                .border(1.dp, glass.glassBorder, RoundedCornerShape(20.dp))
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Step Icon with vibrant glow backdrop
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                step.primaryColor.copy(alpha = 0.22f),
                                                step.secondaryColor.copy(alpha = 0.16f)
                                            )
                                        )
                                    )
                                    .border(
                                        width = 1.5.dp,
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                step.primaryColor.copy(alpha = 0.6f),
                                                step.secondaryColor.copy(alpha = 0.4f)
                                            )
                                        ),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = step.icon,
                                    contentDescription = step.title,
                                    tint = step.primaryColor,
                                    modifier = Modifier.size(36.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = step.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                minLines = 2
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Step Dots Indicator
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (i in 0 until totalSteps) {
                            val isActive = i == currentStepIndex
                            val dotWidth by animateDpAsState(
                                targetValue = if (isActive) 22.dp else 6.dp,
                                animationSpec = tween(durationMillis = 200),
                                label = "dot_width"
                            )
                            val dotColor = if (isActive) currentStep.primaryColor else glass.glassBorderStrong
                            Box(
                                modifier = Modifier
                                    .height(6.dp)
                                    .width(if (animationsEnabled) dotWidth else if (isActive) 22.dp else 6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(dotColor)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // "Don't show again" Checkbox Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { dontShowAgain = !dontShowAgain }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("tutorial_dont_show_again_checkbox"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = dontShowAgain,
                            onCheckedChange = { dontShowAgain = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = currentStep.primaryColor,
                                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Don't show again",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Bottom Action Button: Next or Get Started
                    Button(
                        onClick = onNextClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag(if (currentStepIndex == totalSteps - 1) "tutorial_get_started_button" else "tutorial_next_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = currentStep.primaryColor,
                            contentColor = Color.Black
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = if (currentStepIndex == totalSteps - 1) "Get Started" else "Next",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = if (currentStepIndex == totalSteps - 1) Icons.Outlined.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            }
        }
    }
}
