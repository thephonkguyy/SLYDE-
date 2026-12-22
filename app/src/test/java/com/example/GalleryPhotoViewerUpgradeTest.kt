package com.example

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.click
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.ui.screens.ImageViewerScreen
import com.example.ui.theme.SlydeFixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class GalleryPhotoViewerUpgradeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun photoItem(
        id: Long,
        name: String,
        ext: String = "jpg",
        width: Int = 1920,
        height: Int = 1080
    ): FileItem = FileItem(
        id = "img_$id",
        name = name,
        uri = Uri.parse("content://media/external/images/media/$id"),
        path = null,
        sizeBytes = 2L * 1024L * 1024L,
        lastModifiedMillis = 1_700_000_000_000L + id * 1000L,
        mimeType = "image/$ext",
        extension = ext,
        category = FileCategory.IMAGE,
        source = FileSource.MEDIA_STORE_IMAGE,
        width = width,
        height = height
    )

    @Test
    fun imageViewer_displaysTopBarAndSingleBottomCapsuleWithSixActions() {
        val photos = listOf(
            photoItem(1, "sunset.jpg", "jpg", 1920, 1080),
            photoItem(2, "portrait.png", "png", 1080, 1920),
            photoItem(3, "square.webp", "webp", 1024, 1024)
        )

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = photos,
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onToggleFavorite = {},
                    onDelete = {},
                    onInfo = {},
                    onAddToVault = {}
                )
            }
        }

        // Top floating bar
        composeTestRule.onNodeWithTag("image_viewer_back").assertIsDisplayed()
        composeTestRule.onNodeWithText("sunset.jpg").assertIsDisplayed()
        composeTestRule.onNodeWithText("JPG • 1 / 3 • 2 MB • 1920×1080").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_info_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_more_options").assertIsDisplayed()

        // Single floating bottom toolbar with all 6 actions
        composeTestRule.onNodeWithTag("image_share_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("viewer_favorite_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_rotate_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_fit_fill_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_vault_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_delete_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun imageViewer_toolbarCallbacksAndLockTriggerWork() {
        val photos = listOf(photoItem(10, "vault_candidate.jpg"))
        var sharedItem: FileItem? = null
        var favItem: FileItem? = null
        var lockedItem: FileItem? = null
        var deletedItem: FileItem? = null
        var infoItem: FileItem? = null
        var backCalled = false

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = photos,
                    initialIndex = 0,
                    onBack = { backCalled = true },
                    onShare = { sharedItem = it },
                    onToggleFavorite = { favItem = it },
                    onDelete = { deletedItem = it },
                    onInfo = { infoItem = it },
                    onAddToVault = { lockedItem = it }
                )
            }
        }

        composeTestRule.onNodeWithTag("image_share_button").performScrollTo().performClick()
        assertEquals("vault_candidate.jpg", sharedItem?.name)

        composeTestRule.onNodeWithTag("viewer_favorite_button").performScrollTo().performClick()
        assertEquals("vault_candidate.jpg", favItem?.name)

        composeTestRule.onNodeWithTag("image_rotate_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("image_fit_fill_button").performScrollTo().performClick()

        composeTestRule.onNodeWithTag("image_vault_button").performScrollTo().performClick()
        assertEquals("vault_candidate.jpg", lockedItem?.name)

        composeTestRule.onNodeWithTag("image_delete_button").performScrollTo().performClick()
        assertEquals("vault_candidate.jpg", deletedItem?.name)

        composeTestRule.onNodeWithTag("image_info_button").performClick()
        assertEquals("vault_candidate.jpg", infoItem?.name)

        composeTestRule.onNodeWithTag("image_viewer_back").performClick()
        composeTestRule.mainClock.advanceTimeBy(300)
        composeTestRule.waitForIdle()
        assertTrue(backCalled)
    }

    @Test
    fun imageViewer_tapTogglesFloatingControls() {
        val photos = listOf(photoItem(1, "cityscape.jpg"))

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = photos,
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onInfo = {},
                    onAddToVault = {}
                )
            }
        }

        composeTestRule.onNodeWithText("cityscape.jpg").assertIsDisplayed()

        // Tap center of viewer to hide chrome
        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            click(center)
        }
        composeTestRule.mainClock.advanceTimeBy(300)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("image_viewer_back").assertDoesNotExist()

        // Tap again to show chrome
        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            click(center)
        }
        composeTestRule.mainClock.advanceTimeBy(300)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("image_viewer_back").assertIsDisplayed()
    }

    @Test
    fun imageViewer_horizontalSwipesNavigateAndUpdateCounter() {
        val photos = listOf(
            photoItem(1, "first.jpg"),
            photoItem(2, "second.png", "png"),
            photoItem(3, "third.webp", "webp")
        )
        var latestIndex = -1

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = photos,
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onInfo = {},
                    onIndexChanged = { latestIndex = it }
                )
            }
        }

        composeTestRule.onNodeWithText("first.jpg").assertIsDisplayed()
        assertEquals(0, latestIndex)

        // Swipe LEFT -> next photo
        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            swipeLeft(startX = width * 0.85f, endX = width * 0.15f, durationMillis = 180)
        }
        composeTestRule.mainClock.advanceTimeBy(450)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("second.png").assertIsDisplayed()
        assertEquals(1, latestIndex)

        // Swipe RIGHT -> previous photo
        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            swipeRight(startX = width * 0.15f, endX = width * 0.85f, durationMillis = 180)
        }
        composeTestRule.mainClock.advanceTimeBy(450)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("first.jpg").assertIsDisplayed()
        assertEquals(0, latestIndex)
    }

    private fun assertSwipeDismisses(startFrac: Offset, endFrac: Offset, label: String) {
        var dismissed = false
        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = listOf(photoItem(99, "$label.jpg")),
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onInfo = {},
                    onInteractiveDismiss = { dismissed = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            swipe(
                start = Offset(width * startFrac.x, height * startFrac.y),
                end = Offset(width * endFrac.x, height * endFrac.y),
                durationMillis = 180
            )
        }
        composeTestRule.mainClock.advanceTimeBy(500)
        composeTestRule.waitForIdle()
        assertTrue("Expected dismissal for $label", dismissed)
    }

    @Test
    fun imageViewer_straightDownSwipeDismisses() {
        assertSwipeDismisses(Offset(0.5f, 0.35f), Offset(0.5f, 0.85f), "straight_down")
    }

    @Test
    fun imageViewer_diagonalDownLeftSwipeDismisses() {
        assertSwipeDismisses(Offset(0.65f, 0.35f), Offset(0.25f, 0.85f), "diagonal_down_left")
    }

    @Test
    fun imageViewer_diagonalDownRightSwipeDismisses() {
        assertSwipeDismisses(Offset(0.35f, 0.35f), Offset(0.75f, 0.85f), "diagonal_down_right")
    }

    @Test
    fun imageViewer_shortDownwardDragSpringsBackWithoutDismissing() {
        var dismissed = false

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = listOf(photoItem(7, "stay_open.jpg")),
                    initialIndex = 0,
                    onBack = { dismissed = true },
                    onShare = {},
                    onInfo = {},
                    onInteractiveDismiss = { dismissed = true }
                )
            }
        }

        // Small downward drag well under 108.dp threshold with slow release
        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, height * 0.45f),
                end = Offset(width * 0.5f, height * 0.49f),
                durationMillis = 350
            )
        }
        composeTestRule.mainClock.advanceTimeBy(500)
        composeTestRule.waitForIdle()
        assertFalse("Short drag must NOT dismiss viewer", dismissed)
        composeTestRule.onNodeWithTag("image_viewer_screen").assertIsDisplayed()
    }

    @Test
    fun imageViewer_handlesThousandItemGallerySmoothly() {
        val largeList = List(1000) { idx -> photoItem(idx.toLong(), "IMG_$idx.jpg") }
        var reportedIndex = -1

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = largeList,
                    initialIndex = 500,
                    onBack = {},
                    onShare = {},
                    onInfo = {},
                    onIndexChanged = { reportedIndex = it }
                )
            }
        }

        composeTestRule.onNodeWithText("IMG_500.jpg").assertIsDisplayed()
        composeTestRule.onNodeWithText("JPG • 501 / 1000 • 2 MB • 1920×1080").assertIsDisplayed()
        assertEquals(500, reportedIndex)
    }
}
