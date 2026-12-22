package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode
import com.example.ui.components.BackdropLayerState
import com.example.ui.components.FloatingCapsuleNavigationBar
import com.example.ui.navigation.BottomNavTab
import com.example.ui.theme.UniversalFilesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies FloatingCapsuleNavigationBar layout alignment, density rounding, font scaling,
 * selection disc centering, and unpositioned-frame safety across emulator and physical-device
 * display configurations (2.0x, 2.625x fractional, 3.0x compact, 4.0x flagship, large fontScale).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class DeviceRenderingCompatibilityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val tabs = BottomNavTab.entries

    private fun verifyAlignmentAndDimensions(
        containerWidthDp: Int,
        liquidGlassEnabled: Boolean,
        fontScaleOverride: Float? = null,
        expectedDensity: Float? = null
    ) {
        var selectedIdx by mutableIntStateOf(0)
        var clearClicks = 0
        val backdropState = BackdropLayerState()

        composeTestRule.setContent {
            val baseDensity = LocalDensity.current
            val effectiveDensity = if (fontScaleOverride != null) {
                Density(density = baseDensity.density, fontScale = fontScaleOverride)
            } else {
                baseDensity
            }
            val backdropLayer = rememberGraphicsLayer()

            CompositionLocalProvider(LocalDensity provides effectiveDensity) {
                UniversalFilesTheme(themeMode = ThemeMode.DARK) {
                    Box(
                        modifier = Modifier
                            .width(containerWidthDp.dp)
                            .height(220.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF1E3A5F))
                                .drawWithContent {
                                    backdropLayer.record { this@drawWithContent.drawContent() }
                                    drawLayer(backdropLayer)
                                    backdropState.isReady = true
                                }
                        )
                        FloatingCapsuleNavigationBar(
                            tabs = tabs,
                            selectedIndex = selectedIdx,
                            hapticFeedbackEnabled = false,
                            animationsEnabled = false,
                            liquidGlassEnabled = liquidGlassEnabled,
                            onTabSelected = { tab -> selectedIdx = tabs.indexOf(tab) },
                            onSwipeClearClick = { clearClicks++ },
                            backdropLayer = backdropLayer,
                            backdropOriginInRoot = { Offset.Zero },
                            backdropState = backdropState,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val density = composeTestRule.density
        if (expectedDensity != null) {
            assertEquals("Expected display density", expectedDensity, density.density, 0.01f)
        }

        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .fetchSemanticsNode().boundsInRoot
        val swipeBounds = composeTestRule.onNodeWithTag("nav_swipe_clear_button")
            .fetchSemanticsNode().boundsInRoot

        composeTestRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_swipe_clear_button").assertIsDisplayed()

        // Capsule and swipe button dimensions remain consistent in dp across all densities
        val capsuleHeightDp = with(density) { capsuleBounds.height.toDp().value }
        val swipeHeightDp = with(density) { swipeBounds.height.toDp().value }
        assertEquals("Capsule height must remain ~56dp", 56f, capsuleHeightDp, 1.0f)
        assertEquals("Swipe clear button height must remain ~54dp", 54f, swipeHeightDp, 1.0f)
        assertTrue(
            "Swipe clear button width must stay >= 48dp",
            with(density) { swipeBounds.width.toDp().value } >= 48f
        )

        // All 5 tabs stay inside capsule bounds, meet touch targets, and align indicator center within <= 2px
        tabs.forEachIndexed { idx, tab ->
            composeTestRule.onNodeWithTag("nav_${tab.route}").performClick()
            composeTestRule.waitForIdle()
            assertEquals("Tab click must select index $idx", idx, selectedIdx)

            val tabNode = composeTestRule.onNodeWithTag("nav_${tab.route}")
            tabNode.assertIsDisplayed()
            val tabBounds = tabNode.fetchSemanticsNode().boundsInRoot
            val indicatorBounds = composeTestRule.onNodeWithTag("nav_selection_indicator")
                .fetchSemanticsNode().boundsInRoot

            assertTrue(
                "Tab ${tab.route} top must not clip above capsule",
                tabBounds.top >= capsuleBounds.top - 1.5f
            )
            assertTrue(
                "Tab ${tab.route} bottom must not clip below capsule",
                tabBounds.bottom <= capsuleBounds.bottom + 1.5f
            )
            assertTrue(
                "Tab ${tab.route} width must stay >= 48dp",
                with(density) { tabBounds.width.toDp().value } >= 48f
            )
            assertTrue(
                "Tab ${tab.route} height must stay >= 48dp",
                with(density) { tabBounds.height.toDp().value } >= 48f
            )
            assertEquals(
                "Selection indicator center X must align with active tab ${tab.route} (<= 2px)",
                tabBounds.center.x,
                indicatorBounds.center.x,
                2.0f
            )
            assertTrue(
                "Indicator left must stay inside capsule",
                indicatorBounds.left >= capsuleBounds.left - 0.5f
            )
            assertTrue(
                "Indicator right must stay inside capsule",
                indicatorBounds.right <= capsuleBounds.right + 0.5f
            )
        }

        // Swipe clear button remains independently clickable
        composeTestRule.onNodeWithTag("nav_swipe_clear_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, clearClicks)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
    fun `emulator xhdpi 2x normal and liquid glass modes align accurately`() {
        verifyAlignmentAndDimensions(
            containerWidthDp = 412,
            liquidGlassEnabled = true,
            expectedDensity = 2.0f
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-420dpi")
    fun `fractional density 420dpi 2_625x liquid glass aligns without subpixel drift`() {
        verifyAlignmentAndDimensions(
            containerWidthDp = 412,
            liquidGlassEnabled = true,
            expectedDensity = 2.625f
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-420dpi")
    fun `fractional density 420dpi 2_625x normal mode aligns accurately`() {
        verifyAlignmentAndDimensions(
            containerWidthDp = 412,
            liquidGlassEnabled = false,
            expectedDensity = 2.625f
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
    fun `compact phone 360dp xxhdpi 3x liquid glass preserves targets and centering`() {
        verifyAlignmentAndDimensions(
            containerWidthDp = 360,
            liquidGlassEnabled = true,
            expectedDensity = 3.0f
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w448dp-h998dp-xxxhdpi")
    fun `flagship wide phone 448dp xxxhdpi 4x liquid glass preserves targets and centering`() {
        verifyAlignmentAndDimensions(
            containerWidthDp = 448,
            liquidGlassEnabled = true,
            expectedDensity = 4.0f
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-420dpi")
    fun `large accessibility fontScale 1_6x fits cleanly without clipping capsule tabs`() {
        verifyAlignmentAndDimensions(
            containerWidthDp = 412,
            liquidGlassEnabled = true,
            fontScaleOverride = 1.6f,
            expectedDensity = 2.625f
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-420dpi")
    fun `unspecified backdrop origin on initial frame renders safely and transitions cleanly`() {
        var selectedIdx by mutableIntStateOf(0)
        var backdropOrigin by mutableStateOf(Offset.Unspecified)
        val backdropState = BackdropLayerState()

        composeTestRule.setContent {
            val backdropLayer = rememberGraphicsLayer()
            UniversalFilesTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.width(412.dp).height(200.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF121826))
                            .drawWithContent {
                                backdropLayer.record { this@drawWithContent.drawContent() }
                                drawLayer(backdropLayer)
                                backdropState.isReady = true
                            }
                    )
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = selectedIdx,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = false,
                        liquidGlassEnabled = true,
                        onTabSelected = { tab -> selectedIdx = tabs.indexOf(tab) },
                        onSwipeClearClick = {},
                        backdropLayer = backdropLayer,
                        backdropOriginInRoot = { backdropOrigin },
                        backdropState = backdropState,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Frame 1: backdropOrigin is Offset.Unspecified — must not crash or misplace indicator
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()

        // After layout positions origin, dragging across tabs remains accurate
        backdropOrigin = Offset.Zero
        composeTestRule.waitForIdle()

        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .fetchSemanticsNode().boundsInRoot
        val homeCenter = composeTestRule.onNodeWithTag("nav_home")
            .fetchSemanticsNode().boundsInRoot.center - capsuleBounds.topLeft
        val filesCenter = composeTestRule.onNodeWithTag("nav_files")
            .fetchSemanticsNode().boundsInRoot.center - capsuleBounds.topLeft

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(homeCenter)
            moveTo(filesCenter)
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(3, selectedIdx)
    }
}
