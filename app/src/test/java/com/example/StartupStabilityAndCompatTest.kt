package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode
import com.example.ui.components.BackdropLayerState
import com.example.ui.components.FloatingCapsuleNavigationBar
import com.example.ui.navigation.BottomNavTab
import com.example.ui.theme.UniversalFilesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies startup stability, Activity lifecycle transitions, BackdropLayerState safety,
 * and Liquid Glass FloatingCapsuleNavigationBar behavior on API 33/34/36 without modifying
 * any visual design element.
 *
 * Note: Robolectric does not execute HWUI RenderThread or Skia's AGSL compiler; real-device
 * visual/runtime validation is still required separately.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class StartupStabilityAndCompatTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `MainActivity cold starts and survives pause resume stop recreate cycle`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        assertNotNull(activity)
        assertFalse(activity.isFinishing)

        // Background -> foreground -> recreate
        controller.pause().stop().restart().start().resume()
        assertFalse(activity.isFinishing)

        controller.recreate()
        assertFalse(controller.get().isFinishing)

        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
    fun `MainActivity cold starts cleanly on API 34`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h915dp-xhdpi")
    fun `MainActivity cold starts cleanly on API 33`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun `backdrop state resets safely and capsule handles unready recording and teardown states`() {
        val backdropState = BackdropLayerState()
        assertFalse(backdropState.isReady)
        assertFalse(backdropState.isRecording)

        var selectedIdx by mutableIntStateOf(0)
        var swipeClearClicks = 0
        val tabs = BottomNavTab.entries

        composeTestRule.setContent {
            val layer = rememberGraphicsLayer()
            DisposableEffect(layer) {
                onDispose { backdropState.reset() }
            }
            UniversalFilesTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.width(412.dp).height(240.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1A2538))
                            .drawWithContent {
                                val canRecord = !layer.isReleased &&
                                    !backdropState.isRecording &&
                                    size.width >= 1f &&
                                    size.height >= 1f &&
                                    drawContext.canvas.nativeCanvas.isHardwareAccelerated
                                if (canRecord) {
                                    backdropState.isRecording = true
                                    try {
                                        layer.record { this@drawWithContent.drawContent() }
                                        drawLayer(layer)
                                        backdropState.isReady = layer.size.width > 0 && layer.size.height > 0
                                    } finally {
                                        backdropState.isRecording = false
                                    }
                                } else {
                                    backdropState.isReady = false
                                    drawContent()
                                }
                            }
                    )
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = selectedIdx,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = { tab -> selectedIdx = tabs.indexOf(tab) },
                        onSwipeClearClick = { swipeClearClicks++ },
                        backdropLayer = layer,
                        backdropOriginInRoot = { Offset.Zero },
                        backdropState = backdropState,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_swipe_clear_button").assertIsDisplayed()

        // Navigate across all 5 tabs and trigger Swipe Cleaner with live backdropState wired
        tabs.forEachIndexed { idx, tab ->
            composeTestRule.onNodeWithTag("nav_${tab.route}").performClick()
            composeTestRule.waitForIdle()
            assertEquals(idx, selectedIdx)
        }

        composeTestRule.onNodeWithTag("nav_swipe_clear_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, swipeClearClicks)

        // Simulate recording/reset states and ensure no crash
        backdropState.isRecording = true
        backdropState.isReady = true
        selectedIdx = 2
        composeTestRule.waitForIdle()
        assertEquals(2, selectedIdx)

        backdropState.reset()
        assertFalse(backdropState.isReady)
        assertFalse(backdropState.isRecording)
    }

    @Test
    fun `capsule remains stable with null backdrop layer and NaN-proof origin provider`() {
        var selectedIdx by mutableIntStateOf(0)
        val tabs = BottomNavTab.entries

        composeTestRule.setContent {
            UniversalFilesTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.width(360.dp)) {
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = selectedIdx,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = { tab -> selectedIdx = tabs.indexOf(tab) },
                        onSwipeClearClick = {},
                        backdropLayer = null,
                        backdropOriginInRoot = { Offset(Float.NaN, Float.POSITIVE_INFINITY) },
                        backdropState = BackdropLayerState(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_videos").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, selectedIdx)
        assertTrue(selectedIdx in tabs.indices)
    }
}
