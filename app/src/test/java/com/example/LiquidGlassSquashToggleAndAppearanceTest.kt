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
import com.example.ui.components.LiquidGlassSquashToggle
import com.example.ui.components.computeSquashLensKinematics
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.UniversalFilesTheme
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
    fun `AccentPreset defines exact 7-color palette in required order`() {
        assertEquals(
            listOf(
                AccentPreset.RED,
                AccentPreset.ORANGE,
                AccentPreset.GREEN,
                AccentPreset.CYAN,
                AccentPreset.BLUE,
                AccentPreset.PURPLE,
                AccentPreset.PINK
            ),
            AccentPreset.entries
        )
        assertEquals(
            listOf("Red", "Orange", "Green", "Cyan", "Blue", "Purple", "Pink"),
            AccentPreset.entries.map { it.label }
        )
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

        // Primary theme selector offers Dark and Light only
        composeTestRule.onNodeWithTag("theme_segmented_control").assertIsDisplayed()
        composeTestRule.onNodeWithText("Dark").assertIsDisplayed()
        composeTestRule.onNodeWithText("Light").assertIsDisplayed()

        // Independent AMOLED toggle switches cleanly between LIGHT -> AMOLED -> DARK -> LIGHT
        composeTestRule.onNodeWithText("AMOLED Mode").assertIsDisplayed()
        composeTestRule.onNodeWithText("Use a true black background for OLED displays.").assertIsDisplayed()

        composeTestRule.onNodeWithTag("amoled_mode_toggle").performClick()
        composeTestRule.waitForIdle()
        assertEquals(ThemeMode.AMOLED, settingsState.themeMode)

        composeTestRule.onNodeWithTag("amoled_mode_toggle").performClick()
        composeTestRule.waitForIdle()
        assertEquals(ThemeMode.DARK, settingsState.themeMode)

        composeTestRule.onNodeWithTag("amoled_mode_toggle").performClick()
        composeTestRule.waitForIdle()
        assertEquals(ThemeMode.AMOLED, settingsState.themeMode)

        composeTestRule.onNodeWithText("Light").performClick()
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
}
