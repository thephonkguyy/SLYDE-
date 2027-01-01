package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.AccentPreset
import com.example.model.CardDensity
import com.example.model.GlassIntensity
import com.example.model.ThemeMode

@Immutable
data class GlassTokens(
    val glassSurface: Color,
    val glassSurfaceSecondary: Color,
    val glassSurfaceElevated: Color,
    val glassBorder: Color,
    val glassBorderStrong: Color,
    val glassHighlight: Color,
    val navBarSurface: Color,
    val navBarBorder: Color,
    val ambientGlowStart: Color,
    val ambientGlowEnd: Color,
    val accentGlow: Color,
    val textMuted: Color,
    val previewViewportBg: Color,
    val isDark: Boolean,
    val isAmoled: Boolean,
    val glassIntensity: GlassIntensity,
    val cardRadius: Dp,
    val cardPadding: Dp,
    val liquidGlassEnabled: Boolean = false
)

val LocalGlassTokens = staticCompositionLocalOf {
    GlassTokens(
        glassSurface = ObsidianGlassPrimary,
        glassSurfaceSecondary = ObsidianGlassSecondary,
        glassSurfaceElevated = Color(0xE0171A20),
        glassBorder = ObsidianGlassBorder,
        glassBorderStrong = ObsidianGlassBorderStrong,
        glassHighlight = ObsidianGlassHighlight,
        navBarSurface = Color(0xE6101216),
        navBarBorder = Color(0x1FFFFFFF),
        ambientGlowStart = Color(0x16A78BFA),
        ambientGlowEnd = Color(0x0D55C8FF),
        accentGlow = ElectricViolet.copy(alpha = 0.24f),
        textMuted = ObsidianTextMuted,
        previewViewportBg = Color(0xFF0A0C10),
        isDark = true,
        isAmoled = false,
        glassIntensity = GlassIntensity.BALANCED,
        cardRadius = 22.dp,
        cardPadding = 16.dp,
        liquidGlassEnabled = false
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SlydeFixTheme(
    themeMode: ThemeMode = ThemeMode.AMOLED,
    accentPreset: AccentPreset = AccentPreset.BLUE,
    glassIntensity: GlassIntensity = GlassIntensity.BALANCED,
    cardDensity: CardDensity = CardDensity.ROUNDED,
    liquidGlassEnabled: Boolean = false,
    content: @Composable () -> Unit
) {
    val primaryDark = when (accentPreset) {
        AccentPreset.RED -> AccentRed
        AccentPreset.ORANGE -> AccentOrange
        AccentPreset.GREEN -> EmeraldGreen
        AccentPreset.CYAN -> AccentSkyCyan
        AccentPreset.BLUE -> ElectricBlue
        AccentPreset.PURPLE -> ElectricViolet
        AccentPreset.PINK -> AccentPink
        AccentPreset.TITANIUM -> TitaniumAccent
    }
    val primaryAmoled = when (accentPreset) {
        AccentPreset.RED -> AccentRed
        AccentPreset.ORANGE -> AccentOrange
        AccentPreset.GREEN -> AmoledSuccess
        AccentPreset.CYAN -> AccentSkyCyan
        AccentPreset.BLUE -> AmoledAccent
        AccentPreset.PURPLE -> ElectricViolet
        AccentPreset.PINK -> AccentPink
        AccentPreset.TITANIUM -> TitaniumAccent
    }
    val primaryLight = when (accentPreset) {
        AccentPreset.RED -> AccentRedDeep
        AccentPreset.ORANGE -> AccentOrangeDeep
        AccentPreset.GREEN -> EmeraldGreenDeep
        AccentPreset.CYAN -> AccentSkyCyanDeep
        AccentPreset.BLUE -> ElectricBlueDeep
        AccentPreset.PURPLE -> ElectricVioletDeep
        AccentPreset.PINK -> AccentPinkDeep
        AccentPreset.TITANIUM -> TitaniumAccentDeep
    }
    val onPrimaryDark = Color(0xFF05080D)

    val intensityAlpha = when (glassIntensity) {
        GlassIntensity.SUBTLE -> 0.036f
        GlassIntensity.BALANCED -> 0.060f
        GlassIntensity.LIQUID -> 0.095f
    }
    val secondaryAlpha = when (glassIntensity) {
        GlassIntensity.SUBTLE -> 0.022f
        GlassIntensity.BALANCED -> 0.040f
        GlassIntensity.LIQUID -> 0.062f
    }
    val borderAlpha = when (glassIntensity) {
        GlassIntensity.SUBTLE -> 0.08f
        GlassIntensity.BALANCED -> 0.12f
        GlassIntensity.LIQUID -> 0.18f
    }
    val highlightAlpha = when (glassIntensity) {
        GlassIntensity.SUBTLE -> 0.05f
        GlassIntensity.BALANCED -> 0.09f
        GlassIntensity.LIQUID -> 0.15f
    }

    val radius = if (cardDensity == CardDensity.COMPACT) 14.dp else 22.dp
    val pad = if (cardDensity == CardDensity.COMPACT) 12.dp else 16.dp

    val colorScheme = when (themeMode) {
        ThemeMode.DARK -> darkColorScheme(
            primary = primaryDark,
            onPrimary = onPrimaryDark,
            primaryContainer = primaryDark.copy(alpha = 0.18f),
            onPrimaryContainer = Color.White,
            secondary = IceBlue,
            onSecondary = Color(0xFF06151C),
            secondaryContainer = Color(0xFF15202B),
            onSecondaryContainer = IceBlue,
            tertiary = StatusSuccess,
            onTertiary = Color(0xFF061F15),
            background = ObsidianBgPrimary,
            onBackground = ObsidianTextPrimary,
            surface = ObsidianBgSecondary,
            onSurface = ObsidianTextPrimary,
            surfaceVariant = ObsidianBgElevated,
            onSurfaceVariant = ObsidianTextSecondary,
            surfaceContainerLowest = Color(0xFF06070A),
            surfaceContainerLow = ObsidianBgSecondary,
            surfaceContainer = Color(0xFF14171D),
            surfaceContainerHigh = ObsidianBgElevated,
            surfaceContainerHighest = Color(0xFF1F242C),
            surfaceDim = ObsidianBgPrimary,
            surfaceBright = Color(0xFF232832),
            outline = ObsidianGlassBorderStrong,
            outlineVariant = ObsidianGlassBorder,
            error = StatusDelete,
            onError = Color.White,
            errorContainer = Color(0xFF3A1318),
            onErrorContainer = Color(0xFFFFB4BA)
        )
        ThemeMode.AMOLED -> darkColorScheme(
            primary = primaryAmoled,
            onPrimary = onPrimaryDark,
            primaryContainer = primaryAmoled.copy(alpha = 0.18f),
            onPrimaryContainer = AmoledTextPrimary,
            secondary = AmoledSecondaryAccent,
            onSecondary = Color.White,
            secondaryContainer = AmoledSurfaceSecondary,
            onSecondaryContainer = AmoledSecondaryAccent,
            tertiary = AmoledSuccess,
            onTertiary = Color(0xFF031F14),
            background = AmoledBackground,
            onBackground = AmoledTextPrimary,
            surface = AmoledSurfacePrimary,
            onSurface = AmoledTextPrimary,
            surfaceVariant = AmoledSurfaceSecondary,
            onSurfaceVariant = AmoledTextSecondary,
            surfaceContainerLowest = AmoledBackground,
            surfaceContainerLow = AmoledSurfacePrimary,
            surfaceContainer = AmoledSurfaceSecondary,
            surfaceContainerHigh = AmoledSurfaceElevated,
            surfaceContainerHighest = Color(0xFF282832),
            surfaceDim = AmoledBackground,
            surfaceBright = AmoledSurfaceElevated,
            outline = Color(0xFF3E3E4B),
            outlineVariant = AmoledDivider,
            error = AmoledDestructive,
            onError = Color.White,
            errorContainer = Color(0xFF331016),
            onErrorContainer = Color(0xFFFFC1C9)
        )
        ThemeMode.LIGHT -> lightColorScheme(
            primary = primaryLight,
            onPrimary = Color.White,
            primaryContainer = primaryLight.copy(alpha = 0.14f),
            onPrimaryContainer = LightTextPrimary,
            secondary = ElectricBlueDeep,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE0F2FE),
            onSecondaryContainer = Color(0xFF0C4A6E),
            tertiary = EmeraldGreenDeep,
            onTertiary = Color.White,
            background = LightBg,
            onBackground = LightTextPrimary,
            surface = LightBgElevated,
            onSurface = LightTextPrimary,
            surfaceVariant = LightCardAlt,
            onSurfaceVariant = LightTextSecondary,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF8F9FC),
            surfaceContainer = Color(0xFFF0F2F6),
            surfaceContainerHigh = LightCardAlt,
            surfaceContainerHighest = Color(0xFFDFE4EC),
            surfaceDim = Color(0xFFE2E6ED),
            surfaceBright = Color.White,
            outline = LightBorderStrong,
            outlineVariant = LightBorder,
            error = AccentDangerDark,
            onError = Color.White,
            errorContainer = Color(0xFFFFE4E7),
            onErrorContainer = Color(0xFF6A0F1A)
        )
    }

    val glassTokens = when (themeMode) {
        ThemeMode.DARK -> GlassTokens(
            glassSurface = Color.White.copy(alpha = intensityAlpha),
            glassSurfaceSecondary = Color.White.copy(alpha = secondaryAlpha),
            glassSurfaceElevated = ObsidianBgElevated.copy(alpha = 0.94f),
            glassBorder = Color.White.copy(alpha = borderAlpha),
            glassBorderStrong = Color.White.copy(alpha = (borderAlpha + 0.08f).coerceAtMost(0.28f)),
            glassHighlight = Color.White.copy(alpha = highlightAlpha),
            navBarSurface = ObsidianBgSecondary.copy(alpha = 0.90f),
            navBarBorder = Color.White.copy(alpha = 0.12f),
            ambientGlowStart = primaryDark.copy(alpha = 0.10f),
            ambientGlowEnd = IceBlue.copy(alpha = 0.055f),
            accentGlow = primaryDark.copy(alpha = 0.28f),
            textMuted = ObsidianTextMuted,
            previewViewportBg = Color(0xFF0A0C10),
            isDark = true,
            isAmoled = false,
            glassIntensity = glassIntensity,
            cardRadius = radius,
            cardPadding = pad,
            liquidGlassEnabled = liquidGlassEnabled
        )
        ThemeMode.AMOLED -> GlassTokens(
            glassSurface = AmoledSurfacePrimary,
            glassSurfaceSecondary = AmoledSurfaceSecondary,
            glassSurfaceElevated = AmoledSurfaceElevated,
            glassBorder = AmoledDivider,
            glassBorderStrong = Color(0xFF3E3E4B),
            glassHighlight = Color.White.copy(alpha = highlightAlpha * 0.65f),
            navBarSurface = Color(0xF2101014),
            navBarBorder = AmoledDivider,
            ambientGlowStart = primaryAmoled.copy(alpha = 0.055f),
            ambientGlowEnd = AmoledSecondaryAccent.copy(alpha = 0.045f),
            accentGlow = primaryAmoled.copy(alpha = 0.24f),
            textMuted = AmoledTextDisabled,
            previewViewportBg = Color(0xFF07070A),
            isDark = true,
            isAmoled = true,
            glassIntensity = glassIntensity,
            cardRadius = radius,
            cardPadding = pad,
            liquidGlassEnabled = liquidGlassEnabled
        )
        ThemeMode.LIGHT -> GlassTokens(
            glassSurface = Color.White.copy(alpha = when (glassIntensity) {
                GlassIntensity.SUBTLE -> 0.94f
                GlassIntensity.BALANCED -> 0.88f
                GlassIntensity.LIQUID -> 0.76f
            }),
            glassSurfaceSecondary = Color(0x0D0F172A),
            glassSurfaceElevated = Color.White.copy(alpha = 0.96f),
            glassBorder = LightBorder,
            glassBorderStrong = LightBorderStrong,
            glassHighlight = Color.White.copy(alpha = 0.72f),
            navBarSurface = Color.White.copy(alpha = 0.92f),
            navBarBorder = LightBorderStrong,
            ambientGlowStart = primaryLight.copy(alpha = 0.07f),
            ambientGlowEnd = ElectricBlueDeep.copy(alpha = 0.04f),
            accentGlow = primaryLight.copy(alpha = 0.18f),
            textMuted = LightTextMuted,
            previewViewportBg = Color(0xFFE7EBF2),
            isDark = false,
            isAmoled = false,
            glassIntensity = glassIntensity,
            cardRadius = radius,
            cardPadding = pad,
            liquidGlassEnabled = liquidGlassEnabled
        )
    }

    CompositionLocalProvider(
        LocalGlassTokens provides glassTokens,
        LocalContentColor provides colorScheme.onBackground
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}

@Composable
fun UniversalFilesTheme(
    themeMode: ThemeMode = ThemeMode.AMOLED,
    accentPreset: AccentPreset = AccentPreset.BLUE,
    glassIntensity: GlassIntensity = GlassIntensity.BALANCED,
    cardDensity: CardDensity = CardDensity.ROUNDED,
    liquidGlassEnabled: Boolean = false,
    content: @Composable () -> Unit
) = SlydeFixTheme(
    themeMode = themeMode,
    accentPreset = accentPreset,
    glassIntensity = glassIntensity,
    cardDensity = cardDensity,
    liquidGlassEnabled = liquidGlassEnabled,
    content = content
)
