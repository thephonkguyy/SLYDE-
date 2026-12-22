package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import com.example.model.ThemeMode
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class FloatingCapsuleNavigationRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val tabs = BottomNavTab.entries

    private fun mountCapsule(
        initialIndex: Int,
        containerWidthDp: Int = 412,
        animationsEnabled: Boolean = false,
        liquidGlassEnabled: Boolean = true,
        onClearClicked: () -> Unit = {}
    ): Pair<() -> Int, (Int) -> Unit> {
        var currentIndex by mutableIntStateOf(initialIndex)
        composeTestRule.setContent {
            UniversalFilesTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.width(containerWidthDp.dp)) {
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = currentIndex,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = animationsEnabled,
                        liquidGlassEnabled = liquidGlassEnabled,
                        onTabSelected = { tab ->
                            currentIndex = tabs.indexOf(tab)
                        },
                        onSwipeClearClick = onClearClicked,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        return { currentIndex } to { next -> currentIndex = next }
    }

    private fun tabCenterInCapsule(tab: BottomNavTab): Offset {
        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .fetchSemanticsNode().boundsInRoot
        val tabBounds = composeTestRule.onNodeWithTag("nav_${tab.route}")
            .fetchSemanticsNode().boundsInRoot
        return Offset(
            x = tabBounds.center.x - capsuleBounds.left,
            y = tabBounds.center.y - capsuleBounds.top
        )
    }

    private fun indicatorCenterXInRoot(): Float {
        return composeTestRule.onNodeWithTag("nav_selection_indicator")
            .fetchSemanticsNode().boundsInRoot.center.x
    }

    private fun indicatorLeftInRoot(): Float {
        return composeTestRule.onNodeWithTag("nav_selection_indicator")
            .fetchSemanticsNode().boundsInRoot.left
    }

    @Test
    fun `touching disc and moving slowly follows finger continuously without lag or jumping`() {
        val (getIndex, _) = mountCapsule(initialIndex = 0)
        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .fetchSemanticsNode().boundsInRoot
        val startIndicatorCenter = indicatorCenterXInRoot()
        val homeCenter = tabCenterInCapsule(BottomNavTab.HOME)

        val deltaStep1 = 12f
        val deltaStep2 = 16f

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(homeCenter)
            moveBy(Offset(deltaStep1, 0f))
        }
        composeTestRule.waitForIdle()
        val afterStep1 = indicatorCenterXInRoot()
        assertEquals(startIndicatorCenter + deltaStep1, afterStep1, 2.0f)
        // Must NOT commit NavHost navigation mid-drag
        assertEquals(0, getIndex())

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            moveBy(Offset(deltaStep2, 0f))
        }
        composeTestRule.waitForIdle()
        val afterStep2 = indicatorCenterXInRoot()
        assertEquals(startIndicatorCenter + deltaStep1 + deltaStep2, afterStep2, 2.0f)
        assertTrue(afterStep2 > afterStep1)
        assertTrue(afterStep2 < capsuleBounds.right)

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            up()
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `dragging from HOME to VIDEOS passes continuously through IMAGES and highlights live`() {
        val (getIndex, _) = mountCapsule(initialIndex = 0)
        val homeCenter = tabCenterInCapsule(BottomNavTab.HOME)
        val imagesCenter = tabCenterInCapsule(BottomNavTab.IMAGES)
        val videosCenter = tabCenterInCapsule(BottomNavTab.VIDEOS)

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(homeCenter)
            moveTo(imagesCenter)
        }
        composeTestRule.waitForIdle()
        // Live selection updates to IMAGES while still dragging
        composeTestRule.onNodeWithTag("nav_images").assertIsSelected()
        assertEquals(0, getIndex())

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            moveTo(videosCenter)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_videos").assertIsSelected()
        assertEquals(0, getIndex())

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(2, getIndex())
    }

    @Test
    fun `dragging from HOME to SETTINGS traverses all 5 intermediate destinations in one gesture`() {
        val (getIndex, _) = mountCapsule(initialIndex = 0)
        val centers = tabs.map { tabCenterInCapsule(it) }

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(centers[0])
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_home").assertIsSelected()

        val expectedTags = listOf("nav_home", "nav_images", "nav_videos", "nav_files", "nav_settings")
        var previousIndicatorLeft = indicatorLeftInRoot()

        for (step in 1 until tabs.size) {
            composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
                moveTo(centers[step])
            }
            composeTestRule.waitForIdle()
            val currentLeft = indicatorLeftInRoot()
            assertTrue("Indicator should advance monotonically at step $step", currentLeft > previousIndicatorLeft)
            previousIndicatorLeft = currentLeft
            composeTestRule.onNodeWithTag(expectedTags[step]).assertIsSelected()
        }

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(4, getIndex())
    }

    @Test
    fun `dragging in opposite direction from SETTINGS to HOME traverses all tabs smoothly`() {
        val (getIndex, _) = mountCapsule(initialIndex = 4)
        val centers = tabs.map { tabCenterInCapsule(it) }
        val expectedTags = listOf("nav_home", "nav_images", "nav_videos", "nav_files", "nav_settings")

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(centers[4])
        }
        composeTestRule.waitForIdle()

        var previousIndicatorLeft = indicatorLeftInRoot()
        for (step in 3 downTo 0) {
            composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
                moveTo(centers[step])
            }
            composeTestRule.waitForIdle()
            val currentLeft = indicatorLeftInRoot()
            assertTrue("Indicator should move left at step $step", currentLeft < previousIndicatorLeft)
            previousIndicatorLeft = currentLeft
            composeTestRule.onNodeWithTag(expectedTags[step]).assertIsSelected()
        }

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(0, getIndex())
    }

    @Test
    fun `releasing between two icons snaps to the nearest icon`() {
        val (getIndex, _) = mountCapsule(initialIndex = 1, animationsEnabled = true)
        val imagesCenter = tabCenterInCapsule(BottomNavTab.IMAGES)
        val videosCenter = tabCenterInCapsule(BottomNavTab.VIDEOS)
        val span = videosCenter.x - imagesCenter.x

        // Release at 35% toward VIDEOS -> snaps back to IMAGES (1)
        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(imagesCenter)
            moveTo(Offset(imagesCenter.x + span * 0.35f, imagesCenter.y))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(1, getIndex())

        // Release at 65% toward VIDEOS -> snaps forward to VIDEOS (2)
        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(imagesCenter)
            moveTo(Offset(imagesCenter.x + span * 0.65f, imagesCenter.y))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(2, getIndex())
    }

    @Test
    fun `grabbing edge of selection disc drags smoothly without requiring exact center`() {
        val (getIndex, _) = mountCapsule(initialIndex = 0)
        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .fetchSemanticsNode().boundsInRoot
        val indBounds = composeTestRule.onNodeWithTag("nav_selection_indicator")
            .fetchSemanticsNode().boundsInRoot
        val videosCenter = tabCenterInCapsule(BottomNavTab.VIDEOS)

        // Grab near the right inner edge of the disc rather than center
        val edgeStart = Offset(
            x = (indBounds.right - capsuleBounds.left) - 4f,
            y = indBounds.center.y - capsuleBounds.top
        )
        val deltaToVideos = videosCenter.x - tabCenterInCapsule(BottomNavTab.HOME).x

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(edgeStart)
            moveBy(Offset(deltaToVideos, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(2, getIndex())
    }

    @Test
    fun `compact 320dp capsule supports direct dragging across tabs`() {
        val (getIndex, _) = mountCapsule(initialIndex = 0, containerWidthDp = 320)
        val homeCenter = tabCenterInCapsule(BottomNavTab.HOME)
        val filesCenter = tabCenterInCapsule(BottomNavTab.FILES)

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(homeCenter)
            moveTo(filesCenter)
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(3, getIndex())
    }

    @Test
    fun `vertical swipe on disc yields cleanly and stays on current tab`() {
        val (getIndex, _) = mountCapsule(initialIndex = 2)
        val videosCenter = tabCenterInCapsule(BottomNavTab.VIDEOS)
        val density = composeTestRule.density
        val dy = with(density) { -60.dp.toPx() }

        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(videosCenter)
            moveBy(Offset(2f, dy))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(2, getIndex())
    }

    @Test
    fun `normal icon taps continue working across all five tabs`() {
        val (getIndex, _) = mountCapsule(initialIndex = 0)
        val order = listOf(4, 1, 3, 0, 2)
        for (targetIdx in order) {
            composeTestRule.onNodeWithTag("nav_${tabs[targetIdx].route}").performTouchInput {
                down(center)
                up()
            }
            composeTestRule.waitForIdle()
            assertEquals(targetIdx, getIndex())
        }
    }

    @Test
    fun `swipe clear button triggers independently`() {
        var clearClicks = 0
        val (getIndex, _) = mountCapsule(initialIndex = 2, onClearClicked = { clearClicks++ })
        composeTestRule.onNodeWithTag("nav_swipe_clear_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, clearClicks)
        assertEquals(2, getIndex())
    }

    @Test
    fun `liquid glass capsule with live backdrop preserves layout dimensions and touch targets`() {
        composeTestRule.setContent {
            val backdropLayer = rememberGraphicsLayer()
            UniversalFilesTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.width(412.dp).height(200.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF2B5876))
                            .drawWithContent {
                                backdropLayer.record { this@drawWithContent.drawContent() }
                                drawLayer(backdropLayer)
                            }
                    )
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = 1,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = {},
                        onSwipeClearClick = {},
                        backdropLayer = backdropLayer,
                        backdropOriginInRoot = { Offset.Zero },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val density = composeTestRule.density
        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .fetchSemanticsNode().boundsInRoot
        val swipeBounds = composeTestRule.onNodeWithTag("nav_swipe_clear_button")
            .fetchSemanticsNode().boundsInRoot

        val capsuleHeightDp = with(density) { capsuleBounds.height.toDp().value }
        val swipeSizeDp = with(density) { swipeBounds.height.toDp().value }
        assertEquals(56f, capsuleHeightDp, 1.0f)
        assertEquals(54f, swipeSizeDp, 1.0f)
        assertTrue(with(density) { swipeBounds.width.toDp().value } >= 48f)

        tabs.forEach { tab ->
            val bounds = composeTestRule.onNodeWithTag("nav_${tab.route}")
                .fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Tab ${tab.route} width must be >= 48dp",
                with(density) { bounds.width.toDp().value } >= 48f
            )
            assertTrue(
                "Tab ${tab.route} height must be >= 48dp",
                with(density) { bounds.height.toDp().value } >= 48f
            )
        }
    }

    @Test
    fun `animated tab transition settles smoothly with controlled elastic damping`() {
        val (_, setIndex) = mountCapsule(initialIndex = 0, animationsEnabled = true)
        val startX = indicatorCenterXInRoot()

        // Measure final settled target at FILES (index 3)
        setIndex(3)
        composeTestRule.waitForIdle()
        val finalTargetX = indicatorCenterXInRoot()
        assertTrue("Target X must move right from HOME to FILES", finalTargetX > startX)

        // Return to HOME and settle
        setIndex(0)
        composeTestRule.waitForIdle()
        val resetStartX = indicatorCenterXInRoot()

        // Step frame-by-frame from HOME -> FILES to verify controlled damping (no excessive bounce)
        composeTestRule.mainClock.autoAdvance = false
        setIndex(3)
        composeTestRule.mainClock.advanceTimeByFrame()
        var previousX = resetStartX
        var maxOvershoot = 0f
        repeat(45) {
            composeTestRule.mainClock.advanceTimeBy(16L)
            composeTestRule.waitForIdle()
            val currentX = indicatorCenterXInRoot()
            val overshoot = (currentX - finalTargetX).coerceAtLeast(0f)
            if (overshoot > maxOvershoot) maxOvershoot = overshoot
            assertTrue(
                "Indicator bounced backward excessively from $previousX to $currentX",
                currentX >= previousX - 2.5f
            )
            previousX = currentX
        }
        assertTrue("Indicator overshoot ($maxOvershoot px) exceeded subtle controlled damping", maxOvershoot <= 4.0f)
        assertEquals(finalTargetX, previousX, 1.5f)
        composeTestRule.mainClock.autoAdvance = true
    }
}

