package com.example

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.model.AccentPreset
import com.example.model.AppSettings
import com.example.model.StoragePermissionsState
import com.example.model.StorageStats
import com.example.model.ThemeMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import com.example.data.local.PreferencesManager
import com.example.ui.components.EclipseThemeStage
import com.example.ui.components.LiquidGlassSquashToggle
import com.example.ui.components.LiquidGlassThemeSwitch
import com.example.ui.components.ToggleVisualMode
import com.example.ui.components.computeEclipseThemeTransition
import com.example.ui.components.computeSquashLensKinematics
import com.example.ui.components.resolveToggleVisualMode
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.TitaniumAccent
import com.example.ui.theme.TitaniumAccentDeep
import com.example.ui.theme.UniversalFilesTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class LiquidGlassSquashToggleAndAppearanceTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `squash lens kinematics is circular at rest and stretches horizontally mid-flight`() {
        val restOff = computeSquashLensKinematics(progress = 0f, velocity = 0f)
        assertEquals(1.0f, restOff.lensScaleX, 0.001f)
        assertEquals(1.0f, restOff.lensScaleY, 0.001f)
        assertEquals(1.0f, restOff.capsuleScaleX, 0.001f)
        assertEquals(1.0f, restOff.capsuleScaleY, 0.001f)
        assertEquals(0.0f, restOff.meniscusAlpha, 0.001f)

        val restOn = computeSquashLensKinematics(progress = 1f, velocity = 0f)
        assertEquals(1.0f, restOn.lensScaleX, 0.001f)
        assertEquals(1.0f, restOn.lensScaleY, 0.001f)
        assertEquals(1.0f, restOn.capsuleScaleX, 0.001f)
        assertEquals(1.0f, restOn.capsuleScaleY, 0.001f)
        assertEquals(0.0f, restOn.meniscusAlpha, 0.001f)

        val midFlightRight = computeSquashLensKinematics(progress = 0.5f, velocity = 3.2f)
        assertTrue("Expected horizontal stretch > 1.1f, got ${midFlightRight.lensScaleX}", midFlightRight.lensScaleX > 1.1f)
        assertTrue("Expected vertical compression < 0.95f, got ${midFlightRight.lensScaleY}", midFlightRight.lensScaleY < 0.95f)
        assertTrue("Expected capsule reaction > 1.0f, got ${midFlightRight.capsuleScaleX}", midFlightRight.capsuleScaleX > 1.0f)
        assertTrue("Expected meniscus alpha > 0f, got ${midFlightRight.meniscusAlpha}", midFlightRight.meniscusAlpha > 0.1f)
        assertTrue("Expected trailing meniscus behind direction, got ${midFlightRight.meniscusTailOffset}", midFlightRight.meniscusTailOffset < 0f)

        val midFlightLeft = computeSquashLensKinematics(progress = 0.5f, velocity = -3.2f)
        assertTrue("Expected trailing meniscus positive moving left, got ${midFlightLeft.meniscusTailOffset}", midFlightLeft.meniscusTailOffset > 0f)
    }

    @Test
    fun `AccentPreset defines exact 8-color palette ending with Titanium`() {
        assertEquals(
            listOf(
                AccentPreset.RED,
                AccentPreset.ORANGE,
                AccentPreset.GREEN,
                AccentPreset.CYAN,
                AccentPreset.BLUE,
                AccentPreset.PURPLE,
                AccentPreset.PINK,
                AccentPreset.TITANIUM
            ),
            AccentPreset.entries
        )
        assertEquals(
            listOf("Red", "Orange", "Green", "Cyan", "Blue", "Purple", "Pink", "Titanium"),
            AccentPreset.entries.map { it.label }
        )
        assertEquals(Color(0xFFA7ADB5), TitaniumAccent)
    }

    @Test
    fun `Titanium accent persists via PreferencesManager and adapts for Dark and Light contrast`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesManager(context)
        prefs.setAccentPreset(AccentPreset.TITANIUM)
        val restored = prefs.settingsFlow.first().accentPreset
        assertEquals(AccentPreset.TITANIUM, restored)

        var darkPrimary: Color? = null
        var lightPrimary: Color? = null
        var mode by mutableStateOf(ThemeMode.DARK)

        composeTestRule.setContent {
            UniversalFilesTheme(themeMode = mode, accentPreset = AccentPreset.TITANIUM) {
                if (mode == ThemeMode.DARK) darkPrimary = MaterialTheme.colorScheme.primary
                if (mode == ThemeMode.LIGHT) lightPrimary = MaterialTheme.colorScheme.primary
            }
        }
        composeTestRule.waitForIdle()
        mode = ThemeMode.LIGHT
        composeTestRule.waitForIdle()

        assertEquals(TitaniumAccent, darkPrimary)
        assertEquals(TitaniumAccentDeep, lightPrimary)
    }

    @Test
    fun `SettingsScreen Appearance separates AMOLED toggle, shows 7 swatches, and removes Glass Diagnostics UI`() {
        var settingsState by mutableStateOf(AppSettings(themeMode = ThemeMode.LIGHT, accentPreset = AccentPreset.BLUE))

        composeTestRule.setContent {
            UniversalFilesTheme(
                themeMode = settingsState.themeMode,
                accentPreset = settingsState.accentPreset
            ) {
                SettingsScreen(
                    settings = settingsState,
                    permissions = StoragePermissionsState(),
                    stats = StorageStats(),
                    savedFolders = emptyList(),
                    thumbnailCacheBytes = 0L,
                    contentPadding = PaddingValues(0.dp),
                    onThemeChange = { mode -> settingsState = settingsState.copy(themeMode = mode) },
                    onAccentChange = { accent -> settingsState = settingsState.copy(accentPreset = accent) },
                    onGlassIntensityChange = {},
                    onLiquidGlassChange = { enabled -> settingsState = settingsState.copy(liquidGlassEnabled = enabled) },
                    onGridColumnsChange = {},
                    onLayoutChange = {},
                    onSortChange = {},
                    onHapticChange = {},
                    onAnimationsChange = {},
                    onLandingTabChange = {},
                    onConfirmExitCleanupChange = {},
                    onDefaultSwipeCategoryChange = {},
                    onDefaultSwipeSortChange = {},
                    onSwipeSensitivityChange = {},
                    onShowSwipeSizeChange = {},
                    onShowSwipeMetadataChange = {},
                    onSkipReviewedChange = {},
                    onEnableSwipeUndoChange = {},
                    onOpenSwipeCleaner = {},
                    onResetSwipeSession = {},
                    onOpenBin = {},
                    onConfirmBeforeDeleteChange = {},
                    onPreferTrashChange = {},
                    onWarnLargeDeleteChange = {},
                    onPermanentWarningChange = {},
                    onPlaybackSpeedChange = {},
                    onAutoRotateChange = {},
                    onRememberPositionChange = {},
                    onKeepScreenAwakeChange = {},
                    onPreferSubtitlesChange = {},
                    onGestureControlsChange = {},
                    onShowHiddenFilesChange = {},
                    onShowFileExtensionsChange = {},
                    onConfirmBeforeRenameChange = {},
                    onRequestPermissions = {},
                    onOpenAllFilesAccess = {},
                    onOpenAppSettings = {},
                    onAddSafFolder = {},
                    onRemoveSafFolder = {},
                    onRefreshIndex = {},
                    onClearThumbnailCache = {},
                    onOpenAbout = {}
                )
            }
        }

        composeTestRule.waitForIdle()

        // Glass Diagnostics panel is completely removed from Appearance UI
        composeTestRule.onNodeWithTag("liquid_glass_diagnostics_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("copy_glass_diagnostics_button").assertDoesNotExist()
        composeTestRule.onNodeWithText("Glass Diagnostics").assertDoesNotExist()
        composeTestRule.onNodeWithText("Copy Report").assertDoesNotExist()

        // Primary theme selector is now the interactive Liquid Glass Eclipse switch (no text inside switch)
        composeTestRule.onNodeWithTag("theme_segmented_control").assertDoesNotExist()
        composeTestRule.onNodeWithTag("theme_eclipse_switch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("theme_eclipse_switch")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Light mode"))

        // Independent AMOLED toggle switches cleanly between LIGHT -> AMOLED -> DARK -> AMOLED -> LIGHT
        composeTestRule.onNodeWithText("AMOLED Mode").assertIsDisplayed()
        composeTestRule.onNodeWithText("Use a true black background for OLED displays.").assertIsDisplayed()

        composeTestRule.onNodeWithTag("amoled_mode_toggle").performClick()
        composeTestRule.waitForIdle()
        assertEquals(ThemeMode.AMOLED, settingsState.themeMode)
        composeTestRule.onNodeWithTag("theme_eclipse_switch")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Dark mode"))

        composeTestRule.onNodeWithTag("amoled_mode_toggle").performClick()
        composeTestRule.waitForIdle()
        assertEquals(ThemeMode.DARK, settingsState.themeMode)

        composeTestRule.onNodeWithTag("amoled_mode_toggle").performClick()
        composeTestRule.waitForIdle()
        assertEquals(ThemeMode.AMOLED, settingsState.themeMode)

        composeTestRule.onNodeWithTag("theme_eclipse_switch").performClick()
        composeTestRule.waitForIdle()
        assertEquals(ThemeMode.LIGHT, settingsState.themeMode)

        // All 7 circular accent swatches exist and update accent preset
        composeTestRule.onNodeWithTag("accent_palette_row").assertIsDisplayed()
        AccentPreset.entries.forEach { preset ->
            composeTestRule.onNodeWithTag("accent_chip_${preset.name.lowercase()}")
                .performScrollTo()
                .performClick()
            composeTestRule.waitForIdle()
            assertEquals(preset, settingsState.accentPreset)
        }
    }

    @Test
    fun `LiquidGlassSquashToggle toggles rapidly across all themes and accents with Switch role`() {
        var checked by mutableStateOf(false)
        var themeMode by mutableStateOf(ThemeMode.DARK)
        var accent by mutableStateOf(AccentPreset.RED)

        composeTestRule.setContent {
            UniversalFilesTheme(themeMode = themeMode, accentPreset = accent) {
                LiquidGlassSquashToggle(
                    checked = checked,
                    onCheckedChange = { checked = it },
                    modifier = Modifier.testTag("squash_toggle_under_test")
                )
            }
        }

        val toggle = composeTestRule.onNodeWithTag("squash_toggle_under_test")
        toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        toggle.assertIsOff()

        for (mode in ThemeMode.entries) {
            themeMode = mode
            for (preset in AccentPreset.entries) {
                accent = preset
                val expected = !checked
                toggle.performClick()
                composeTestRule.waitForIdle()
                assertEquals(expected, checked)
                if (expected) toggle.assertIsOn() else toggle.assertIsOff()
            }
        }
    }

    @Test
    fun `flat mode disables squash stretch breathing and meniscus while optical mode enables them`() {
        assertEquals(ToggleVisualMode.FLAT, resolveToggleVisualMode(false))
        assertEquals(ToggleVisualMode.OPTICAL_LIQUID_GLASS, resolveToggleVisualMode(true))

        val flatMid = computeSquashLensKinematics(
            progress = 0.5f,
            velocity = 3.5f,
            liquidGlassEnabled = false
        )
        assertEquals(1.0f, flatMid.lensScaleX, 0.0001f)
        assertEquals(1.0f, flatMid.lensScaleY, 0.0001f)
        assertEquals(1.0f, flatMid.capsuleScaleX, 0.0001f)
        assertEquals(1.0f, flatMid.capsuleScaleY, 0.0001f)
        assertEquals(0.0f, flatMid.meniscusAlpha, 0.0001f)
        assertEquals(0.0f, flatMid.meniscusTailOffset, 0.0001f)

        val opticalMid = computeSquashLensKinematics(
            progress = 0.5f,
            velocity = 3.5f,
            liquidGlassEnabled = true
        )
        assertTrue(opticalMid.lensScaleX > 1.1f)
        assertTrue(opticalMid.lensScaleY < 0.95f)
        assertTrue(opticalMid.capsuleScaleX > 1.0f)
        assertTrue(opticalMid.meniscusAlpha > 0.1f)
    }

    @Test
    fun `global liquidGlassEnabled propagates via theme and preserves independent toggle state`() {
        var liquidGlassEnabled by mutableStateOf(false)
        var toggleChecked by mutableStateOf(true)
        var observedGlassToken = true

        composeTestRule.setContent {
            UniversalFilesTheme(
                themeMode = ThemeMode.DARK,
                accentPreset = AccentPreset.BLUE,
                liquidGlassEnabled = liquidGlassEnabled
            ) {
                observedGlassToken = LocalGlassTokens.current.liquidGlassEnabled
                LiquidGlassSquashToggle(
                    checked = toggleChecked,
                    onCheckedChange = { toggleChecked = it },
                    modifier = Modifier.testTag("mode_switch_toggle")
                )
            }
        }

        val toggle = composeTestRule.onNodeWithTag("mode_switch_toggle")
        composeTestRule.waitForIdle()
        assertEquals(false, observedGlassToken)
        toggle.assertIsOn()

        liquidGlassEnabled = true
        composeTestRule.waitForIdle()
        assertEquals(true, observedGlassToken)
        assertEquals(true, toggleChecked)
        toggle.assertIsOn()

        toggle.performClick()
        composeTestRule.waitForIdle()
        assertEquals(false, toggleChecked)
        toggle.assertIsOff()

        liquidGlassEnabled = false
        composeTestRule.waitForIdle()
        assertEquals(false, observedGlassToken)
        assertEquals(false, toggleChecked)
        toggle.assertIsOff()
    }

    @Test
    fun `eclipse theme transition flows Sun to Eclipse corona to Crescent Moon and respects flat mode`() {
        val sun = computeEclipseThemeTransition(progress = 0f, velocity = 0f, liquidGlassEnabled = true)
        assertEquals(EclipseThemeStage.SUN, sun.stage)
        assertEquals(1f, sun.sunAlpha, 0.001f)
        assertEquals(0f, sun.eclipseAmount, 0.001f)
        assertEquals(0f, sun.coronaAlpha, 0.001f)
        assertEquals(0f, sun.moonAlpha, 0.001f)
        assertEquals(1f, sun.lensScaleX, 0.001f)

        val eclipse = computeEclipseThemeTransition(progress = 0.50f, velocity = 1.6f, liquidGlassEnabled = true)
        assertEquals(EclipseThemeStage.ECLIPSE, eclipse.stage)
        assertEquals(1f, eclipse.eclipseAmount, 0.01f)
        assertEquals(1f, eclipse.coronaAlpha, 0.01f)
        assertEquals(0f, eclipse.occluderNormalizedOffset, 0.02f)
        assertTrue(
            "Expected subtle circular lens breathing (1.0 < scaleX <= 1.05), got ${eclipse.lensScaleX}",
            eclipse.lensScaleX in 1.01f..1.05f
        )
        assertTrue("Expected capsule reaction in optical mode", eclipse.capsuleScaleX > 1.0f)

        val moon = computeEclipseThemeTransition(progress = 1f, velocity = 0f, liquidGlassEnabled = true)
        assertEquals(EclipseThemeStage.CRESCENT_MOON, moon.stage)
        assertEquals(0f, moon.sunAlpha, 0.001f)
        assertEquals(0f, moon.eclipseAmount, 0.001f)
        assertEquals(0f, moon.coronaAlpha, 0.001f)
        assertEquals(1f, moon.moonAlpha, 0.001f)
        assertEquals(1f, moon.lensScaleX, 0.001f)

        // Flat mode preserves the exact eclipse sequence while keeping geometry rigid
        val flatEclipse = computeEclipseThemeTransition(progress = 0.50f, velocity = 2.0f, liquidGlassEnabled = false)
        assertEquals(EclipseThemeStage.ECLIPSE, flatEclipse.stage)
        assertEquals(1f, flatEclipse.coronaAlpha, 0.01f)
        assertEquals(1f, flatEclipse.lensScaleX, 0.0001f)
        assertEquals(1f, flatEclipse.lensScaleY, 0.0001f)
        assertEquals(1f, flatEclipse.capsuleScaleX, 0.0001f)
        assertEquals(1f, flatEclipse.iconMagnification, 0.0001f)
    }

    @Test
    fun `LiquidGlassThemeSwitch toggles Light and Dark with Switch semantics in both glass modes`() {
        var isDark by mutableStateOf(false)
        var glassOn by mutableStateOf(true)
        var calls = 0

        composeTestRule.setContent {
            UniversalFilesTheme(
                themeMode = if (isDark) ThemeMode.DARK else ThemeMode.LIGHT,
                liquidGlassEnabled = glassOn
            ) {
                LiquidGlassThemeSwitch(
                    isDarkMode = isDark,
                    onToggleTheme = { target ->
                        calls++
                        isDark = target
                    },
                    modifier = Modifier.testTag("standalone_eclipse_switch")
                )
            }
        }

        val sw = composeTestRule.onNodeWithTag("standalone_eclipse_switch")
        sw.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        sw.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Light mode"))

        // Light -> Dark (Optical ON)
        sw.performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, isDark)
        assertEquals(1, calls)
        sw.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Dark mode"))

        // Switch global Liquid Glass OFF, then Dark -> Light (Flat Mode)
        glassOn = false
        composeTestRule.waitForIdle()
        sw.performClick()
        composeTestRule.waitForIdle()
        assertEquals(false, isDark)
        assertEquals(2, calls)
        sw.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Light mode"))

        // Rapid repeated taps reverse cleanly and settle deterministically
        glassOn = true
        composeTestRule.waitForIdle()
        sw.performClick()
        sw.performClick()
        sw.performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, isDark)
    }
}
