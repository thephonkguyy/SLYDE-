package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.model.AppSettings
import com.example.model.StoragePermissionsState
import com.example.model.StorageStats
import com.example.model.ThemeMode
import com.example.ui.components.BackdropLayerState
import com.example.ui.components.FloatingCapsuleNavigationBar
import com.example.ui.navigation.BottomNavTab
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.UniversalFilesTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies default Normal Mode (OFF), Liquid Glass Mode (ON), runtime toggling without restart,
 * DataStore persistence, and Settings -> Appearance toggle UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class LiquidGlassToggleAndModesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val tabs = BottomNavTab.entries

    @Test
    fun `default AppSettings starts in Normal Mode with Liquid Glass off`() {
        assertFalse(AppSettings().liquidGlassEnabled)
    }

    @Test
    fun `PreferencesManager persists Liquid Glass toggle in DataStore`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<UniversalFilesApp>()
        val prefs = PreferencesManager(context)

        // Default is OFF
        prefs.setLiquidGlassEnabled(false)
        assertFalse(prefs.settingsFlow.first().liquidGlassEnabled)

        // Persist ON
        prefs.setLiquidGlassEnabled(true)
        assertTrue(prefs.settingsFlow.first().liquidGlassEnabled)

        // Persist back OFF
        prefs.setLiquidGlassEnabled(false)
        assertFalse(prefs.settingsFlow.first().liquidGlassEnabled)
    }

    @Test
    fun `normal mode renders cleanly preserves dimensions and handles tab tap and drag`() {
        var currentIndex by mutableIntStateOf(0)
        var clearClicks = 0

        composeTestRule.setContent {
            UniversalFilesTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.width(412.dp)) {
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = currentIndex,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = false,
                        onTabSelected = { tab -> currentIndex = tabs.indexOf(tab) },
                        onSwipeClearClick = { clearClicks++ },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        val density = composeTestRule.density
        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(56f, with(density) { capsuleBounds.height.toDp().value }, 1.0f)

        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_home").assertIsSelected()

        // Tap across tabs
        composeTestRule.onNodeWithTag("nav_images").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, currentIndex)
        composeTestRule.onNodeWithTag("nav_images").assertIsSelected()

        // Drag from Images to Files in Normal Mode
        val imagesCenter = Offset(
            composeTestRule.onNodeWithTag("nav_images").fetchSemanticsNode().boundsInRoot.center.x - capsuleBounds.left,
            composeTestRule.onNodeWithTag("nav_images").fetchSemanticsNode().boundsInRoot.center.y - capsuleBounds.top
        )
        val filesCenter = Offset(
            composeTestRule.onNodeWithTag("nav_files").fetchSemanticsNode().boundsInRoot.center.x - capsuleBounds.left,
            composeTestRule.onNodeWithTag("nav_files").fetchSemanticsNode().boundsInRoot.center.y - capsuleBounds.top
        )
        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(imagesCenter)
            moveTo(filesCenter)
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(3, currentIndex)

        composeTestRule.onNodeWithTag("nav_swipe_clear_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, clearClicks)
    }

    @Test
    fun `toggling Liquid Glass off to on to off at runtime preserves selected tab cleanly`() {
        var currentIndex by mutableIntStateOf(2)
        var liquidGlass by mutableStateOf(false)

        composeTestRule.setContent {
            UniversalFilesTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.width(412.dp)) {
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = currentIndex,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = liquidGlass,
                        onTabSelected = { tab -> currentIndex = tabs.indexOf(tab) },
                        onSwipeClearClick = {},
                        backdropLayer = null,
                        backdropOriginInRoot = { Offset.Zero },
                        backdropState = BackdropLayerState(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_videos").assertIsSelected()

        // Switch ON
        liquidGlass = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_videos").assertIsSelected()

        // Move tab in Liquid Glass Mode
        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
        assertEquals(4, currentIndex)
        composeTestRule.onNodeWithTag("nav_settings").assertIsSelected()

        // Switch back OFF
        liquidGlass = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_settings").assertIsSelected()
    }

    @Test
    fun `SettingsScreen shows Liquid Glass toggle under Appearance and toggles callback`() {
        var settingsState by mutableStateOf(AppSettings())
        composeTestRule.setContent {
            UniversalFilesTheme(themeMode = ThemeMode.AMOLED) {
                SettingsScreen(
                    settings = settingsState,
                    permissions = StoragePermissionsState(),
                    stats = StorageStats(),
                    savedFolders = emptyList(),
                    thumbnailCacheBytes = 0L,
                    contentPadding = PaddingValues(0.dp),
                    onThemeChange = {},
                    onAccentChange = {},
                    onGlassIntensityChange = {},
                    onLiquidGlassChange = { enabled ->
                        settingsState = settingsState.copy(liquidGlassEnabled = enabled)
                    },
                    onCardDensityChange = {},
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
        composeTestRule.onNodeWithText("Liquid Glass").assertIsDisplayed()
        composeTestRule.onNodeWithText("Enable interactive magnification and liquid refraction effects.")
            .assertIsDisplayed()
        assertFalse(settingsState.liquidGlassEnabled)

        composeTestRule.onNodeWithTag("liquid_glass_toggle").performClick()
        composeTestRule.waitForIdle()
        assertTrue(settingsState.liquidGlassEnabled)

        composeTestRule.onNodeWithTag("liquid_glass_toggle").performClick()
        composeTestRule.waitForIdle()
        assertFalse(settingsState.liquidGlassEnabled)
    }

    @Test
    fun `BackdropLayerState increments readyVersion only on isReady edge transitions`() {
        val state = BackdropLayerState()
        assertEquals(0, state.readyVersion)
        assertFalse(state.isReady)

        // Repeated false writes must not bump readyVersion
        state.isReady = false
        assertEquals(0, state.readyVersion)

        // false -> true bumps once
        state.isReady = true
        assertEquals(1, state.readyVersion)

        // Repeated true writes must not bump readyVersion (prevents frame loops)
        state.isReady = true
        assertEquals(1, state.readyVersion)

        // true -> false (e.g., ON_STOP) bumps once
        state.reset()
        assertFalse(state.isReady)
        assertEquals(2, state.readyVersion)

        // Resuming back to true bumps once
        state.isReady = true
        assertEquals(3, state.readyVersion)
    }

    @Test
    fun `PreferencesManager restores persisted Liquid Glass state in a fresh instance`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<UniversalFilesApp>()
        val firstSession = PreferencesManager(context)
        firstSession.setLiquidGlassEnabled(true)

        val restartedSession = PreferencesManager(context)
        assertTrue(restartedSession.settingsFlow.first().liquidGlassEnabled)

        restartedSession.setLiquidGlassEnabled(false)
        val afterDisableRestart = PreferencesManager(context)
        assertFalse(afterDisableRestart.settingsFlow.first().liquidGlassEnabled)
    }
}

