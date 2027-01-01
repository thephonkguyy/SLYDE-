package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.example.data.system.DisplayRefreshRateHelper
import com.example.model.MotionPerformanceMode
import com.example.model.ThemeMode
import com.example.ui.components.CompressedAnchorHit
import com.example.ui.components.FloatingCapsuleNavigationBar
import com.example.ui.components.LIQUID_MORPH_GLASS_SHADER
import com.example.ui.components.LiquidMorphConfig
import com.example.ui.components.LiquidMorphController
import com.example.ui.components.LiquidMorphFrameMetrics
import com.example.ui.components.LiquidMorphMath
import com.example.ui.components.LiquidMorphPathCache
import com.example.ui.components.LiquidMorphRowGeometry
import com.example.ui.components.LiquidMorphScrollTracker
import com.example.ui.components.rememberLiquidMorphController
import com.example.ui.navigation.BottomNavTab
import com.example.ui.theme.UniversalFilesTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class LiquidMorphNavigationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val tabs = BottomNavTab.entries

    private fun standardGeometry412dp(): LiquidMorphRowGeometry {
        // 412dp - 28dp outer padding = 384dp row; 54dp swipe + 10dp gap = 320dp capsule
        val capW = 320f * 2f
        val capH = 56f * 2f
        val pad = 3f * 2f
        val slotW = (capW - pad * 2f) / 5f
        val centers = List(5) { idx -> pad + (idx + 0.5f) * slotW }
        return LiquidMorphRowGeometry(
            rowWidthPx = 384f * 2f,
            capsuleLeftPx = 0f,
            capsuleRightPx = capW,
            capsuleHeightPx = capH,
            swipeCenterX = capW + 20f + 54f,
            swipeRadiusPx = 54f,
            tabCentersInRowPx = centers
        )
    }

    @Test
    fun `home stays stationary and both groups animate with exact mathematical symmetry`() {
        val geom = standardGeometry412dp()
        val arcPx = 6.4f
        val frames = listOf(0.0f, 0.15f, 0.25f, 0.40f, 0.50f, 0.65f, 0.75f, 0.90f, 1.0f)

        for (p in frames) {
            val home = LiquidMorphMath.computeTabTransform(0, p, geom, arcPx)
            val gallery = LiquidMorphMath.computeTabTransform(1, p, geom, arcPx)
            val player = LiquidMorphMath.computeTabTransform(2, p, geom, arcPx)
            val explorer = LiquidMorphMath.computeTabTransform(3, p, geom, arcPx)
            val settings = LiquidMorphMath.computeTabTransform(4, p, geom, arcPx)

            // Home stays vertically centered and fully opaque throughout; glides cleanly onto leftAnchorCenterX
            assertEquals("Home dy at p=$p", 0f, home.translationY, 0.001f)
            assertEquals("Home alpha at p=$p", 1f, home.alpha, 0.001f)
            if (p == 0f) {
                assertEquals("Home dx at p=0", 0f, home.translationX, 0.001f)
            }

            // Exact pair symmetry (Gallery <-> Settings, Player <-> Explorer)
            assertEquals("Near travel symmetry at p=$p", gallery.travelFraction, settings.travelFraction, 0.0001f)
            assertEquals("Far travel symmetry at p=$p", player.travelFraction, explorer.travelFraction, 0.0001f)
            assertEquals("Near scale symmetry at p=$p", gallery.scale, settings.scale, 0.0001f)
            assertEquals("Far scale symmetry at p=$p", player.scale, explorer.scale, 0.0001f)
            assertEquals("Near alpha symmetry at p=$p", gallery.alpha, settings.alpha, 0.0001f)
            assertEquals("Far alpha symmetry at p=$p", player.alpha, explorer.alpha, 0.0001f)
            assertEquals("Near arc dy symmetry at p=$p", gallery.translationY, settings.translationY, 0.0001f)
            assertEquals("Far arc dy symmetry at p=$p", player.translationY, explorer.translationY, 0.0001f)

            if (p in 0.1f..0.9f) {
                // Gallery & Player flow LEFT toward Home
                assertTrue("Gallery must move left at p=$p", gallery.translationX < 0f)
                assertTrue("Player must move left at p=$p", player.translationX < 0f)
                // Explorer & Settings flow RIGHT toward separate Swipe button
                assertTrue("Explorer must move right at p=$p", explorer.translationX > 0f)
                assertTrue("Settings must move right at p=$p", settings.translationX > 0f)
            }
            if (p in 0.15f..0.60f) {
                // Smooth curved trajectories (non-zero vertical arc mid-flight)
                assertTrue("Gallery curved arc at p=$p", abs(gallery.translationY) > 0.1f)
                assertTrue("Settings curved arc at p=$p", abs(settings.translationY) > 0.1f)
            }
        }

        // At p = 1.0 Home is dead-center inside its circular anchor and all four traveling buttons are absorbed
        val finalHome = LiquidMorphMath.computeTabTransform(0, 1f, geom, arcPx)
        val finalGallery = LiquidMorphMath.computeTabTransform(1, 1f, geom, arcPx)
        val finalPlayer = LiquidMorphMath.computeTabTransform(2, 1f, geom, arcPx)
        val finalExplorer = LiquidMorphMath.computeTabTransform(3, 1f, geom, arcPx)
        val finalSettings = LiquidMorphMath.computeTabTransform(4, 1f, geom, arcPx)

        assertEquals(geom.leftAnchorCenterX, geom.tabCentersInRowPx[0] + finalHome.translationX, 0.5f)
        assertEquals(0f, finalGallery.alpha, 0.001f)
        assertEquals(0f, finalPlayer.alpha, 0.001f)
        assertEquals(0f, finalExplorer.alpha, 0.001f)
        assertEquals(0f, finalSettings.alpha, 0.001f)
        assertEquals(geom.leftAnchorCenterX, geom.tabCentersInRowPx[1] + finalGallery.translationX, 0.5f)
        assertEquals(geom.leftAnchorCenterX, geom.tabCentersInRowPx[2] + finalPlayer.translationX, 0.5f)
        assertEquals(geom.rightAnchorCenterX, geom.tabCentersInRowPx[3] + finalExplorer.translationX, 0.5f)
        assertEquals(geom.rightAnchorCenterX, geom.tabCentersInRowPx[4] + finalSettings.translationX, 0.5f)
    }

    @Test
    fun `water droplet SDF merges seamlessly pinches symmetrically and settles to two separated droplets`() {
        val geom = standardGeometry412dp()
        val cy = geom.centerY
        val density = 2f
        val path = Path()
        val samples = FloatArray(129)

        // Frame p = 0.0: single continuous capsule + separate Swipe circle
        val c0 = LiquidMorphMath.computeContourState(0f, geom, density)
        assertTrue("Main capsule center must be solid at p=0", LiquidMorphMath.evaluateContourSdf(geom.capsuleRightPx * 0.5f, cy, cy, c0) < 0f)
        assertTrue("Gap between capsule and Swipe must be open at p=0", LiquidMorphMath.evaluateContourSdf(geom.capsuleRightPx + 10f, cy, cy, c0) > 0f)
        assertTrue("Swipe button must be solid at p=0", LiquidMorphMath.evaluateContourSdf(geom.rightAnchorCenterX, cy, cy, c0) < 0f)

        // Exact mirror-symmetric outer margins and merge blend radii across mid-morph frames
        listOf(0.15f, 0.25f, 0.40f, 0.50f, 0.65f, 0.80f, 0.90f, 1.0f).forEach { p ->
            val st = LiquidMorphMath.computeContourState(p, geom, density)
            assertEquals("Left/right merge k symmetry at p=$p", st.kLeftMergePx, st.kRightBridgePx, 0.001f)
        }

        // Frame p = 0.25: right bridge neck opens toward Swipe, center neck starts pinching
        val c25 = LiquidMorphMath.computeContourState(0.25f, geom, density)
        assertTrue("Center blend radius active at p=0.25", c25.kCenterNeckPx > 0f)
        assertTrue("Right liquid bridge active at p=0.25", c25.kRightBridgePx > 0f)

        // Frame p = 0.50: center neck cleanly snaps open while Home & Swipe remain solid
        val c50 = LiquidMorphMath.computeContourState(0.50f, geom, density)
        assertTrue("Center gap must be separated at p=0.50", LiquidMorphMath.evaluateContourSdf(geom.capsuleRightPx * 0.5f, cy, cy, c50) > 0f)
        assertTrue("Home droplet solid at p=0.50", LiquidMorphMath.evaluateContourSdf(geom.leftAnchorCenterX, cy, cy, c50) < 0f)
        assertTrue("Swipe droplet solid at p=0.50", LiquidMorphMath.evaluateContourSdf(geom.rightAnchorCenterX, cy, cy, c50) < 0f)

        // Frame p = 1.00: EXACT two identical, mirror-aligned circular droplets (Home left, Swipe right)
        val c100 = LiquidMorphMath.computeContourState(1.0f, geom, density)
        assertTrue("Home droplet solid at p=1", LiquidMorphMath.evaluateContourSdf(geom.leftAnchorCenterX, cy, cy, c100) < 0f)
        assertTrue("Swipe droplet solid at p=1", LiquidMorphMath.evaluateContourSdf(geom.rightAnchorCenterX, cy, cy, c100) < 0f)
        assertTrue("Empty middle must be open at p=1", LiquidMorphMath.evaluateContourSdf(geom.rowWidthPx * 0.5f, cy, cy, c100) > 0f)
        assertEquals(0f, c100.kCenterNeckPx, 0.001f)
        assertEquals(0f, c100.kLeftMergePx, 0.001f)
        assertEquals(0f, c100.kRightBridgePx, 0.001f)
        assertEquals(0f, c100.leftLobeRadius, 0.001f)
        assertEquals("Home & Swipe radii must match exactly at p=1", c100.leftCapsuleRadius, c100.rightAnchorRadius, 0.01f)
        assertEquals("Home circle min==max at p=1", c100.leftCapsuleMinX, c100.leftCapsuleMaxX, 0.01f)
        assertEquals("Swipe circle min==max at p=1", c100.rightCapsuleMinX, c100.rightCapsuleMaxX, 0.01f)
        val leftOuterMargin = c100.leftCapsuleMinX - c100.leftCapsuleRadius
        val rightOuterMargin = geom.rowWidthPx - (c100.rightAnchorCenterX + c100.rightAnchorRadius)
        assertEquals("Left & right screen-edge margins must be mirror-identical", leftOuterMargin, rightOuterMargin, 0.5f)

        // Reusable zero-allocation contour path builds valid non-empty geometry across all keyframes
        listOf(0f, 0.25f, 0.50f, 0.75f, 1.0f).forEach { p ->
            val st = LiquidMorphMath.computeContourState(p, geom, density)
            LiquidMorphMath.buildLiquidContourPath(path, st, geom.rowWidthPx, geom.capsuleHeightPx, samples)
            val bounds = path.getBounds()
            assertTrue("Contour path non-empty at p=$p", bounds.width > 50f && bounds.height > 20f)
        }

        // At p = 1.0 height must equal exact diameter of both matching circular anchors
        val finalBounds = path.getBounds()
        assertEquals("Settled contour height matches exact anchor diameter", c100.leftCapsuleRadius * 2f, finalBounds.height, 0.5f)
    }

    @Test
    fun `AGSL liquid morph shader declares required SDF uniforms and premultiplied alpha output`() {
        assertTrue(LIQUID_MORPH_GLASS_SHADER.contains("uniform float4 leftCapsule;"))
        assertTrue(LIQUID_MORPH_GLASS_SHADER.contains("uniform float2 leftLobe;"))
        assertTrue(LIQUID_MORPH_GLASS_SHADER.contains("uniform float4 rightCapsule;"))
        assertTrue(LIQUID_MORPH_GLASS_SHADER.contains("uniform float2 rightAnchor;"))
        assertTrue(LIQUID_MORPH_GLASS_SHADER.contains("uniform float3 blendK;"))
        assertTrue(LIQUID_MORPH_GLASS_SHADER.contains("float smin("))
        assertTrue(LIQUID_MORPH_GLASS_SHADER.contains("half4(half3(rgb * aa), half(aa))"))
    }

    @Test
    fun `scroll tracker rejects tiny jitters collapses on downward scroll and restores on upward scroll`() {
        val tracker = LiquidMorphScrollTracker(LiquidMorphConfig())

        // Tiny accidental downward jitter (< 22px) -> ignored
        assertEquals(
            LiquidMorphScrollTracker.ScrollAction.None,
            tracker.onVerticalScrollConsumed(-8f, NestedScrollSource.UserInput)
        )
        assertEquals(
            LiquidMorphScrollTracker.ScrollAction.None,
            tracker.onVerticalScrollConsumed(-10f, NestedScrollSource.UserInput)
        )
        assertFalse(tracker.isCollapsedRequested)

        // Continuing downward past threshold -> collapse
        val collapseAction = tracker.onVerticalScrollConsumed(-12f, NestedScrollSource.UserInput)
        assertTrue(collapseAction is LiquidMorphScrollTracker.ScrollAction.Collapse)
        assertTrue(tracker.isCollapsedRequested)

        // Tiny upward jitter (< 14px) -> ignored
        assertEquals(
            LiquidMorphScrollTracker.ScrollAction.None,
            tracker.onVerticalScrollConsumed(6f, NestedScrollSource.UserInput)
        )

        // Meaningful upward scroll -> expand immediately
        assertEquals(
            LiquidMorphScrollTracker.ScrollAction.Expand,
            tracker.onVerticalScrollConsumed(18f, NestedScrollSource.UserInput)
        )
        assertFalse(tracker.isCollapsedRequested)

        // Downward fling velocity triggers collapse; upward fling velocity triggers expand
        assertTrue(tracker.onVerticalFlingVelocity(-400f) is LiquidMorphScrollTracker.ScrollAction.Collapse)
        assertEquals(LiquidMorphScrollTracker.ScrollAction.Expand, tracker.onVerticalFlingVelocity(300f))
    }

    @Test
    fun `compressed hit test accepts only Home and Swipe and passes empty middle touches through`() {
        val geom = standardGeometry412dp()
        assertEquals(
            CompressedAnchorHit.HOME,
            LiquidMorphMath.hitTestCompressedAnchor(geom.leftAnchorCenterX, geom.centerY, geom, 12f)
        )
        assertEquals(
            CompressedAnchorHit.SWIPE,
            LiquidMorphMath.hitTestCompressedAnchor(geom.rightAnchorCenterX, geom.centerY, geom, 12f)
        )
        assertEquals(
            CompressedAnchorHit.NONE,
            LiquidMorphMath.hitTestCompressedAnchor(geom.rowWidthPx * 0.5f, geom.centerY, geom, 12f)
        )
    }

    @Test
    fun `compressed state keeps Home and Swipe interactive and blocks invisible absorbed tabs`() {
        var selectedIdx by mutableIntStateOf(2) // Start on Player
        var swipeClicks = 0
        lateinit var controller: LiquidMorphController

        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            controller = rememberLiquidMorphController(enabled = true, animationsEnabled = true)
            UniversalFilesTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.width(412.dp)) {
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = selectedIdx,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = { tab -> selectedIdx = tabs.indexOf(tab) },
                        onSwipeClearClick = { swipeClicks++ },
                        morphController = controller,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Snap into fully compressed state (p = 1.0)
        runBlocking { controller.snapProgressForTest(1f) }
        composeTestRule.waitForIdle()
        assertTrue(controller.isMorphing)
        assertTrue(controller.isCompressedInteractive)

        // Attempt to tap in the middle where Player/Explorer used to sit -> must NOT change selection
        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .fetchSemanticsNode().boundsInRoot
        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(Offset(capsuleBounds.width * 0.55f, capsuleBounds.height * 0.5f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(2, selectedIdx)

        // Tap Swipe Cleaner stationary right droplet -> MUST fire
        composeTestRule.onNodeWithTag("nav_swipe_clear_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, swipeClicks)

        // Reset back to compressed, then tap stationary Home droplet -> MUST navigate to Home
        runBlocking { controller.snapProgressForTest(1f) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(Offset(28f, capsuleBounds.height * 0.5f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(0, selectedIdx)
    }

    @Test
    fun `live LazyColumn scroll collapses navigation and idle pause restores smoothly in both glass modes`() {
        var liquidGlass by mutableStateOf(true)
        lateinit var controller: LiquidMorphController

        composeTestRule.setContent {
            controller = rememberLiquidMorphController(
                enabled = true,
                animationsEnabled = true,
                config = LiquidMorphConfig(idleRestoreDelayMs = 300L, dragPauseSafetyDelayMs = 380L)
            )
            UniversalFilesTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.width(412.dp).height(720.dp)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .nestedScroll(controller.nestedScrollConnection)
                                .testTag("test_scroll_list")
                        ) {
                            items(80) { idx ->
                                Box(modifier = Modifier.fillMaxWidth().height(64.dp)) {
                                    Text("Row $idx")
                                }
                            }
                        }
                        FloatingCapsuleNavigationBar(
                            tabs = tabs,
                            selectedIndex = 0,
                            hapticFeedbackEnabled = false,
                            animationsEnabled = true,
                            liquidGlassEnabled = liquidGlass,
                            onTabSelected = {},
                            onSwipeClearClick = {},
                            morphController = controller,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(0f, controller.progress, 0.01f)

        // Downward scroll (finger swipes up) triggers collapse
        composeTestRule.onNodeWithTag("test_scroll_list").performTouchInput { swipeUp() }
        composeTestRule.mainClock.advanceTimeBy(120L)
        composeTestRule.waitForIdle()
        assertTrue("Expected morph progress > 0 after downward scroll, was ${controller.progress}", controller.progress > 0.05f)

        // Wait past idle restore delay -> must automatically reconstruct back to 0f (never stuck!)
        composeTestRule.mainClock.advanceTimeBy(1400L)
        composeTestRule.waitForIdle()
        assertEquals("Expected auto-restore to 0f after idle", 0f, controller.progress, 0.02f)

        // Repeat with Liquid Glass OFF (Normal Mode)
        liquidGlass = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("test_scroll_list").performTouchInput { swipeUp() }
        composeTestRule.mainClock.advanceTimeBy(120L)
        composeTestRule.waitForIdle()
        assertTrue("Expected morph progress > 0 in Normal Mode, was ${controller.progress}", controller.progress > 0.05f)

        // Immediate upward scroll restores back to 0f
        composeTestRule.onNodeWithTag("test_scroll_list").performTouchInput { swipeDown() }
        composeTestRule.mainClock.advanceTimeBy(800L)
        composeTestRule.waitForIdle()
        assertEquals(0f, controller.progress, 0.02f)
    }

    @Test
    fun `mid-flight collapse interruption reverses cleanly without jumping`() {
        lateinit var controller: LiquidMorphController
        composeTestRule.setContent {
            controller = rememberLiquidMorphController(enabled = true, animationsEnabled = true)
            UniversalFilesTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.width(412.dp)) {
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = 0,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = {},
                        onSwipeClearClick = {},
                        morphController = controller,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Snap halfway (0.52f) then reverse expansion smoothly
        runBlocking { controller.snapProgressForTest(0.52f) }
        composeTestRule.mainClock.autoAdvance = false
        controller.animateToExpanded()
        composeTestRule.mainClock.advanceTimeByFrame()
        var prev = controller.progress
        repeat(35) {
            composeTestRule.mainClock.advanceTimeBy(16L)
            composeTestRule.waitForIdle()
            val cur = controller.progress
            assertTrue("Expansion must decrease monotonically ($prev -> $cur)", cur <= prev + 0.01f)
            prev = cur
        }
        assertEquals(0f, prev, 0.02f)
        composeTestRule.mainClock.autoAdvance = true
    }

    @Test
    fun `frame metrics measure 60Hz 90Hz and 120Hz pacing accurately and catch dropped frames`() {
        val rates = listOf(60f, 90f, 120f)
        for (hz in rates) {
            val metrics = LiquidMorphFrameMetrics(capacity = 120)
            metrics.setTargetRefreshRate(hz)
            val stepNs = (1_000_000_000.0 / hz).toLong()
            var ts = 1_000_000_000L
            metrics.beginSession()
            repeat(40) {
                metrics.recordFrameNanos(ts)
                ts += stepNs
            }
            val clean = metrics.snapshot()
            assertEquals("Clean $hz Hz FPS", hz, clean.averageFps, 2.0f)
            assertEquals("Clean $hz Hz dropped frames", 0, clean.droppedFrames)
            assertEquals("Clean $hz Hz jank %", 0f, clean.jankPercentage, 0.01f)
            assertEquals(DisplayRefreshRateHelper.frameBudgetMs(hz), clean.targetFrameBudgetMs, 0.05f)

            // Inject 2 slow frames exceeding 1.35x frame budget
            metrics.recordFrameNanos(ts + (stepNs * 2.2).toLong())
            metrics.recordFrameNanos(ts + (stepNs * 4.4).toLong())
            val spiked = metrics.snapshot()
            assertEquals("Detected 2 dropped frames at $hz Hz", 2, spiked.droppedFrames)
            assertTrue("Jank percentage > 0 after spikes at $hz Hz", spiked.jankPercentage > 0f)
        }
    }

    @Test
    fun `path cache reuses built SDF contour across multiple draw passes on same frame`() {
        val geom = standardGeometry412dp()
        val cache = LiquidMorphPathCache()
        val pass1 = cache.ensureBuilt(0.45f, geom, geom.rowWidthPx, 2f)
        val bounds1 = pass1.getBounds()
        val pass2 = cache.ensureBuilt(0.45f, geom, geom.rowWidthPx, 2f)
        val pass3 = cache.ensureBuilt(0.45f, geom, geom.rowWidthPx, 2f)
        assertTrue(pass1 === pass2)
        assertTrue(pass2 === pass3)
        assertEquals(bounds1, pass3.getBounds())
        assertTrue(bounds1.width > 50f)

        // Shader declares continuous motionEnergy uniform
        assertTrue(LIQUID_MORPH_GLASS_SHADER.contains("uniform float motionEnergy;"))
    }

    @Test
    fun `refresh rate selector honors 60Hz fallback and picks highest supported mode up to 120Hz`() {
        val only60 = listOf(1 to 60f)
        assertEquals(null, DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.HIGH_REFRESH, only60))

        val multi = listOf(1 to 60f, 2 to 90f, 3 to 120f)
        val high = DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.HIGH_REFRESH, multi)
        assertEquals(3, high?.modeId)
        assertEquals(120f, high?.refreshRateHz ?: 0f, 0.1f)

        val smooth60 = DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.SMOOTH_60, multi)
        assertEquals(1, smooth60?.modeId)
        assertEquals(60f, smooth60?.refreshRateHz ?: 0f, 0.1f)
    }

    @Test
    fun `wall clock collapse duration stays consistent across 60Hz and 120Hz frame stepping`() {
        lateinit var controller: LiquidMorphController
        composeTestRule.setContent {
            controller = rememberLiquidMorphController(enabled = true, animationsEnabled = true)
            UniversalFilesTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.width(412.dp)) {
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = 0,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = {},
                        onSwipeClearClick = {},
                        morphController = controller,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Measure progress at exactly 128ms elapsed (mid-collapse) using 60 Hz steps (16ms)
        composeTestRule.mainClock.autoAdvance = false
        controller.animateToCollapsed(speedFactor = 1f)
        composeTestRule.mainClock.advanceTimeByFrame()
        repeat(8) { composeTestRule.mainClock.advanceTimeBy(16L, ignoreFrameDuration = true) }
        val progress60Hz = controller.progress

        // Reset and measure at exact same 128ms elapsed using 120 Hz steps (8ms)
        runBlocking { controller.snapProgressForTest(0f) }
        controller.animateToCollapsed(speedFactor = 1f)
        composeTestRule.mainClock.advanceTimeByFrame()
        repeat(16) { composeTestRule.mainClock.advanceTimeBy(8L, ignoreFrameDuration = true) }
        val progress120Hz = controller.progress

        assertTrue(
            "Both refresh rates must advance smoothly mid-collapse (60Hz=$progress60Hz, 120Hz=$progress120Hz)",
            progress60Hz in 0.25f..0.95f && progress120Hz in 0.25f..0.95f
        )
        assertEquals(
            "Wall-clock progress must match across 60 Hz ($progress60Hz) and 120 Hz ($progress120Hz)",
            progress60Hz,
            progress120Hz,
            0.05f
        )
        composeTestRule.mainClock.autoAdvance = true
    }
}
