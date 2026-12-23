package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode
import com.example.ui.components.BackdropLayerState
import com.example.ui.components.FloatingCapsuleNavigationBar
import com.example.ui.components.LiquidGlassCapabilities
import com.example.ui.components.LiquidGlassRenderTier
import com.example.ui.navigation.BottomNavTab
import com.example.ui.theme.UniversalFilesTheme
import org.junit.After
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
 * Verifies universal Android version compatibility of SYLDE's adaptive Liquid Glass system
 * across every tier from minSdk (API 24 / Android 7.0) through API 36 (Android 16),
 * including runtime shader-failure and software-canvas fallback safety.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class LiquidGlassMultiApiCompatTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val tabs = BottomNavTab.entries

    @After
    fun tearDown() {
        LiquidGlassCapabilities.resetCachesForTests()
    }

    @Test
    fun `capability tier resolution selects optimal safe fallback across all environments`() {
        assertEquals(
            LiquidGlassRenderTier.AGSL_SHADER,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = true,
                renderEffectBlurAvailable = true,
                runtimeShaderAvailable = true
            )
        )
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = true,
                renderEffectBlurAvailable = true,
                runtimeShaderAvailable = false
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = true,
                renderEffectBlurAvailable = false,
                runtimeShaderAvailable = false
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = false,
                renderEffectBlurAvailable = true,
                runtimeShaderAvailable = true
            )
        )

        // Effective tier downgrades cleanly when runtime shader fails or backdrop is absent
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdrop = true,
                runtimeAgslFailed = true
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdrop = false,
                runtimeAgslFailed = false
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
                hasLiveBackdrop = false,
                runtimeAgslFailed = false
            )
        )

        // Simulated SDK detection checks
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.detect(sdkInt = 24, isHardwareAccelerated = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.detect(sdkInt = 30, isHardwareAccelerated = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.detect(sdkInt = 31, isHardwareAccelerated = true, blurOverride = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.detect(sdkInt = 32, isHardwareAccelerated = true, blurOverride = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.AGSL_SHADER,
            LiquidGlassCapabilities.detect(
                sdkInt = 33,
                isHardwareAccelerated = true,
                blurOverride = true,
                shaderOverride = true
            ).tier
        )
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.detect(
                sdkInt = 34,
                isHardwareAccelerated = true,
                blurOverride = true,
                shaderOverride = false
            ).tier
        )
    }

    private fun verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop: Boolean) {
        var selectedIdx by mutableIntStateOf(0)
        var clearClicks = 0
        val backdropState = BackdropLayerState()

        composeTestRule.setContent {
            val backdropLayer = if (useLiveBackdrop) rememberGraphicsLayer() else null
            UniversalFilesTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.width(412.dp).height(220.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1E3A5F))
                            .then(
                                if (backdropLayer != null) {
                                    Modifier.drawWithContent {
                                        backdropLayer.record { this@drawWithContent.drawContent() }
                                        drawLayer(backdropLayer)
                                        backdropState.isReady = true
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    )
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = selectedIdx,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = { tab -> selectedIdx = tabs.indexOf(tab) },
                        onSwipeClearClick = { clearClicks++ },
                        backdropLayer = backdropLayer,
                        backdropOriginInRoot = if (backdropLayer != null) {
                            { Offset.Zero }
                        } else {
                            null
                        },
                        backdropState = backdropState,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        val density = composeTestRule.density
        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val swipeBounds = composeTestRule.onNodeWithTag("nav_swipe_clear_button")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()

        // Identical navigation dimensions across every Android version
        assertEquals(56f, with(density) { capsuleBounds.height.toDp().value }, 1.0f)
        assertEquals(54f, with(density) { swipeBounds.height.toDp().value }, 1.0f)

        // All 5 tabs remain visible, accessible, tappable, and aligned with the moving disc
        tabs.forEachIndexed { idx, tab ->
            composeTestRule.onNodeWithTag("nav_${tab.route}")
                .assertIsDisplayed()
                .performClick()
            composeTestRule.waitForIdle()
            assertEquals(idx, selectedIdx)
            val tabBounds = composeTestRule.onNodeWithTag("nav_${tab.route}")
                .fetchSemanticsNode().boundsInRoot
            val indicatorBounds = composeTestRule.onNodeWithTag("nav_selection_indicator")
                .fetchSemanticsNode().boundsInRoot
            assertTrue(with(density) { tabBounds.width.toDp().value } >= 48f)
            assertTrue(with(density) { tabBounds.height.toDp().value } >= 48f)
            assertEquals(tabBounds.center.x, indicatorBounds.center.x, 2.0f)
        }

        // Return to HOME so the disc starts on index 0, then drag directly to FILES (index 3)
        composeTestRule.onNodeWithTag("nav_home").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, selectedIdx)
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

        composeTestRule.onNodeWithTag("nav_swipe_clear_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, clearClicks)
    }

    @Test
    @Config(sdk = [24], qualifiers = "w412dp-h915dp-xhdpi")
    fun `API 24 Android 7_0 uses CANVAS_OPTICAL fallback with zero crashes and full fidelity`() {
        assertFalse(LiquidGlassCapabilities.supportsLiveBackdropBlur(24))
        assertFalse(LiquidGlassCapabilities.supportsRuntimeShaders(24))
        assertEquals(LiquidGlassRenderTier.CANVAS_OPTICAL, LiquidGlassCapabilities.detect(24).tier)
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = false)
    }

    @Test
    @Config(sdk = [28], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `API 28 Android 9 uses CANVAS_OPTICAL fallback cleanly`() {
        assertEquals(LiquidGlassRenderTier.CANVAS_OPTICAL, LiquidGlassCapabilities.detect(28).tier)
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = false)
    }

    @Test
    @Config(sdk = [30], qualifiers = "w412dp-h915dp-420dpi")
    fun `API 30 Android 11 uses CANVAS_OPTICAL fallback cleanly`() {
        assertEquals(LiquidGlassRenderTier.CANVAS_OPTICAL, LiquidGlassCapabilities.detect(30).tier)
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = false)
    }

    @Test
    @Config(sdk = [31], qualifiers = "w412dp-h915dp-420dpi")
    fun `API 31 Android 12 renders live backdrop safely without occluding active icons`() {
        assertFalse(LiquidGlassCapabilities.supportsRuntimeShaders(31))
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }

    @Test
    @Config(sdk = [32], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `API 32 Android 12L renders live backdrop safely without occluding active icons`() {
        assertFalse(LiquidGlassCapabilities.supportsRuntimeShaders(32))
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `API 33 Android 13 renders cleanly with live backdrop and survives recreation`() {
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
        assertNotNull(controller.get())
        controller.recreate()
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
    fun `API 34 Android 14 renders cleanly with live backdrop`() {
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxxhdpi")
    fun `API 36 Android 16 renders cleanly with live backdrop`() {
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }
}
