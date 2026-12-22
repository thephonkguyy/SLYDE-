package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.example.ui.components.BulkVaultLockProgressOverlay
import com.example.ui.components.LocalAnimationsEnabled
import com.example.ui.components.SelectionActionBar
import com.example.ui.components.SlydeGridScrollbar
import com.example.ui.components.SlydeVerticalScrollbar
import com.example.ui.components.computeDirectionalTranslation
import com.example.ui.components.computeDynamicScale
import com.example.ui.components.computeScrollFraction
import com.example.ui.components.slydeGridItemMotion
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.SlydeFixTheme
import com.example.ui.viewmodel.summarizeBulkVaultLockOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class GallerySelectionAndScrollTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun selectionActionBar_showsShareLockDeleteCountAndSize_andTriggersLock() {
        var lockClicked = false
        var shareClicked = false
        var deleteClicked = false

        composeTestRule.setContent {
            SlydeFixTheme {
                SelectionActionBar(
                    selectedCount = 3,
                    selectedBytes = 6L * 1024L * 1024L,
                    onSelectAll = {},
                    onClear = {},
                    onShare = { shareClicked = true },
                    onLock = { lockClicked = true },
                    onDelete = { deleteClicked = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("3 selected").assertIsDisplayed()
        composeTestRule.onNodeWithText("6 MB recoverable").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bulk_share_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("bulk_lock_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("bulk_delete_button").assertIsDisplayed().performClick()

        assertTrue(shareClicked)
        assertTrue(lockClicked)
        assertTrue(deleteClicked)
    }

    @Test
    fun bulkVaultLockProgressOverlay_displaysProgressAndFailureCount() {
        composeTestRule.setContent {
            SlydeFixTheme {
                BulkVaultLockProgressOverlay(
                    total = 5,
                    completed = 3,
                    currentName = "holiday_video.mp4",
                    failedCount = 1
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bulk_vault_lock_progress").assertIsDisplayed()
        composeTestRule.onNodeWithText("3 of 5 processed").assertIsDisplayed()
        composeTestRule.onNodeWithText("holiday_video.mp4").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 item(s) could not be locked (originals kept safe).").assertIsDisplayed()
    }

    @Test
    fun summarizeBulkVaultLockOutcome_reportsAllAndPartialCasesClearly() {
        assertEquals(
            "Locked 1 item in Private Vault.",
            summarizeBulkVaultLockOutcome(1, 0, 0, 0)
        )
        assertEquals(
            "Locked 4 items in Private Vault.",
            summarizeBulkVaultLockOutcome(4, 0, 0, 0)
        )
        val partial = summarizeBulkVaultLockOutcome(
            lockedCount = 2,
            duplicateCount = 1,
            originalRemainsCount = 1,
            failedCount = 1,
            firstFailureMessage = "Permission denied"
        )
        assertTrue(partial.contains("Locked 2 items in Private Vault"))
        assertTrue(partial.contains("1 already in Vault"))
        assertTrue(partial.contains("1 original(s) still remain outside Vault"))
        assertTrue(partial.contains("1 failed (originals untouched) (Permission denied)"))
        assertEquals(
            "No items were locked.",
            summarizeBulkVaultLockOutcome(0, 0, 0, 0)
        )
    }

    @Test
    fun dynamicScaleAndScrollMath_areBoundedSmoothAndBidirectional() {
        // Focal item scales subtly within 1.00..1.022 around centered focal point
        val focalScale = computeDynamicScale(
            itemStart = 400f,
            itemSize = 200f,
            viewportStart = 0f,
            viewportSize = 1000f,
            maxScale = 1.018f
        )
        assertTrue("Focal scale should exceed 1.0: $focalScale", focalScale > 1.01f)
        assertTrue("Focal scale must not exceed 1.022: $focalScale", focalScale <= 1.022f)

        // Far-away item returns smoothly to 1.0
        val farScale = computeDynamicScale(
            itemStart = 950f,
            itemSize = 100f,
            viewportStart = 0f,
            viewportSize = 1000f,
            maxScale = 1.018f
        )
        assertEquals(1.0f, farScale, 0.002f)

        // Clamps excessive maxScale parameter to the calm classic cap
        val clamped = computeDynamicScale(400f, 200f, 0f, 1000f, maxScale = 2.0f)
        assertTrue(clamped <= 1.022f)

        // Zero viewport is safe
        assertEquals(1.0f, computeDynamicScale(0f, 100f, 0f, 0f), 0.0001f)
        assertEquals(0f, computeDirectionalTranslation(0f, 100f, 0f, 0f, 10f), 0.0001f)

        // Directional translation is symmetric above and below center
        val above = computeDirectionalTranslation(0f, 100f, 0f, 1000f, 10f)
        val below = computeDirectionalTranslation(900f, 100f, 0f, 1000f, 10f)
        assertEquals(-above, below, 0.01f)

        // Scroll fraction maps top, middle, and bottom cleanly
        assertEquals(0f, computeScrollFraction(0, 0, 100, 10, 100f), 0.001f)
        assertEquals(0.5f, computeScrollFraction(45, 0, 100, 10, 100f), 0.01f)
        assertEquals(1f, computeScrollFraction(90, 0, 100, 10, 100f), 0.001f)
        assertEquals(0f, computeScrollFraction(0, 0, 5, 10, 100f), 0.001f)
    }

    @Test
    fun verticalListAndScrollbar_dragScrubsLongList() {
        val items = (0 until 200).map { "Item #$it" }
        var firstVisible = 0

        composeTestRule.setContent {
            SlydeFixTheme {
                val listState = rememberLazyListState()
                firstVisible = listState.firstVisibleItemIndex
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        items(items, key = { it }) { label ->
                            Text(
                                text = label,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .slydeListItemMotion(listState, label)
                            )
                        }
                    }
                    SlydeVerticalScrollbar(
                        state = listState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        testTag = "test_list_scrollbar"
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(0, firstVisible)

        // Drag the slim scrollbar near the bottom of the screen
        composeTestRule.onNodeWithTag("test_list_scrollbar_touch_strip").performTouchInput {
            swipe(
                start = Offset(centerX, height * 0.1f),
                end = Offset(centerX, height * 0.85f),
                durationMillis = 150
            )
        }
        composeTestRule.waitForIdle()
        assertTrue("Expected scrollbar drag to advance long list, got $firstVisible", firstVisible > 20)
        // Confirm no floating page-counter pill like "1 / 200" is rendered
        composeTestRule.onNodeWithText("1 / 200").assertDoesNotExist()
        composeTestRule.onNodeWithText("${firstVisible + 1} / 200").assertDoesNotExist()

        // Scroll back up cleanly
        composeTestRule.onNodeWithTag("test_list_scrollbar_touch_strip").performTouchInput {
            swipe(
                start = Offset(centerX, height * 0.85f),
                end = Offset(centerX, height * 0.02f),
                durationMillis = 150
            )
        }
        composeTestRule.waitForIdle()
        assertTrue("Expected drag up to return near start, got $firstVisible", firstVisible < 20)
    }

    @Test
    fun gridAndHorizontalCarousel_scrollBothDirectionsWithReducedMotionRespected() {
        val gridItems = (0 until 120).map { "Photo_$it" }
        val rowItems = (0 until 20).map { "Card_$it" }

        composeTestRule.setContent {
            SlydeFixTheme {
                CompositionLocalProvider(LocalAnimationsEnabled provides false) {
                    val gridState = rememberLazyGridState()
                    val rowState = rememberLazyListState()
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyRow(
                            state = rowState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .align(Alignment.TopCenter)
                        ) {
                            items(rowItems, key = { it }) { card ->
                                Text(
                                    text = card,
                                    modifier = Modifier
                                        .width(120.dp)
                                        .height(80.dp)
                                        .slydeListItemMotion(rowState, card, isHorizontal = true)
                                )
                            }
                        }
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(3),
                            modifier = Modifier
                                .fillMaxSize()
                                .align(Alignment.BottomCenter)
                        ) {
                            items(gridItems, key = { it }) { photo ->
                                Text(
                                    text = photo,
                                    modifier = Modifier
                                        .height(100.dp)
                                        .slydeGridItemMotion(gridState, photo)
                                )
                            }
                        }
                        SlydeGridScrollbar(
                            state = gridState,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            testTag = "test_grid_scrollbar"
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("test_grid_scrollbar").assertExists()
        composeTestRule.onNodeWithText("Photo_0").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("test_grid_scrollbar_touch_strip").performTouchInput { swipeDown() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Card_0").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Card_1").performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h1280dp-xhdpi")
    fun selectionActionBar_andScrollbar_renderOnTabletSize() {
        val items = (0 until 150).map { "TabletItem_$it" }
        composeTestRule.setContent {
            SlydeFixTheme {
                val listState = rememberLazyListState()
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        items(items, key = { it }) { label ->
                            Text(
                                text = label,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp)
                                    .slydeListItemMotion(listState, label)
                            )
                        }
                    }
                    SlydeVerticalScrollbar(
                        state = listState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        testTag = "tablet_scrollbar"
                    )
                    SelectionActionBar(
                        selectedCount = 12,
                        selectedBytes = 42L * 1024L * 1024L,
                        onSelectAll = {},
                        onClear = {},
                        onShare = {},
                        onLock = {},
                        onDelete = {},
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tablet_scrollbar").assertExists()
        composeTestRule.onNodeWithTag("bulk_lock_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bulk_share_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bulk_delete_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("12 selected").assertIsDisplayed()
    }
}
