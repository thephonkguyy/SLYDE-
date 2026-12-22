package com.example

import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.SortOption
import com.example.model.StoragePermissionsState
import com.example.model.ViewLayout
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.ImageViewerScreen
import com.example.ui.screens.ThumbnailTargetBounds
import com.example.ui.screens.computeThumbnailReturnGeometry
import com.example.ui.screens.isValidThumbnailTarget
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class PhotoReturnAnimationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun photoItem(
        id: Long,
        width: Int = 1920,
        height: Int = 1080
    ): FileItem = FileItem(
        id = "img_$id",
        name = "IMG_$id.jpg",
        uri = Uri.parse("content://media/external/images/media/$id"),
        path = null,
        sizeBytes = 2L * 1024L * 1024L,
        lastModifiedMillis = 1_700_000_000_000L - id * 1000L,
        mimeType = "image/jpeg",
        extension = "jpg",
        category = FileCategory.IMAGE,
        source = FileSource.MEDIA_STORE_IMAGE,
        width = width,
        height = height
    )

    private fun assertExactCoverCrop(
        label: String,
        geomW: Float,
        geomH: Float,
        targetRect: Rect,
        targetCornerPx: Float,
        containerW: Float,
        containerH: Float,
        containerOrigin: Offset,
        scale: Float,
        tx: Float,
        ty: Float,
        clipW: Float,
        clipH: Float,
        clipCorner: Float
    ) {
        val scaledW = geomW * scale
        val scaledH = geomH * scale
        assertTrue("$label: scaledW ($scaledW) must cover targetW (${targetRect.width})", scaledW + 0.5f >= targetRect.width)
        assertTrue("$label: scaledH ($scaledH) must cover targetH (${targetRect.height})", scaledH + 0.5f >= targetRect.height)
        val exactMatchWidth = abs(scaledW - targetRect.width) < 0.5f
        val exactMatchHeight = abs(scaledH - targetRect.height) < 0.5f
        assertTrue("$label: one dimension must match target exactly (no excess zoom)", exactMatchWidth || exactMatchHeight)

        val expectedCenterX = (targetRect.center.x - containerOrigin.x) - containerW * 0.5f
        val expectedCenterY = (targetRect.center.y - containerOrigin.y) - containerH * 0.5f
        assertEquals("$label: tx mismatch", expectedCenterX, tx, 0.25f)
        assertEquals("$label: ty mismatch", expectedCenterY, ty, 0.25f)
        assertEquals("$label: clipW mismatch", targetRect.width, clipW, 0.25f)
        assertEquals("$label: clipH mismatch", targetRect.height, clipH, 0.25f)
        assertEquals("$label: corner mismatch", targetCornerPx, clipCorner, 0.25f)
    }

    @Test
    fun geometry_gridPositions_firstMiddleLast_landOnExactTargetCenter() {
        val containerW = 1080f
        val containerH = 2400f
        val origin = Offset.Zero
        val cornerPx = 28f

        val targets = listOf(
            "first_top_left" to Rect(24f, 220f, 364f, 560f),
            "middle" to Rect(370f, 1020f, 710f, 1360f),
            "last_bottom_right" to Rect(716f, 1820f, 1056f, 2160f)
        )

        for ((label, rect) in targets) {
            val geom = computeThumbnailReturnGeometry(
                containerWidthPx = containerW,
                containerHeightPx = containerH,
                containerOriginInRoot = origin,
                imageAspectRatio = 1f,
                rotationDegrees = 0f,
                fillScreenMode = false,
                targetRectInRoot = rect,
                targetCornerRadiusPx = cornerPx
            )
            assertExactCoverCrop(
                label = label,
                geomW = geom.renderedWidthPx,
                geomH = geom.renderedHeightPx,
                targetRect = rect,
                targetCornerPx = cornerPx,
                containerW = containerW,
                containerH = containerH,
                containerOrigin = origin,
                scale = geom.targetScale,
                tx = geom.targetTranslationX,
                ty = geom.targetTranslationY,
                clipW = geom.targetClipWidthPx,
                clipH = geom.targetClipHeightPx,
                clipCorner = geom.targetCornerRadiusPx
            )
        }
    }

    @Test
    fun geometry_portraitLandscapeSquareAndRotated_coverCropWithoutBlackBars() {
        val containerW = 1080f
        val containerH = 2400f
        val origin = Offset(0f, 64f)
        val gridRect = Rect(370f, 920f, 710f, 1260f)
        val cornerPx = 28f

        data class Case(val label: String, val aspect: Float?, val rotation: Float, val fill: Boolean)
        val cases = listOf(
            Case("portrait_9_16", 9f / 16f, 0f, false),
            Case("landscape_16_9", 16f / 9f, 0f, false),
            Case("square_1_1", 1f, 0f, false),
            Case("landscape_rotated_90", 16f / 9f, 90f, false),
            Case("portrait_rotated_270", 9f / 16f, 270f, false),
            Case("landscape_rotated_180", 16f / 9f, 180f, false),
            Case("fill_screen_landscape", 16f / 9f, 0f, true),
            Case("null_aspect_fallback", null, 0f, false)
        )

        for (c in cases) {
            val geom = computeThumbnailReturnGeometry(
                containerWidthPx = containerW,
                containerHeightPx = containerH,
                containerOriginInRoot = origin,
                imageAspectRatio = c.aspect,
                rotationDegrees = c.rotation,
                fillScreenMode = c.fill,
                targetRectInRoot = gridRect,
                targetCornerRadiusPx = cornerPx
            )
            assertExactCoverCrop(
                label = c.label,
                geomW = geom.renderedWidthPx,
                geomH = geom.renderedHeightPx,
                targetRect = gridRect,
                targetCornerPx = cornerPx,
                containerW = containerW,
                containerH = containerH,
                containerOrigin = origin,
                scale = geom.targetScale,
                tx = geom.targetTranslationX,
                ty = geom.targetTranslationY,
                clipW = geom.targetClipWidthPx,
                clipH = geom.targetClipHeightPx,
                clipCorner = geom.targetCornerRadiusPx
            )
        }
    }

    @Test
    fun geometry_smallListThumbAndLargeTwoColumnThumb_withNonZeroOrigin() {
        val containerW = 1080f
        val containerH = 2280f
        val origin = Offset(0f, 120f)

        val smallListThumb = Rect(52f, 440f, 160f, 548f)
        val smallGeom = computeThumbnailReturnGeometry(
            containerWidthPx = containerW,
            containerHeightPx = containerH,
            containerOriginInRoot = origin,
            imageAspectRatio = 16f / 9f,
            rotationDegrees = 0f,
            fillScreenMode = false,
            targetRectInRoot = smallListThumb,
            targetCornerRadiusPx = 24f
        )
        assertExactCoverCrop(
            "small_list_thumb",
            smallGeom.renderedWidthPx, smallGeom.renderedHeightPx,
            smallListThumb, 24f, containerW, containerH, origin,
            smallGeom.targetScale, smallGeom.targetTranslationX, smallGeom.targetTranslationY,
            smallGeom.targetClipWidthPx, smallGeom.targetClipHeightPx, smallGeom.targetCornerRadiusPx
        )

        val largeTwoColThumb = Rect(24f, 600f, 528f, 1104f)
        val largeGeom = computeThumbnailReturnGeometry(
            containerWidthPx = containerW,
            containerHeightPx = containerH,
            containerOriginInRoot = origin,
            imageAspectRatio = 3f / 4f,
            rotationDegrees = 0f,
            fillScreenMode = false,
            targetRectInRoot = largeTwoColThumb,
            targetCornerRadiusPx = 28f
        )
        assertExactCoverCrop(
            "large_two_col_thumb",
            largeGeom.renderedWidthPx, largeGeom.renderedHeightPx,
            largeTwoColThumb, 28f, containerW, containerH, origin,
            largeGeom.targetScale, largeGeom.targetTranslationX, largeGeom.targetTranslationY,
            largeGeom.targetClipWidthPx, largeGeom.targetClipHeightPx, largeGeom.targetCornerRadiusPx
        )
    }

    @Test
    fun imageViewer_rotated90_usesActualUnrotatedFitSwappedDimensions() {
        val geom = computeThumbnailReturnGeometry(
            containerWidthPx = 1080f,
            containerHeightPx = 2400f,
            containerOriginInRoot = Offset.Zero,
            imageAspectRatio = 16f / 9f,
            rotationDegrees = 90f,
            fillScreenMode = false,
            targetRectInRoot = Rect(370f, 920f, 710f, 1260f),
            targetCornerRadiusPx = 28f
        )
        // Unrotated fit of 16:9 inside 1080x2400 is 1080 x 607.5; rotated 90 deg is 607.5 x 1080.
        assertEquals(607.5f, geom.renderedWidthPx, 0.5f)
        assertEquals(1080f, geom.renderedHeightPx, 0.5f)
        assertEquals(340f / 607.5f, geom.targetScale, 0.005f)
    }

    @Test
    fun imageViewer_dismissal_resolvesCurrentPhotoAfterHorizontalNavigation() {
        val photos = listOf(
            photoItem(1),
            photoItem(2),
            photoItem(3)
        )
        val hiddenEvents = mutableListOf<String?>()
        val resolvedKeys = mutableListOf<String>()
        var dismissCount = 0

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = photos,
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onInfo = {},
                    onHiddenThumbnailKeyChanged = { hiddenEvents += it },
                    onResolveThumbnailTarget = { key ->
                        resolvedKeys += key
                        ThumbnailTargetBounds(Rect(370f, 920f, 710f, 1260f), 28f)
                    },
                    onInteractiveDismiss = { dismissCount++ }
                )
            }
        }

        // Navigate horizontally from img_1 -> img_2 -> img_3
        repeat(2) {
            composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
                swipeLeft(startX = width * 0.85f, endX = width * 0.15f, durationMillis = 160)
            }
            composeTestRule.mainClock.advanceTimeBy(450)
            composeTestRule.waitForIdle()
        }

        // Dismiss diagonally down-right
        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            swipe(
                start = Offset(width * 0.35f, height * 0.35f),
                end = Offset(width * 0.72f, height * 0.86f),
                durationMillis = 180
            )
        }
        composeTestRule.mainClock.advanceTimeBy(600)
        composeTestRule.waitForIdle()

        val expectedKey = photos[2].stableKey
        assertEquals(listOf(expectedKey), resolvedKeys)
        assertEquals(1, dismissCount)
        assertTrue("Expected $expectedKey hidden during dismiss", expectedKey in hiddenEvents)
        assertNull("Expected hidden thumbnail cleared on handoff", hiddenEvents.lastOrNull())
    }

    @Test
    fun imageViewer_deletedItem_usesFallbackWithoutCallingStaleGetBounds() {
        var staleBoundsCalled = false
        var dismissed = false
        var latestHidden: String? = "initial"

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = listOf(photoItem(42)),
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onInfo = {},
                    onGetThumbnailBounds = {
                        staleBoundsCalled = true
                        Rect(10f, 10f, 200f, 200f)
                    },
                    onResolveThumbnailTarget = { null },
                    onHiddenThumbnailKeyChanged = { latestHidden = it },
                    onInteractiveDismiss = { dismissed = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, height * 0.35f),
                end = Offset(width * 0.5f, height * 0.86f),
                durationMillis = 180
            )
        }
        composeTestRule.mainClock.advanceTimeBy(500)
        composeTestRule.waitForIdle()

        assertFalse("Must NOT consult stale onGetThumbnailBounds when resolver returns null", staleBoundsCalled)
        assertTrue("Fallback fade-out dismissal must still complete", dismissed)
        assertNull("Hidden thumbnail key must be cleared after fallback", latestHidden)
    }

    @Test
    fun imageViewer_rapidRepeatedDismissGestures_invokeDismissOnlyOnce() {
        var dismissCount = 0

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = listOf(photoItem(5)),
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onInfo = {},
                    onResolveThumbnailTarget = {
                        ThumbnailTargetBounds(Rect(20f, 200f, 340f, 520f), 28f)
                    },
                    onInteractiveDismiss = { dismissCount++ }
                )
            }
        }

        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, height * 0.3f),
                end = Offset(width * 0.5f, height * 0.85f),
                durationMillis = 120
            )
        }
        composeTestRule.mainClock.advanceTimeBy(40)
        composeTestRule.onNodeWithTag("image_viewer_screen").performTouchInput {
            swipe(
                start = Offset(width * 0.6f, height * 0.3f),
                end = Offset(width * 0.25f, height * 0.85f),
                durationMillis = 120
            )
        }
        composeTestRule.mainClock.advanceTimeBy(600)
        composeTestRule.waitForIdle()

        assertEquals(1, dismissCount)
    }

    @Test
    fun galleryScreen_thousandsOfItems_preservesVisibleScrollAndResolvesDeepOffscreenTarget() {
        val largeGallery = List(1200) { idx -> photoItem(idx.toLong()) }
        var ensureVisible: (suspend (String) -> Boolean)? = null
        val targets = mutableStateMapOf<String, ThumbnailTargetBounds>()
        var visibleResult: Boolean? = null
        var deepResult: Boolean? = null
        var missingResult: Boolean? = null
        var scopeHolder: kotlinx.coroutines.CoroutineScope? = null

        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            scopeHolder = scope
            var hiddenKey by remember { mutableStateOf<String?>(null) }
            SlydeFixTheme {
                GalleryScreen(
                    images = largeGallery,
                    videos = emptyList(),
                    favoriteUris = emptySet(),
                    permissions = StoragePermissionsState(hasMediaImages = true, hasMediaVideos = true),
                    defaultLayout = ViewLayout.GRID,
                    defaultSort = SortOption.DATE_DESC,
                    gridColumns = 3,
                    contentPadding = PaddingValues(0.dp),
                    onRequestPermissions = {},
                    onOpenSearch = {},
                    onOpenImage = { _, _ -> },
                    onPlayVideo = {},
                    onToggleFavorite = {},
                    onGridColumnsChange = {},
                    onDeleteItems = {},
                    onShareItems = {},
                    onShowInfo = {},
                    onRenameItem = {},
                    hiddenThumbnailKey = hiddenKey,
                    onThumbnailTargetPositioned = { key, bounds -> targets[key] = bounds },
                    onThumbnailDisposed = { key -> targets.remove(key) },
                    onRegisterEnsureThumbnailVisible = { resolver -> ensureVisible = resolver }
                )
            }
        }
        composeTestRule.waitForIdle()
        assertNotNull("Gallery must register ensureVisible resolver", ensureVisible)

        val firstKey = largeGallery[0].stableKey
        val deepKey = largeGallery[800].stableKey
        val initialFirstBounds = targets[firstKey]?.rectInRoot
        assertNotNull("First thumbnail bounds must be measured", initialFirstBounds)

        // 1. Visible item resolves TRUE without moving its position
        composeTestRule.runOnIdle {
            scopeHolder!!.launch { visibleResult = ensureVisible?.invoke(firstKey) }
        }
        composeTestRule.waitForIdle()
        assertEquals(true, visibleResult)
        assertEquals(initialFirstBounds, targets[firstKey]?.rectInRoot)

        // 2. Deleted/missing item returns FALSE
        composeTestRule.runOnIdle {
            scopeHolder!!.launch { missingResult = ensureVisible?.invoke("deleted_item_9999") }
        }
        composeTestRule.waitForIdle()
        assertEquals(false, missingResult)

        // 3. Deep off-screen item #800 scrolls into view and measures real bounds
        composeTestRule.runOnIdle {
            scopeHolder!!.launch { deepResult = ensureVisible?.invoke(deepKey) }
        }
        composeTestRule.mainClock.advanceTimeBy(200)
        composeTestRule.waitForIdle()
        assertEquals(true, deepResult)
        val deepBounds = targets[deepKey]?.rectInRoot
        assertNotNull("Deep off-screen item #800 bounds must be laid out after resolve", deepBounds)
        assertTrue("Bounds width must be > 0", deepBounds!!.width > 10f)
        assertTrue("Bounds height must be > 0", deepBounds.height > 10f)
    }

    @Test
    fun isValidThumbnailTarget_rejectsInvalidAndOffscreenBounds() {
        assertFalse(isValidThumbnailTarget(null, 1080f, 2400f))
        assertFalse(isValidThumbnailTarget(ThumbnailTargetBounds(Rect(0f, 0f, 0f, 0f)), 1080f, 2400f))
        assertFalse(isValidThumbnailTarget(ThumbnailTargetBounds(Rect(10f, 10f, 16f, 16f)), 1080f, 2400f))
        assertFalse(isValidThumbnailTarget(ThumbnailTargetBounds(Rect(Float.NaN, 10f, 200f, 200f)), 1080f, 2400f))
        assertFalse(isValidThumbnailTarget(ThumbnailTargetBounds(Rect(1200f, 100f, 1500f, 400f)), 1080f, 2400f))
        assertFalse(isValidThumbnailTarget(ThumbnailTargetBounds(Rect(20f, -400f, 300f, -10f)), 1080f, 2400f))

        assertTrue(isValidThumbnailTarget(ThumbnailTargetBounds(Rect(24f, 220f, 364f, 560f)), 1080f, 2400f))
        assertTrue(
            isValidThumbnailTarget(
                ThumbnailTargetBounds(Rect(24f, 180f, 364f, 520f)),
                containerWidthPx = 1080f,
                containerHeightPx = 2280f,
                containerOriginInRoot = Offset(0f, 120f)
            )
        )
    }

    @Test
    fun imageViewer_openingFromThumbnailAndBackButtonClose_useExactTargetContinuity() {
        val photos = listOf(photoItem(10), photoItem(11))
        val targetBounds = ThumbnailTargetBounds(Rect(24f, 220f, 364f, 560f), 28f)
        val hiddenEvents = mutableListOf<String?>()
        val resolvedKeys = mutableListOf<String>()
        var interactiveDismissCount = 0

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = photos,
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onInfo = {},
                    openingTarget = targetBounds,
                    onResolveThumbnailTarget = { key ->
                        resolvedKeys += key
                        targetBounds
                    },
                    onHiddenThumbnailKeyChanged = { hiddenEvents += it },
                    onInteractiveDismiss = { interactiveDismissCount++ }
                )
            }
        }
        composeTestRule.mainClock.advanceTimeBy(400)
        composeTestRule.waitForIdle()

        assertTrue("Opening must hide exact thumbnail key", photos[0].stableKey in hiddenEvents)
        assertNull("Opening completion must clear hidden thumbnail key", hiddenEvents.lastOrNull())

        composeTestRule.onNodeWithTag("image_viewer_back").performClick()
        composeTestRule.mainClock.advanceTimeBy(450)
        composeTestRule.waitForIdle()

        assertEquals(listOf(photos[0].stableKey), resolvedKeys)
        assertEquals(1, interactiveDismissCount)
        assertNull("Close completion must clear hidden thumbnail key", hiddenEvents.lastOrNull())
    }

    @Test
    fun imageViewer_externalMode_neverResolvesOrHidesThumbnail() {
        val externalPhoto = photoItem(99)
        var resolvedCalled = false
        var hiddenKeySet = false
        var backCalled = false

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = listOf(externalPhoto),
                    initialIndex = 0,
                    isExternal = true,
                    openingTarget = ThumbnailTargetBounds(Rect(24f, 220f, 364f, 560f), 28f),
                    onBack = { backCalled = true },
                    onShare = {},
                    onInfo = {},
                    onResolveThumbnailTarget = {
                        resolvedCalled = true
                        ThumbnailTargetBounds(Rect(24f, 220f, 364f, 560f), 28f)
                    },
                    onHiddenThumbnailKeyChanged = { if (it != null) hiddenKeySet = true }
                )
            }
        }
        composeTestRule.mainClock.advanceTimeBy(300)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("image_viewer_back").performClick()
        composeTestRule.waitForIdle()

        assertFalse("External files must never resolve thumbnail bounds", resolvedCalled)
        assertFalse("External files must never hide a gallery thumbnail", hiddenKeySet)
        assertTrue("External close must invoke onBack directly", backCalled)
    }

    @Test
    fun galleryScreen_videosTab_tracksBoundsAndResolvesTargets() {
        val videos = List(60) { idx ->
            FileItem(
                id = "vid_$idx",
                name = "VID_$idx.mp4",
                uri = Uri.parse("content://media/external/video/media/$idx"),
                path = null,
                sizeBytes = 5L * 1024L * 1024L,
                lastModifiedMillis = 1_700_000_000_000L - idx * 1000L,
                mimeType = "video/mp4",
                extension = "mp4",
                category = FileCategory.VIDEO,
                source = FileSource.MEDIA_STORE_VIDEO,
                durationMillis = 12_000L,
                width = 1920,
                height = 1080
            )
        }
        var ensureVisible: (suspend (String) -> Boolean)? = null
        val targets = mutableStateMapOf<String, ThumbnailTargetBounds>()
        var visibleResult: Boolean? = null
        var missingResult: Boolean? = null
        var scopeHolder: kotlinx.coroutines.CoroutineScope? = null

        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            scopeHolder = scope
            SlydeFixTheme {
                GalleryScreen(
                    images = emptyList(),
                    videos = videos,
                    favoriteUris = emptySet(),
                    permissions = StoragePermissionsState(hasMediaImages = true, hasMediaVideos = true),
                    defaultLayout = ViewLayout.GRID,
                    defaultSort = SortOption.DATE_DESC,
                    gridColumns = 3,
                    contentPadding = PaddingValues(0.dp),
                    initialTab = 1,
                    onRequestPermissions = {},
                    onOpenSearch = {},
                    onOpenImage = { _, _ -> },
                    onPlayVideo = {},
                    onToggleFavorite = {},
                    onGridColumnsChange = {},
                    onDeleteItems = {},
                    onShareItems = {},
                    onShowInfo = {},
                    onRenameItem = {},
                    onThumbnailTargetPositioned = { key, bounds -> targets[key] = bounds },
                    onThumbnailDisposed = { key -> targets.remove(key) },
                    onRegisterEnsureThumbnailVisible = { resolver -> ensureVisible = resolver }
                )
            }
        }
        composeTestRule.waitForIdle()
        assertNotNull("Gallery Videos tab must register ensureVisible resolver", ensureVisible)

        val firstKey = videos[0].stableKey
        assertNotNull("First video thumbnail bounds must be measured", targets[firstKey]?.rectInRoot)

        composeTestRule.runOnIdle {
            scopeHolder!!.launch {
                visibleResult = ensureVisible?.invoke(firstKey)
                missingResult = ensureVisible?.invoke("missing_vid_999")
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(true, visibleResult)
        assertEquals(false, missingResult)
    }
}
