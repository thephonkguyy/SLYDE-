package com.example

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.model.AppSettings
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.ui.components.LiquidGlassCircularControlButton
import com.example.ui.components.LiquidGlassLensIconButton
import com.example.ui.components.LiquidGlassPillActionChip
import com.example.ui.components.rememberLiquidGlassMediaBackdrop
import com.example.ui.screens.ImageViewerScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.SlydeFixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies Photo Viewer and Video Player Liquid Glass upgrades in both Normal Mode (OFF) and
 * Liquid Glass Mode (ON), preserving all controls, callbacks, testTags, and multi-API fallbacks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class MediaViewerLiquidGlassTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun samplePhoto(id: Long = 1L): FileItem = FileItem(
        id = "img_$id",
        name = "Mountain_$id.jpg",
        uri = Uri.parse("content://media/external/images/media/$id"),
        path = null,
        sizeBytes = 3L * 1024L * 1024L,
        lastModifiedMillis = 1_700_000_000_000L,
        mimeType = "image/jpeg",
        extension = "jpg",
        category = FileCategory.IMAGE,
        source = FileSource.MEDIA_STORE_IMAGE,
        width = 4032,
        height = 3024
    )

    private fun sampleVideo(id: Long = 10L): FileItem = FileItem(
        id = "vid_$id",
        name = "Sunset_$id.mp4",
        uri = Uri.parse("content://media/external/video/media/$id"),
        path = null,
        sizeBytes = 24L * 1024L * 1024L,
        lastModifiedMillis = 1_700_000_000_000L,
        mimeType = "video/mp4",
        extension = "mp4",
        category = FileCategory.VIDEO,
        source = FileSource.MEDIA_STORE_VIDEO,
        width = 1920,
        height = 1080,
        durationMillis = 65_000L
    )

    @Test
    fun `photo viewer toolbars preserve all controls and callbacks with liquid glass off and on`() {
        var glassEnabled by mutableStateOf(false)
        var shareCount = 0
        var favCount = 0
        var infoCount = 0
        var deleteCount = 0
        var vaultCount = 0

        composeTestRule.setContent {
            SlydeFixTheme() {
                ImageViewerScreen(
                    items = listOf(samplePhoto(1L), samplePhoto(2L)),
                    initialIndex = 0,
                    favoriteUris = emptySet(),
                    onBack = {},
                    onToggleFavorite = { favCount++ },
                    onShare = { shareCount++ },
                    onDelete = { deleteCount++ },
                    onInfo = { infoCount++ },
                    onAddToVault = { vaultCount++ },
                    instantMode = true,
                    liquidGlassEnabled = glassEnabled
                )
            }
        }

        // Verify Normal Mode (OFF)
        composeTestRule.onNodeWithTag("image_viewer_back").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_info_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_more_options").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_share_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("viewer_favorite_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_rotate_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_fit_fill_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_vault_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_delete_button").assertIsDisplayed().performClick()

        assertEquals(1, infoCount)
        assertEquals(1, shareCount)
        assertEquals(1, favCount)
        assertEquals(1, vaultCount)
        assertEquals(1, deleteCount)

        // Toggle Liquid Glass ON at runtime without restart
        composeTestRule.runOnIdle { glassEnabled = true }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("image_info_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_share_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("viewer_favorite_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_rotate_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_fit_fill_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_vault_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("image_delete_button").assertIsDisplayed().performClick()

        // Press and release checks circular lens interaction path without crashing
        composeTestRule.onNodeWithTag("image_share_button").performTouchInput {
            down(center)
            advanceEventTime(180)
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(2, infoCount)
        assertEquals(3, shareCount)
        assertEquals(2, favCount)
        assertEquals(2, vaultCount)
        assertEquals(2, deleteCount)
    }

    @Test
    fun `video player controls stay interactive with liquid glass off and on`() {
        var glassEnabled by mutableStateOf(false)
        val videoA = sampleVideo(10L)
        val videoB = sampleVideo(11L)

        composeTestRule.setContent {
            SlydeFixTheme() {
                VideoPlayerScreen(
                    item = videoA,
                    settings = AppSettings(liquidGlassEnabled = glassEnabled),
                    playlistItems = listOf(videoA, videoB),
                    onBack = {},
                    onOpenExternal = {},
                    onShowInfo = { _, _ -> },
                    instantMode = true
                )
            }
        }

        // Normal Mode (OFF)
        composeTestRule.onNodeWithTag("video_player_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("video_browse_file_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("video_play_pause_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("video_speed_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("video_replay_mode_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("video_loop_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("video_aspect_button").assertIsDisplayed().performClick()

        // Toggle Liquid Glass ON at runtime
        composeTestRule.runOnIdle { glassEnabled = true }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("video_play_pause_button").assertIsDisplayed().performTouchInput {
            down(center)
            advanceEventTime(180)
            up()
        }
        composeTestRule.onNodeWithTag("video_speed_button").assertIsDisplayed().performTouchInput {
            down(center)
            advanceEventTime(150)
            up()
        }
        composeTestRule.onNodeWithTag("video_replay_mode_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("video_loop_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("video_aspect_button").assertIsDisplayed().performClick()
    }

    @Test
    fun `disabled liquid glass allocates no backdrop layer or shaders`() {
        var poolHasShaders = true
        var backdropIsNull = false

        composeTestRule.setContent {
            SlydeFixTheme() {
                val backdrop = rememberLiquidGlassMediaBackdrop(enabled = false)
                backdropIsNull = backdrop.layer == null
                poolHasShaders = backdrop.shaderPool.perimeterShader != null ||
                    backdrop.shaderPool.discLensShader != null ||
                    backdrop.shaderPool.panelBlurHandle != null ||
                    backdrop.shaderPool.lensBlurHandle != null
                Row(modifier = Modifier.padding(8.dp)) {
                    LiquidGlassLensIconButton(
                        onClick = {},
                        liquidGlassEnabled = false,
                        backdrop = backdrop,
                        modifier = Modifier.testTag("lens_off")
                    ) {
                        Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Fav", tint = Color.White)
                    }
                    LiquidGlassCircularControlButton(
                        onClick = {},
                        liquidGlassEnabled = false,
                        backdrop = backdrop,
                        size = 54.dp,
                        normalColor = Color.Black.copy(alpha = 0.5f),
                        normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.testTag("circle_off")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White)
                    }
                    LiquidGlassPillActionChip(
                        icon = Icons.Outlined.Speed,
                        label = "1.0x",
                        liquidGlassEnabled = false,
                        testTag = "pill_off",
                        onClick = {}
                    )
                }
            }
        }

        assertTrue(backdropIsNull)
        assertFalse(poolHasShaders)
        composeTestRule.onNodeWithTag("lens_off").assertIsDisplayed()
        composeTestRule.onNodeWithTag("circle_off").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pill_off").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [24])
    fun `lens controls and panels render cleanly on API 24 canvas fallback`() {
        var clicked = 0
        var hasLayer = true

        composeTestRule.setContent {
            SlydeFixTheme() {
                val backdrop = rememberLiquidGlassMediaBackdrop(enabled = true)
                hasLayer = backdrop.layer != null
                Row(modifier = Modifier.padding(8.dp)) {
                    LiquidGlassLensIconButton(
                        onClick = { clicked++ },
                        liquidGlassEnabled = true,
                        backdrop = backdrop,
                        isActive = true,
                        modifier = Modifier.testTag("lens_api24")
                    ) {
                        Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Fav", tint = Color.White)
                    }
                    LiquidGlassCircularControlButton(
                        onClick = { clicked++ },
                        liquidGlassEnabled = true,
                        backdrop = backdrop,
                        size = 54.dp,
                        normalColor = Color.Black.copy(alpha = 0.5f),
                        normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.testTag("circle_api24")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White)
                    }
                    LiquidGlassPillActionChip(
                        icon = Icons.Outlined.Speed,
                        label = "1.5x",
                        liquidGlassEnabled = true,
                        isActive = true,
                        testTag = "pill_api24",
                        onClick = { clicked++ }
                    )
                }
            }
        }

        assertFalse(hasLayer)
        composeTestRule.onNodeWithTag("lens_api24").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("circle_api24").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("pill_api24").assertIsDisplayed().performClick()
        assertEquals(3, clicked)
    }

    @Test
    @Config(sdk = [31])
    fun `lens controls render cleanly on API 31 RenderEffect blur tier`() {
        var clicked = 0
        var perimShader: Any? = "unset"

        composeTestRule.setContent {
            SlydeFixTheme() {
                val backdrop = rememberLiquidGlassMediaBackdrop(enabled = true)
                perimShader = backdrop.shaderPool.perimeterShader
                Row(modifier = Modifier.padding(8.dp)) {
                    LiquidGlassLensIconButton(
                        onClick = { clicked++ },
                        liquidGlassEnabled = true,
                        backdrop = backdrop,
                        isActive = true,
                        modifier = Modifier.testTag("lens_api31")
                    ) {
                        Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Fav", tint = Color.White)
                    }
                    LiquidGlassCircularControlButton(
                        onClick = { clicked++ },
                        liquidGlassEnabled = true,
                        backdrop = backdrop,
                        size = 54.dp,
                        normalColor = Color.Black.copy(alpha = 0.5f),
                        normalBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.testTag("circle_api31")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White)
                    }
                }
            }
        }

        assertNull(perimShader)
        composeTestRule.onNodeWithTag("lens_api31").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("circle_api31").assertIsDisplayed().performClick()
        assertEquals(2, clicked)
    }
}
