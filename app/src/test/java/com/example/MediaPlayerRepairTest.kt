package com.example

import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.example.data.media.MediaPlaybackCoordinator
import com.example.data.media.VideoPlaylistForwardingPlayer
import com.example.data.media.VideoSessionMetadataBuilder
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.ui.components.computeSyldeSliderGeometry
import com.example.ui.screens.VIDEO_CONTROLS_AUTO_HIDE_MS
import com.example.ui.screens.resolveHorizontalVideoSwipeTarget
import com.example.ui.screens.shouldAutoHideVideoControls
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaPlayerRepairTest {

    @Before
    fun setUp() {
        MediaPlaybackCoordinator.resetForTests()
    }

    @After
    fun tearDown() {
        MediaPlaybackCoordinator.resetForTests()
    }

    private fun sampleVideo(
        name: String = "vacation_4k.mp4",
        path: String = "/storage/emulated/0/Movies/vacation_4k.mp4",
        extension: String = "mp4",
        width: Int = 3840,
        height: Int = 2160
    ): FileItem {
        return FileItem(
            id = name,
            name = name,
            uri = Uri.parse("file://$path"),
            path = path,
            sizeBytes = 1024L * 1024L,
            lastModifiedMillis = 1_700_000_000_000L,
            mimeType = "video/mp4",
            extension = extension,
            category = FileCategory.VIDEO,
            source = FileSource.LOCAL_FILE,
            width = width,
            height = height
        )
    }

    @Test
    fun sliderGeometry_alignsActiveFillWithThumbCenterAtAllKeyFractions_ltr() {
        val width = 400f
        val radius = 10f
        val expectedSpan = width - radius * 2f

        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { fraction ->
            val g = computeSyldeSliderGeometry(
                fraction = fraction,
                widthPx = width,
                thumbRadiusPx = radius,
                isRtl = false
            )
            val expectedThumb = radius + expectedSpan * fraction
            assertEquals("trackLeft at $fraction", radius, g.trackLeftPx, 0.001f)
            assertEquals("trackRight at $fraction", width - radius, g.trackRightPx, 0.001f)
            assertEquals("thumbCenter at $fraction", expectedThumb, g.thumbCenterX, 0.001f)
            assertEquals("activeStart at $fraction", radius, g.activeStartX, 0.001f)
            assertEquals("activeEnd matches thumbCenter at $fraction", g.thumbCenterX, g.activeEndX, 0.001f)
        }
    }

    @Test
    fun sliderGeometry_alignsActiveFillWithThumbCenterAtAllKeyFractions_rtl() {
        val width = 400f
        val radius = 10f
        val right = width - radius
        val expectedSpan = width - radius * 2f

        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { fraction ->
            val g = computeSyldeSliderGeometry(
                fraction = fraction,
                widthPx = width,
                thumbRadiusPx = radius,
                isRtl = true
            )
            val expectedThumb = right - expectedSpan * fraction
            assertEquals("rtl thumbCenter at $fraction", expectedThumb, g.thumbCenterX, 0.001f)
            assertEquals("rtl activeStart matches thumbCenter at $fraction", g.thumbCenterX, g.activeStartX, 0.001f)
            assertEquals("rtl activeEnd at $fraction", right, g.activeEndX, 0.001f)
        }
    }

    @Test
    fun sliderGeometry_clampsNonFiniteAndOutOfBoundsValuesSafely() {
        val nanGeom = computeSyldeSliderGeometry(Float.NaN, 300f, 8f)
        assertEquals(8f, nanGeom.thumbCenterX, 0.001f)
        assertEquals(nanGeom.trackLeftPx, nanGeom.activeEndX, 0.001f)

        val underGeom = computeSyldeSliderGeometry(-0.4f, 300f, 8f)
        assertEquals(underGeom.trackLeftPx, underGeom.thumbCenterX, 0.001f)

        val overGeom = computeSyldeSliderGeometry(2.5f, 300f, 8f)
        assertEquals(overGeom.trackRightPx, overGeom.thumbCenterX, 0.001f)

        val zeroWidth = computeSyldeSliderGeometry(0.5f, 0f, 20f)
        assertTrue(zeroWidth.thumbCenterX.isFinite())
        assertTrue(zeroWidth.activeStartX <= zeroWidth.activeEndX)
    }

    @Test
    fun autoHideControls_matchesThreeSecondInactivityAndAllPauseGuards() {
        assertEquals(3_000L, VIDEO_CONTROLS_AUTO_HIDE_MS)

        assertTrue(
            shouldAutoHideVideoControls(
                showControls = true,
                isPlaying = true,
                isDraggingTimeline = false,
                isGestureDragging = false,
                anyDialogOpen = false,
                hasEnded = false,
                hasError = false,
                isInPipMode = false
            )
        )

        val blockedCases = listOf(
            shouldAutoHideVideoControls(false, true, false, false, false, false, false, false),
            shouldAutoHideVideoControls(true, false, false, false, false, false, false, false),
            shouldAutoHideVideoControls(true, true, true, false, false, false, false, false),
            shouldAutoHideVideoControls(true, true, false, true, false, false, false, false),
            shouldAutoHideVideoControls(true, true, false, false, true, false, false, false),
            shouldAutoHideVideoControls(true, true, false, false, false, true, false, false),
            shouldAutoHideVideoControls(true, true, false, false, false, false, true, false),
            shouldAutoHideVideoControls(true, true, false, false, false, false, false, true)
        )
        blockedCases.forEachIndexed { idx, allowed ->
            assertFalse("Guard case #$idx must block auto-hide", allowed)
        }
    }

    @Test
    fun horizontalVideoSwipe_resolvesNextPrevAndRespectsBounds() {
        // Left swipe -> next video
        assertEquals(2, resolveHorizontalVideoSwipeTarget(-120f, 88f, currentIndex = 1, playlistSize = 4))
        // Right swipe -> previous video
        assertEquals(0, resolveHorizontalVideoSwipeTarget(120f, 88f, currentIndex = 1, playlistSize = 4))
        // Below threshold -> no switch
        assertNull(resolveHorizontalVideoSwipeTarget(-50f, 88f, currentIndex = 1, playlistSize = 4))
        assertNull(resolveHorizontalVideoSwipeTarget(50f, 88f, currentIndex = 1, playlistSize = 4))
        // Edge boundaries -> rubber-band only, no out-of-range index
        assertNull(resolveHorizontalVideoSwipeTarget(200f, 88f, currentIndex = 0, playlistSize = 4))
        assertNull(resolveHorizontalVideoSwipeTarget(-200f, 88f, currentIndex = 3, playlistSize = 4))
        // Single-item playlist never switches
        assertNull(resolveHorizontalVideoSwipeTarget(-200f, 88f, currentIndex = 0, playlistSize = 1))
    }

    @Test
    fun playbackCoordinator_enforcesSingleOwnerAndMutualPause() {
        var audioPausedCount = 0
        var videoPausedCount = 0
        MediaPlaybackCoordinator.registerAudioPauseHandler { audioPausedCount++ }
        MediaPlaybackCoordinator.registerVideoPauseHandler { videoPausedCount++ }

        MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
        assertEquals(MediaPlaybackCoordinator.Owner.AUDIO, MediaPlaybackCoordinator.activeOwner)
        assertEquals(0, audioPausedCount)
        assertEquals(1, videoPausedCount)

        // Claiming AUDIO again is a no-op
        MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
        assertEquals(1, videoPausedCount)

        // Switching to VIDEO pauses AUDIO immediately
        MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.VIDEO)
        assertEquals(MediaPlaybackCoordinator.Owner.VIDEO, MediaPlaybackCoordinator.activeOwner)
        assertEquals(1, audioPausedCount)
        assertEquals(1, videoPausedCount)

        // Switching back to AUDIO pauses VIDEO immediately
        MediaPlaybackCoordinator.claimOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
        assertEquals(MediaPlaybackCoordinator.Owner.AUDIO, MediaPlaybackCoordinator.activeOwner)
        assertEquals(1, audioPausedCount)
        assertEquals(2, videoPausedCount)

        // Releasing a non-owner does not disturb current owner
        MediaPlaybackCoordinator.releaseOwnership(MediaPlaybackCoordinator.Owner.VIDEO)
        assertEquals(MediaPlaybackCoordinator.Owner.AUDIO, MediaPlaybackCoordinator.activeOwner)

        // Releasing current owner clears it
        MediaPlaybackCoordinator.releaseOwnership(MediaPlaybackCoordinator.Owner.AUDIO)
        assertEquals(MediaPlaybackCoordinator.Owner.NONE, MediaPlaybackCoordinator.activeOwner)
    }

    @Test
    fun videoSessionMetadataBuilder_masksVaultItemsAndFormatsRegularMetadata() {
        val vaultItem = sampleVideo(
            name = "secret_clip.mp4",
            path = "/data/user/0/com.example/cache/sylde_vault_tmp/secret_clip.mp4"
        )
        assertTrue(VideoSessionMetadataBuilder.isVaultItem(vaultItem))
        val vaultMeta = VideoSessionMetadataBuilder.buildMediaMetadata(
            item = vaultItem,
            videoWidth = 1920,
            videoHeight = 1080,
            playlistIndex = 0,
            playlistSize = 3,
            artworkBytes = byteArrayOf(1, 2, 3)
        )
        assertEquals("Private Vault Video", vaultMeta.title?.toString())
        assertEquals("SYLDE Media", vaultMeta.artist?.toString())
        assertNull("Vault metadata must omit artwork", vaultMeta.artworkData)

        val normalItem = sampleVideo(name = "sunset.mkv", extension = "mkv", width = 0, height = 0)
        assertFalse(VideoSessionMetadataBuilder.isVaultItem(normalItem))
        val fakeArt = byteArrayOf(9, 8, 7)
        val normalMeta = VideoSessionMetadataBuilder.buildMediaMetadata(
            item = normalItem,
            videoWidth = 1920,
            videoHeight = 1080,
            playlistIndex = 1,
            playlistSize = 5,
            artworkBytes = fakeArt
        )
        assertEquals("sunset", normalMeta.title?.toString())
        assertEquals("MKV • 1920×1080 • 2/5", normalMeta.artist?.toString())
        assertNotNull(normalMeta.artworkData)
        assertEquals(3, normalMeta.artworkData!!.size)
    }

    @UnstableApi
    @Test
    fun videoPlaylistForwardingPlayer_exposesCommandsAndRoutesPrevNext() {
        var seekPosMs = 0L
        var prevCalled = 0
        var nextCalled = 0
        val delegate = object : SimpleBasePlayer(android.os.Looper.getMainLooper()) {
            override fun getState(): State {
                return State.Builder()
                    .setAvailableCommands(
                        Player.Commands.Builder()
                            .add(Player.COMMAND_PLAY_PAUSE)
                            .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                            .build()
                    )
                    .setContentPositionMs { seekPosMs }
                    .build()
            }

            override fun handleSeek(
                mediaItemIndex: Int,
                positionMs: Long,
                seekCommand: Int
            ): ListenableFuture<*> {
                seekPosMs = positionMs
                return Futures.immediateVoidFuture()
            }
        }

        val forwarding = VideoPlaylistForwardingPlayer(
            player = delegate,
            hasPreviousProvider = { true },
            hasNextProvider = { true },
            onPrevious = { prevCalled++ },
            onNext = { nextCalled++ }
        )

        assertTrue(forwarding.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(forwarding.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        assertTrue(forwarding.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(forwarding.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
        assertTrue(forwarding.hasPreviousMediaItem())
        assertTrue(forwarding.hasNextMediaItem())

        forwarding.seekToNext()
        assertEquals(1, nextCalled)

        // When position <= 3s, seekToPrevious skips to previous video
        seekPosMs = 1_500L
        forwarding.seekToPrevious()
        assertEquals(1, prevCalled)

        // When position > 3s, seekToPrevious restarts current video instead of jumping
        seekPosMs = 12_000L
        forwarding.seekToPrevious()
        assertEquals(1, prevCalled)
        assertEquals(0L, seekPosMs)

        // Direct seekToPreviousMediaItem always jumps to previous video
        forwarding.seekToPreviousMediaItem()
        assertEquals(2, prevCalled)
    }
}
