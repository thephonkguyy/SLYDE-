package com.example

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.data.storage.MediaSourceFilterEngine
import com.example.data.storage.SafFolderScanResult
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.MediaSourceFolder
import com.example.model.MediaSourceKind
import com.example.ui.components.MediaSourcesBottomSheet
import com.example.ui.components.MediaSourcesTriggerChip
import com.example.ui.navigation.BottomNavTab
import com.example.ui.navigation.Routes
import com.example.ui.navigation.SlydeNavigator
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
class NavigationAndMediaSourcesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun imageItem(
        id: Long,
        bucket: String,
        path: String? = "/storage/emulated/0/DCIM/$bucket/IMG_$id.jpg",
        sizeBytes: Long = 1024L * 1024L,
        name: String = "IMG_$id.jpg",
        modifiedMillis: Long = 1_700_000_000_000L + id * 1000L,
        source: FileSource = FileSource.MEDIA_STORE_IMAGE,
        uriStr: String = "content://media/external/images/media/$id"
    ) = FileItem(
        id = "img_$id",
        name = name,
        uri = Uri.parse(uriStr),
        path = path,
        sizeBytes = sizeBytes,
        lastModifiedMillis = modifiedMillis,
        mimeType = "image/jpeg",
        extension = "jpg",
        category = FileCategory.IMAGE,
        source = source,
        bucketName = bucket
    )

    private fun videoItem(
        id: Long,
        bucket: String,
        path: String? = "/storage/emulated/0/Movies/$bucket/VID_$id.mp4",
        sizeBytes: Long = 10L * 1024L * 1024L,
        name: String = "VID_$id.mp4",
        modifiedMillis: Long = 1_700_000_000_000L + id * 1000L,
        source: FileSource = FileSource.MEDIA_STORE_VIDEO,
        uriStr: String = "content://media/external/video/media/$id"
    ) = FileItem(
        id = "vid_$id",
        name = name,
        uri = Uri.parse(uriStr),
        path = path,
        sizeBytes = sizeBytes,
        lastModifiedMillis = modifiedMillis,
        mimeType = "video/mp4",
        extension = "mp4",
        category = FileCategory.VIDEO,
        source = source,
        bucketName = bucket
    )

    private fun mountTestNavHost(startDestination: String = Routes.HOME): NavHostController {
        lateinit var controller: NavHostController
        val allRoutes = listOf(
            Routes.HOME, Routes.IMAGES, Routes.VIDEOS, Routes.FILES, Routes.SETTINGS,
            Routes.GALLERY, Routes.SWIPE_CLEANER, Routes.SEARCH, Routes.VAULT,
            Routes.VAULT_SETTINGS, Routes.CLEANUP, Routes.ANALYTICS, Routes.BIN,
            Routes.TRASH, Routes.DEVICE_MONITOR, Routes.NOTIFICATION_CENTER,
            Routes.NOTIFICATION_HISTORY
        )
        composeTestRule.setContent {
            val nav = rememberNavController()
            controller = nav
            NavHost(navController = nav, startDestination = startDestination) {
                allRoutes.forEach { route ->
                    composable(route) {}
                }
            }
        }
        composeTestRule.waitForIdle()
        return controller
    }

    // ─── PART 1: UNIFIED NAVIGATION ───────────────────────────────────────────

    @Test
    fun navigator_resolvesCorrectActiveTabAndStartRoute() {
        assertEquals(0, SlydeNavigator.resolveActiveTabIndex(Routes.HOME))
        assertEquals(1, SlydeNavigator.resolveActiveTabIndex(Routes.IMAGES))
        assertEquals(1, SlydeNavigator.resolveActiveTabIndex(Routes.GALLERY))
        assertEquals(2, SlydeNavigator.resolveActiveTabIndex(Routes.VIDEOS))
        assertEquals(3, SlydeNavigator.resolveActiveTabIndex(Routes.FILES))
        assertEquals(4, SlydeNavigator.resolveActiveTabIndex(Routes.SETTINGS))

        assertEquals(Routes.IMAGES, SlydeNavigator.resolveStartRoute(Routes.GALLERY))
        assertEquals(Routes.FILES, SlydeNavigator.resolveStartRoute(Routes.FILES))
        assertEquals(Routes.HOME, SlydeNavigator.resolveStartRoute("unknown_route"))

        assertTrue(Routes.GALLERY in SlydeNavigator.bottomBarVisibleRoutes)
        assertTrue(Routes.VIDEOS in SlydeNavigator.bottomBarVisibleRoutes)
        assertFalse(Routes.SWIPE_CLEANER in SlydeNavigator.bottomBarVisibleRoutes)
        assertFalse(Routes.VAULT in SlydeNavigator.bottomBarVisibleRoutes)
    }

    @Test
    fun navigator_switchingTabsAndRepeatedTaps_preventDuplicateBackStackEntries() {
        val nav = mountTestNavHost(startDestination = Routes.HOME)

        composeTestRule.runOnIdle { SlydeNavigator.navigateToTab(nav, Routes.HOME) }
        composeTestRule.waitForIdle()
        assertEquals(Routes.HOME, nav.currentDestination?.route)

        BottomNavTab.entries.forEach { tab ->
            composeTestRule.runOnIdle { SlydeNavigator.navigateToTab(nav, tab.route) }
            composeTestRule.waitForIdle()
            assertEquals(tab.route, nav.currentDestination?.route)
        }
        composeTestRule.runOnIdle { SlydeNavigator.navigateToTab(nav, Routes.SETTINGS) }
        composeTestRule.waitForIdle()
        val settingsCount = nav.currentBackStack.value.count { it.destination.route == Routes.SETTINGS }
        assertEquals(1, settingsCount)
    }

    @Test
    fun navigator_nonHomeStartDestination_switchesTabsCleanlyWithoutDuplicating() {
        val nav = mountTestNavHost(startDestination = Routes.IMAGES)
        composeTestRule.runOnIdle { SlydeNavigator.navigateToTab(nav, Routes.VIDEOS) }
        composeTestRule.waitForIdle()
        assertEquals(Routes.VIDEOS, nav.currentDestination?.route)
        composeTestRule.runOnIdle { SlydeNavigator.navigateToTab(nav, Routes.FILES) }
        composeTestRule.waitForIdle()
        assertEquals(Routes.FILES, nav.currentDestination?.route)
        composeTestRule.runOnIdle { SlydeNavigator.navigateToTab(nav, Routes.VIDEOS) }
        composeTestRule.waitForIdle()
        assertEquals(Routes.VIDEOS, nav.currentDestination?.route)
        val videosCount = nav.currentBackStack.value.count { it.destination.route == Routes.VIDEOS }
        assertEquals(1, videosCount)
    }

    @Test
    fun navigator_swipeCleanerAndVault_preventDuplicatesAndReturnToPreviousScreen() {
        val nav = mountTestNavHost(startDestination = Routes.HOME)
        composeTestRule.runOnIdle { SlydeNavigator.navigateToTab(nav, Routes.VIDEOS) }
        composeTestRule.waitForIdle()
        assertEquals(Routes.VIDEOS, nav.currentDestination?.route)

        // Open Swipe Cleaner twice -> single instance
        composeTestRule.runOnIdle {
            SlydeNavigator.navigateSingleTop(nav, Routes.SWIPE_CLEANER)
            SlydeNavigator.navigateSingleTop(nav, Routes.SWIPE_CLEANER)
        }
        composeTestRule.waitForIdle()
        assertEquals(1, nav.currentBackStack.value.count { it.destination.route == Routes.SWIPE_CLEANER })

        // Exit Swipe Cleaner -> returns to Player (Videos), NOT Home!
        composeTestRule.runOnIdle { SlydeNavigator.navigateBackSafely(nav) }
        composeTestRule.waitForIdle()
        assertEquals(Routes.VIDEOS, nav.currentDestination?.route)

        // Open Vault from Player -> exit returns to Player
        composeTestRule.runOnIdle {
            SlydeNavigator.navigateSingleTop(nav, Routes.VAULT)
            SlydeNavigator.navigateSingleTop(nav, Routes.VAULT)
        }
        composeTestRule.waitForIdle()
        assertEquals(1, nav.currentBackStack.value.count { it.destination.route == Routes.VAULT })
        composeTestRule.runOnIdle { SlydeNavigator.navigateBackSafely(nav) }
        composeTestRule.waitForIdle()
        assertEquals(Routes.VIDEOS, nav.currentDestination?.route)

        // Back safely from secondary route when stack exhausted falls back to HOME
        composeTestRule.runOnIdle {
            val popped = SlydeNavigator.navigateBackSafely(nav, fallbackRoute = Routes.HOME)
            assertTrue(popped)
        }
        composeTestRule.waitForIdle()
        assertEquals(Routes.HOME, nav.currentDestination?.route)
    }

    // ─── PART 2: PHOTO & VIDEO SOURCE FILTERS ─────────────────────────────────

    @Test
    fun sourceFilter_dynamicFolders_rankStandardNamesAndExcludeMissing() {
        val photos = listOf(
            imageItem(1, "ZebraAlbum"),
            imageItem(2, "Camera"),
            imageItem(3, "Screenshots"),
            imageItem(4, "WhatsApp Images"),
            imageItem(5, "Download"),
            imageItem(6, "Pictures")
        )
        val folders = MediaSourceFilterEngine.buildFoldersForKind(
            kind = MediaSourceKind.PHOTO,
            mediaStoreItems = photos,
            safScans = emptyMap(),
            customSafUris = emptySet(),
            excludedIds = emptySet()
        )
        // Telegram Images isn't on device -> MUST NOT be fabricated
        assertFalse(folders.any { it.displayName.contains("Telegram", ignoreCase = true) })
        assertEquals(
            listOf("Camera", "Pictures", "Screenshots", "Downloads", "WhatsApp Images", "ZebraAlbum"),
            folders.map { it.displayName }
        )
    }

    @Test
    fun sourceFilter_independentPhotoAndVideoExclusion_neverMixesTypes() {
        val photos = listOf(
            imageItem(1, "Camera", sizeBytes = 3_000_000),
            imageItem(2, "Download", sizeBytes = 2_000_000)
        )
        val videos = listOf(
            videoItem(10, "Camera", sizeBytes = 30_000_000),
            videoItem(11, "Download", sizeBytes = 20_000_000),
            videoItem(12, "Screen Recordings", sizeBytes = 50_000_000)
        )

        val excludedPhotos = setOf(MediaSourceFilterEngine.mediaStoreFolderId(MediaSourceKind.PHOTO, "Download"))
        val excludedVideos = setOf(MediaSourceFilterEngine.mediaStoreFolderId(MediaSourceKind.VIDEO, "Camera"))

        val filteredPhotos = MediaSourceFilterEngine.filterAndDeduplicate(
            MediaSourceKind.PHOTO, photos, emptyMap(), emptySet(), excludedPhotos
        )
        val filteredVideos = MediaSourceFilterEngine.filterAndDeduplicate(
            MediaSourceKind.VIDEO, videos, emptyMap(), emptySet(), excludedVideos
        )

        assertEquals(listOf("IMG_1.jpg"), filteredPhotos.map { it.name })
        assertEquals(listOf("VID_11.mp4", "VID_12.mp4"), filteredVideos.map { it.name })
    }

    @Test
    fun sourceFilter_safMixedFolder_deduplicatesAndHandlesEmptyAndRevokedPermissions() {
        val msPhoto = imageItem(1, "Camera", path = "/storage/emulated/0/DCIM/Camera/IMG_1.jpg", sizeBytes = 12345L, modifiedMillis = 1_700_000_000_000L)
        val safDupPhoto = imageItem(
            99, "Camera", path = null, sizeBytes = 12345L, name = "IMG_1.jpg",
            modifiedMillis = 1_700_000_000_000L, source = FileSource.SAF_DOCUMENT,
            uriStr = "content://com.android.externalstorage.documents/tree/primary%3ADCIM/document/primary%3ADCIM%2FCamera%2FIMG_1.jpg"
        )
        val safUniquePhoto = imageItem(
            100, "CustomPics", path = null, sizeBytes = 99999L, name = "UNIQUE.jpg",
            source = FileSource.SAF_DOCUMENT, uriStr = "content://saf/unique.jpg"
        )
        val safVideo = videoItem(
            101, "CustomPics", path = null, sizeBytes = 88888L, name = "CLIP.mp4",
            source = FileSource.SAF_DOCUMENT, uriStr = "content://saf/clip.mp4"
        )
        val safAudio = FileItem(
            id = "aud_1", name = "song.mp3", uri = Uri.parse("content://saf/song.mp3"), path = null,
            sizeBytes = 4000L, lastModifiedMillis = 1000L, mimeType = "audio/mpeg", extension = "mp3",
            category = FileCategory.AUDIO, source = FileSource.SAF_DOCUMENT
        )

        val scans = mapOf(
            "content://saf/mixed" to SafFolderScanResult(
                uriString = "content://saf/mixed", displayName = "MixedFolder", displayPath = "Internal Storage/MixedFolder",
                hasPermission = true, permissionRevoked = false,
                accessibleFiles = listOf(safDupPhoto, safUniquePhoto, safVideo, safAudio),
                totalIndexedBytes = 205232L
            ),
            "content://saf/empty" to SafFolderScanResult(
                uriString = "content://saf/empty", displayName = "EmptyFolder", displayPath = "Internal Storage/EmptyFolder",
                hasPermission = true, permissionRevoked = false,
                accessibleFiles = emptyList(), totalIndexedBytes = 0L
            ),
            "content://saf/revoked" to SafFolderScanResult(
                uriString = "content://saf/revoked", displayName = "RevokedFolder", displayPath = "Internal Storage/RevokedFolder",
                hasPermission = false, permissionRevoked = true,
                accessibleFiles = listOf(imageItem(200, "Revoked", uriStr = "content://saf/revoked/a.jpg")),
                totalIndexedBytes = 0L
            )
        )
        val customUris = scans.keys

        val photoFolders = MediaSourceFilterEngine.buildFoldersForKind(
            MediaSourceKind.PHOTO, listOf(msPhoto), scans, customUris, emptySet()
        )
        assertTrue("Empty folder must remain visible for management", photoFolders.any { it.displayName == "EmptyFolder" && it.itemCount == 0 })
        val revoked = photoFolders.first { it.displayName == "RevokedFolder" }
        assertTrue(revoked.permissionRevoked)
        assertFalse(revoked.isSelected)
        assertEquals(0, revoked.itemCount)

        val filteredPhotos = MediaSourceFilterEngine.filterAndDeduplicate(
            MediaSourceKind.PHOTO, listOf(msPhoto), scans, customUris, emptySet()
        )
        assertEquals("Duplicate photo, video, audio, and revoked items must be excluded", listOf("IMG_1.jpg", "UNIQUE.jpg"), filteredPhotos.map { it.name })

        val filteredVideos = MediaSourceFilterEngine.filterAndDeduplicate(
            MediaSourceKind.VIDEO, emptyList(), scans, customUris, emptySet()
        )
        assertEquals(listOf("CLIP.mp4"), filteredVideos.map { it.name })
    }

    @Test
    fun sourceFilter_largeCollection_handlesThousandsOfItemsWithAccurateCounts() {
        val photos = List(2000) { idx ->
            imageItem(idx.toLong(), bucket = if (idx % 2 == 0) "Camera" else "Screenshots", sizeBytes = 1000L)
        }
        val videos = List(1000) { idx ->
            videoItem(idx.toLong(), bucket = if (idx % 4 == 0) "Movies" else "WhatsApp Videos", sizeBytes = 5000L)
        }

        val excludedPhotos = setOf(MediaSourceFilterEngine.mediaStoreFolderId(MediaSourceKind.PHOTO, "Screenshots"))
        val filteredPhotos = MediaSourceFilterEngine.filterAndDeduplicate(
            MediaSourceKind.PHOTO, photos, emptyMap(), emptySet(), excludedPhotos
        )
        assertEquals(1000, filteredPhotos.size)
        assertEquals(1_000_000L, filteredPhotos.sumOf { it.sizeBytes })

        val filteredVideos = MediaSourceFilterEngine.filterAndDeduplicate(
            MediaSourceKind.VIDEO, videos, emptyMap(), emptySet(), emptySet()
        )
        assertEquals(1000, filteredVideos.size)
        assertEquals(5_000_000L, filteredVideos.sumOf { it.sizeBytes })
    }

    @Test
    fun mediaSourcesBottomSheet_switchesTabsAndTriggersActions() {
        val photoFolders = listOf(
            MediaSourceFolder("ms_photo:camera", "Camera", MediaSourceKind.PHOTO, false, 42, 80_000_000L, isSelected = true),
            MediaSourceFolder("saf_photo:revoked", "OldSD", MediaSourceKind.PHOTO, true, 0, 0L, safUriString = "content://old", permissionRevoked = true, isSelected = false)
        )
        val videoFolders = listOf(
            MediaSourceFolder("ms_video:movies", "Movies", MediaSourceKind.VIDEO, false, 8, 500_000_000L, isSelected = true)
        )
        var lastToggled: Pair<MediaSourceKind, String>? = null
        var selectAllKind: MediaSourceKind? = null
        var deselectAllKind: MediaSourceKind? = null
        var resetKind: MediaSourceKind? = null
        var addCustomKind: MediaSourceKind? = null
        var removedUri: String? = null

        composeTestRule.setContent {
            SlydeFixTheme {
                MediaSourcesBottomSheet(
                    initialKind = MediaSourceKind.PHOTO,
                    photoFolders = photoFolders,
                    videoFolders = videoFolders,
                    isRefreshing = false,
                    onDismiss = {},
                    onToggleFolder = { k, id -> lastToggled = k to id },
                    onSelectAll = { selectAllKind = it },
                    onDeselectAll = { deselectAllKind = it },
                    onReset = { resetKind = it },
                    onRefresh = {},
                    onAddCustomFolder = { addCustomKind = it },
                    onRemoveCustomFolder = { _, uri -> removedUri = uri }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Camera").assertIsDisplayed()
        composeTestRule.onNodeWithText("Permission revoked — re-add or remove").assertIsDisplayed()

        composeTestRule.onNodeWithTag("source_folder_ms_photo:camera").performClick()
        assertEquals(MediaSourceKind.PHOTO to "ms_photo:camera", lastToggled)

        composeTestRule.onNodeWithTag("remove_source_saf_photo:revoked").performClick()
        assertEquals("content://old", removedUri)

        composeTestRule.onNodeWithTag("media_sources_select_all").performClick()
        composeTestRule.onNodeWithTag("media_sources_deselect_all").performClick()
        composeTestRule.onNodeWithTag("media_sources_reset").performClick()
        composeTestRule.onNodeWithTag("media_sources_add_custom").performClick()

        assertEquals(MediaSourceKind.PHOTO, selectAllKind)
        assertEquals(MediaSourceKind.PHOTO, deselectAllKind)
        assertEquals(MediaSourceKind.PHOTO, resetKind)
        assertEquals(MediaSourceKind.PHOTO, addCustomKind)

        // Switch to Videos section inside sheet
        composeTestRule.onNodeWithText("Videos (1)").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Movies").assertIsDisplayed()
        composeTestRule.onNodeWithText("Add custom video folder").assertIsDisplayed()
    }

    @Test
    fun mediaSourcesTriggerChip_reflectsFilteredCount() {
        composeTestRule.setContent {
            SlydeFixTheme {
                MediaSourcesTriggerChip(
                    selectedCount = 2,
                    totalCount = 5,
                    onClick = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Sources (2/5)").assertIsDisplayed()
    }
}
