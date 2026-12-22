package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.example.data.storage.FileSystemRepository
import com.example.model.AppSettings
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.FileTypeDetector
import com.example.model.PlaybackSource
import com.example.receiver.IncomingResolvedEntry
import com.example.receiver.IncomingSessionState
import com.example.ui.screens.IncomingFileScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.screens.VideoReplayMode
import com.example.ui.screens.computeNextVolumeStep
import com.example.ui.screens.computePinchZoomTransform
import com.example.ui.screens.resolveExoRepeatMode
import com.example.ui.screens.shouldRestoreSavedPosition
import com.example.ui.theme.SlydeFixTheme
import com.example.ui.viewmodel.ActiveViewer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class MediaPlayerEnhancementTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var fileSystemRepo: FileSystemRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fileSystemRepo = FileSystemRepository(context)
    }

    private fun createDummyVideoItem(name: String = "clip_external.mp4"): FileItem {
        val file = File(context.cacheDir, name)
        file.writeBytes(ByteArray(64))
        return FileItem(
            id = "vid_$name",
            name = name,
            uri = Uri.fromFile(file),
            path = file.absolutePath,
            sizeBytes = file.length(),
            lastModifiedMillis = 1L,
            mimeType = "video/mp4",
            extension = "mp4",
            category = FileCategory.VIDEO,
            source = FileSource.LOCAL_FILE
        )
    }

    @Test
    fun volumeGesture_smallIncrementalUpwardDragsAccumulateWithoutDeadzone() {
        val maxVol = 15
        val containerHeight = 1000f
        var acc = 5f
        var lastInt = 5

        // Small upward drags (-5px each, negative dy = swipe up) should accumulate
        // smoothly past the integer boundary instead of truncating back to 5 every frame.
        repeat(10) {
            val step = computeNextVolumeStep(
                currentAccumulator = acc,
                dragDeltaPx = -5f,
                containerHeightPx = containerHeight,
                maxVolume = maxVol
            )
            acc = step.nextAccumulator
            lastInt = step.streamVolume
        }

        // Total upward drag = 50px on 650px effective range * 15 ~= +1.15 steps
        assertTrue("Expected accumulator > 6.0f, was $acc", acc > 6.0f)
        assertTrue("Expected streamVolume >= 6, was $lastInt", lastInt >= 6)
    }

    @Test
    fun volumeGesture_swipeDownDecreasesAndClampsAtZeroAndMax() {
        val maxVol = 15
        val containerHeight = 1000f

        // Large downward drag clamps cleanly at 0
        val down = computeNextVolumeStep(
            currentAccumulator = 2.0f,
            dragDeltaPx = 5000f,
            containerHeightPx = containerHeight,
            maxVolume = maxVol
        )
        assertEquals(0, down.streamVolume)
        assertEquals(0f, down.nextAccumulator, 0.0001f)
        assertEquals(0f, down.displayFraction, 0.0001f)

        // Large upward drag clamps cleanly at maxVolume
        val up = computeNextVolumeStep(
            currentAccumulator = 13.0f,
            dragDeltaPx = -5000f,
            containerHeightPx = containerHeight,
            maxVolume = maxVol
        )
        assertEquals(maxVol, up.streamVolume)
        assertEquals(maxVol.toFloat(), up.nextAccumulator, 0.0001f)
        assertEquals(1f, up.displayFraction, 0.0001f)
    }

    @Test
    fun volumeGesture_zeroDeltaProducesNoJump() {
        val step = computeNextVolumeStep(
            currentAccumulator = 7f,
            dragDeltaPx = 0f,
            containerHeightPx = 1080f,
            maxVolume = 15
        )
        assertEquals(7, step.streamVolume)
        assertEquals(7f, step.nextAccumulator, 0.0001f)
    }

    @Test
    fun activeViewer_defaultsToInternalPlaybackSource() {
        val item = createDummyVideoItem("library_video.mp4")
        val viewer = ActiveViewer.VideoPlayer(item)
        assertEquals(PlaybackSource.INTERNAL, viewer.playbackSource)

        val externalViewer = ActiveViewer.VideoPlayer(item, listOf(item), PlaybackSource.EXTERNAL)
        assertEquals(PlaybackSource.EXTERNAL, externalViewer.playbackSource)
    }

    @Test
    fun videoPlayerScreen_internalSource_hidesSaveButton() {
        val item = createDummyVideoItem("internal_library.mp4")
        composeTestRule.setContent {
            SlydeFixTheme {
                VideoPlayerScreen(
                    item = item,
                    settings = AppSettings(),
                    playbackSource = PlaybackSource.INTERNAL,
                    onBack = {},
                    onOpenExternal = {},
                    onShowInfo = { _, _ -> },
                    onSaveExternal = null
                )
            }
        }

        composeTestRule.onNodeWithTag("video_player_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("internal_library.mp4").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("incoming_save_button").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("incoming_open_in_sylde").fetchSemanticsNodes().size)
    }

    @Test
    fun videoPlayerScreen_externalSource_showsSaveAndExternalActions() {
        val item = createDummyVideoItem("shared_movie.mp4")
        composeTestRule.setContent {
            SlydeFixTheme {
                VideoPlayerScreen(
                    item = item,
                    settings = AppSettings(),
                    playbackSource = PlaybackSource.EXTERNAL,
                    onBack = {},
                    onOpenExternal = {},
                    onShowInfo = { _, _ -> },
                    onOpenInSlyde = {},
                    onSaveExternal = {},
                    onAddToVault = {},
                    onShareExternal = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("video_player_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("shared_movie.mp4").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_open_in_sylde").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_save_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_vault_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_share_button").assertIsDisplayed()
    }

    @Test
    fun incomingFileScreen_externalVideo_routesDirectlyToFullscreenVideoPlayer() {
        val videoItem = createDummyVideoItem("incoming_clip.mp4")
        val entry = IncomingResolvedEntry(
            index = 0,
            uri = videoItem.uri,
            item = videoItem,
            detected = FileTypeDetector.detectFromBytes("incoming_clip.mp4", "video/mp4", ByteArray(0))
        )

        composeTestRule.setContent {
            SlydeFixTheme {
                IncomingFileScreen(
                    state = IncomingSessionState(
                        isResolving = false,
                        items = listOf(entry),
                        activeIndex = 0
                    ),
                    settings = AppSettings(),
                    fileSystemRepo = fileSystemRepo,
                    localQuickRoots = emptyList(),
                    snackbarHostState = SnackbarHostState(),
                    onClose = {},
                    onDismissSubPreview = {},
                    onPreviousItem = {},
                    onNextItem = {},
                    onToggleLivePhoto = {},
                    onOpenInSylde = {},
                    onOpenSaveSheet = {},
                    onDismissSaveSheet = {},
                    onSaveToLocalFolder = {},
                    onPickSafSaveFolder = {},
                    onRequestAddToVault = {},
                    onShare = {},
                    onShowInfo = {},
                    onDismissInfo = {},
                    onOpenExternally = {},
                    onPreviewArchiveEntry = { _, _ -> },
                    onExtractArchiveToLocalDir = { _, _, _ -> },
                    onPickArchiveSafDest = { _, _ -> },
                    onDismissPasscodePrompt = {},
                    onSubmitPasscode = {},
                    onOpenRecoveryFromUnlock = {},
                    onDismissRecoveryDialog = {},
                    onSubmitRecoveryKey = {}
                )
            }
        }

        // Must open the second full-screen VideoPlayerScreen, NOT compact InstantVideoCanvas
        composeTestRule.onNodeWithTag("video_player_screen").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("incoming_video_preview").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithText("incoming_clip.mp4").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_open_in_sylde").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_save_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_vault_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_share_button").assertIsDisplayed()
    }

    @Test
    fun pinchZoomTransform_guardsAgainstUnspecifiedAndNonFiniteInputs() {
        val unspecifiedCentroid = computePinchZoomTransform(
            currentScale = 2f,
            currentOffsetX = 40f,
            currentOffsetY = -20f,
            zoomChange = 1.25f,
            panChange = Offset(10f, -5f),
            centroid = Offset.Unspecified,
            containerWidthPx = 1080f,
            containerHeightPx = 2400f
        )
        assertTrue(unspecifiedCentroid.scale.isFinite())
        assertTrue(unspecifiedCentroid.offsetX.isFinite())
        assertTrue(unspecifiedCentroid.offsetY.isFinite())
        assertEquals(2.5f, unspecifiedCentroid.scale, 0.001f)

        val nanInputs = computePinchZoomTransform(
            currentScale = Float.NaN,
            currentOffsetX = Float.POSITIVE_INFINITY,
            currentOffsetY = Float.NaN,
            zoomChange = Float.NaN,
            panChange = Offset(Float.NaN, Float.NEGATIVE_INFINITY),
            centroid = Offset(Float.NaN, Float.NaN),
            containerWidthPx = 1080f,
            containerHeightPx = 1920f
        )
        assertEquals(1f, nanInputs.scale, 0.0001f)
        assertEquals(0f, nanInputs.offsetX, 0.0001f)
        assertEquals(0f, nanInputs.offsetY, 0.0001f)
    }

    @Test
    fun pinchZoomTransform_clampsPanAndResetsAtMinScale() {
        val zoomed = computePinchZoomTransform(
            currentScale = 1f,
            currentOffsetX = 0f,
            currentOffsetY = 0f,
            zoomChange = 2f,
            panChange = Offset(5000f, -5000f),
            centroid = Offset(500f, 1000f),
            containerWidthPx = 1000f,
            containerHeightPx = 2000f
        )
        assertEquals(2f, zoomed.scale, 0.001f)
        assertEquals(500f, zoomed.offsetX, 0.001f)
        assertEquals(-1000f, zoomed.offsetY, 0.001f)

        val reset = computePinchZoomTransform(
            currentScale = 2f,
            currentOffsetX = 300f,
            currentOffsetY = -400f,
            zoomChange = 0.5f,
            panChange = Offset(120f, -80f),
            centroid = Offset(500f, 1000f),
            containerWidthPx = 1000f,
            containerHeightPx = 2000f
        )
        assertEquals(1f, reset.scale, 0.0001f)
        assertEquals(0f, reset.offsetX, 0.0001f)
        assertEquals(0f, reset.offsetY, 0.0001f)
    }

    @Test
    fun videoReplayMode_cyclesAndMapsToExoRepeatMode() {
        assertEquals(VideoReplayMode.REPLAY, VideoReplayMode.PLAY_ONCE.next())
        assertEquals(VideoReplayMode.CONTINUOUS_LOOP, VideoReplayMode.REPLAY.next())
        assertEquals(VideoReplayMode.PLAY_ONCE, VideoReplayMode.CONTINUOUS_LOOP.next())

        assertFalse(VideoReplayMode.PLAY_ONCE.isLooping)
        assertFalse(VideoReplayMode.REPLAY.isLooping)
        assertTrue(VideoReplayMode.CONTINUOUS_LOOP.isLooping)

        assertEquals(Player.REPEAT_MODE_OFF, resolveExoRepeatMode(VideoReplayMode.PLAY_ONCE))
        assertEquals(Player.REPEAT_MODE_OFF, resolveExoRepeatMode(VideoReplayMode.REPLAY))
        assertEquals(Player.REPEAT_MODE_ONE, resolveExoRepeatMode(VideoReplayMode.CONTINUOUS_LOOP))
    }

    @Test
    fun shouldRestoreSavedPosition_skipsShortVideosAndBounds() {
        assertFalse(shouldRestoreSavedPosition(savedPosMs = 3_500L, durationMs = 4_000L))
        assertFalse(shouldRestoreSavedPosition(savedPosMs = 2_000L, durationMs = 60_000L))
        assertFalse(shouldRestoreSavedPosition(savedPosMs = 59_000L, durationMs = 60_000L))
        assertTrue(shouldRestoreSavedPosition(savedPosMs = 15_000L, durationMs = 60_000L))
    }

    @Test
    fun videoPlayerScreen_replayModeAndLoopToggleUpdateControls() {
        val item = createDummyVideoItem("shared_loop.mp4")
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SlydeFixTheme {
                VideoPlayerScreen(
                    item = item,
                    settings = AppSettings(),
                    playbackSource = PlaybackSource.EXTERNAL,
                    instantMode = true,
                    onBack = {},
                    onOpenExternal = {},
                    onShowInfo = { _, _ -> },
                    onSaveExternal = {},
                    onShareExternal = {}
                )
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()

        composeTestRule.onNodeWithTag("video_replay_mode_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("video_loop_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Play once").assertIsDisplayed()
        composeTestRule.onNodeWithText("Loop").assertIsDisplayed()

        // Cycle Play once -> Replay -> Loop
        composeTestRule.onNodeWithTag("video_replay_mode_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("Replay").assertIsDisplayed()

        composeTestRule.onNodeWithTag("video_replay_mode_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("Loop On").assertIsDisplayed()

        // Direct Loop toggle turns looping off back to Play once
        composeTestRule.onNodeWithTag("video_loop_button").performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("Play once").assertIsDisplayed()
        composeTestRule.onNodeWithText("Loop").assertIsDisplayed()
    }
}

