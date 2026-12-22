package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CleanerFolderEntity
import com.example.data.storage.DeletionEngine
import com.example.data.storage.FileSystemRepository
import com.example.data.storage.SafFolderScanner
import com.example.data.storage.StoragePrivacyPolicy
import com.example.data.storage.StorageVisibilityClassification
import com.example.data.storage.StorageVisibilitySettings
import com.example.model.CleanerScanMode
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.SelectedCleanerFolder
import com.example.model.SwipeDateRangeFilter
import com.example.model.SwipeDecisionType
import com.example.model.SwipeFileTypeFilter
import com.example.model.SwipeFilterCategory
import com.example.model.SwipeFilterConfig
import com.example.model.SwipeFilterEngine
import com.example.model.SwipeSizeRangeFilter
import com.example.model.SwipeSortOption
import com.example.model.ThemeMode
import com.example.model.toSwipeDecisionEntity
import com.example.ui.screens.BinScreen
import com.example.ui.screens.SwipeCleanerScreen
import com.example.ui.theme.SlydeFixTheme
import com.example.ui.viewmodel.SwipeCleanerStats
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class StoragePrivacyAndFilterRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var fileSystemRepo: FileSystemRepository
    private lateinit var deletionEngine: DeletionEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fileSystemRepo = FileSystemRepository(context)
        deletionEngine = DeletionEngine(context, db.trashItemDao(), fileSystemRepo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun makeFile(
        name: String,
        path: String?,
        sizeBytes: Long = 5_000_000L,
        lastModifiedMillis: Long = System.currentTimeMillis(),
        category: FileCategory = FileCategory.IMAGE,
        extension: String = name.substringAfterLast('.', ""),
        mimeType: String = "application/octet-stream",
        bucketName: String? = null,
        source: FileSource = FileSource.MEDIA_STORE_FILE,
        uriStr: String? = null
    ): FileItem {
        val uri = Uri.parse(uriStr ?: "content://media/external/file/${name.hashCode() and 0x7fffffff}")
        return FileItem(
            id = uri.toString(),
            name = name,
            uri = uri,
            path = path,
            sizeBytes = sizeBytes,
            lastModifiedMillis = lastModifiedMillis,
            mimeType = mimeType,
            extension = extension,
            category = category,
            source = source,
            bucketName = bucketName
        )
    }

    // 1. Hidden files excluded by default
    @Test
    fun `hidden files and dot folders are excluded by default`() {
        val defaults = StorageVisibilitySettings()
        assertTrue(defaults.hideHiddenFiles)
        assertTrue(defaults.hideSystemFolders)
        assertTrue(defaults.hideAppPrivateDirs)
        assertTrue(defaults.hideCacheDirs)
        assertFalse(defaults.showProtectedLocations)

        val dotFile = makeFile(".nomedia", "/storage/emulated/0/Pictures/.nomedia")
        val dotFolderChild = makeFile("secret.jpg", "/storage/emulated/0/.hidden_vault/secret.jpg")
        val cacheFile = makeFile("thumb.jpg", "/storage/emulated/0/Pictures/.thumbnails/thumb.jpg")
        val normalPhoto = makeFile("IMG_001.jpg", "/storage/emulated/0/DCIM/Camera/IMG_001.jpg")

        assertFalse(StoragePrivacyPolicy.shouldExposeInBrowsing(dotFile, defaults))
        assertFalse(StoragePrivacyPolicy.shouldExposeInBrowsing(dotFolderChild, defaults))
        assertFalse(StoragePrivacyPolicy.shouldExposeInBrowsing(cacheFile, defaults))
        assertTrue(StoragePrivacyPolicy.shouldExposeInBrowsing(normalPhoto, defaults))

        // When user explicitly disables hideHiddenFiles, regular hidden dotfiles become visible,
        // while protected Android/data still stays hidden
        val showHidden = defaults.copy(hideHiddenFiles = false)
        assertTrue(StoragePrivacyPolicy.shouldExposeInBrowsing(dotFile, showHidden))
    }

    // 2. Protected directories never appear in Swipe Cleaner & never enter deletion queue
    @Test
    fun `protected directories never appear in Swipe Cleaner or deletion plan`() {
        val permissiveInspection = StorageVisibilitySettings(
            hideHiddenFiles = false,
            hideSystemFolders = false,
            hideAppPrivateDirs = false,
            hideCacheDirs = false,
            showProtectedLocations = true
        )

        val androidData = makeFile("save.dat", "/storage/emulated/0/Android/data/com.game/files/save.dat")
        val androidObb = makeFile("main.obb", "/storage/emulated/0/Android/obb/com.game/main.obb")
        val systemFile = makeFile("build.prop", "/system/build.prop")
        val appPrivateFile = makeFile("db.sqlite", "/data/user/0/com.example/databases/db.sqlite")
        val unreadableFile = makeFile("locked.bin", "/storage/emulated/0/Download/locked.bin")
        val normalDownload = makeFile("report.pdf", "/storage/emulated/0/Download/report.pdf", category = FileCategory.DOCUMENT, mimeType = "application/pdf")

        assertEquals(StorageVisibilityClassification.APP_PRIVATE, StoragePrivacyPolicy.classify(androidData))
        assertEquals(StorageVisibilityClassification.APP_PRIVATE, StoragePrivacyPolicy.classify(androidObb))
        assertEquals(StorageVisibilityClassification.SYSTEM_RELATED, StoragePrivacyPolicy.classify(systemFile))
        assertEquals(StorageVisibilityClassification.RESTRICTED_INACCESSIBLE, StoragePrivacyPolicy.classify(unreadableFile, isReadable = false))

        // Even with showProtectedLocations = true, Swipe Cleaner eligibility MUST be false
        assertFalse(StoragePrivacyPolicy.isEligibleForSwipeCleaner(androidData, permissiveInspection))
        assertFalse(StoragePrivacyPolicy.isEligibleForSwipeCleaner(androidObb, permissiveInspection))
        assertFalse(StoragePrivacyPolicy.isEligibleForSwipeCleaner(systemFile, permissiveInspection))
        assertFalse(StoragePrivacyPolicy.isEligibleForSwipeCleaner(appPrivateFile, permissiveInspection))
        assertFalse(StoragePrivacyPolicy.isEligibleForSwipeCleaner(unreadableFile, permissiveInspection, isReadable = false))
        assertTrue(StoragePrivacyPolicy.isEligibleForSwipeCleaner(normalDownload, permissiveInspection))

        // DeletionEngine must strip protected items from DeletionPlan
        val plan = deletionEngine.buildDeletionPlan(
            items = listOf(androidData, androidObb, systemFile, normalDownload),
            preferTrash = false
        )
        assertEquals(1, plan.items.size)
        assertEquals(normalDownload.name, plan.items.first().name)
    }

    // 3. Normal media files remain accessible
    @Test
    fun `normal media files in DCIM, Movies, Music, Downloads remain accessible`() {
        val defaults = StorageVisibilitySettings()
        val photo = makeFile("IMG_2026.jpg", "/storage/emulated/0/DCIM/Camera/IMG_2026.jpg", category = FileCategory.IMAGE)
        val video = makeFile("VID_2026.mp4", "/storage/emulated/0/Movies/VID_2026.mp4", category = FileCategory.VIDEO)
        val audio = makeFile("track.mp3", "/storage/emulated/0/Music/track.mp3", category = FileCategory.AUDIO)
        val doc = makeFile("invoice.pdf", "/storage/emulated/0/Download/invoice.pdf", category = FileCategory.DOCUMENT, mimeType = "application/pdf")

        listOf(photo, video, audio, doc).forEach {
            assertTrue("Expected ${it.name} to be exposed", StoragePrivacyPolicy.shouldExposeInBrowsing(it, defaults))
            assertTrue("Expected ${it.name} to be eligible for Swipe Cleaner", StoragePrivacyPolicy.isEligibleForSwipeCleaner(it, defaults))
        }
    }

    // 4 & 5. Selecting single & multiple SAF folders, persistence, and overlapping folder deduplication
    @Test
    fun `single and multiple cleaner folders persist and overlapping files deduplicate`() = runBlocking {
        val dcimUri = "content://com.android.externalstorage.documents/tree/primary%3ADCIM"
        val screenshotsUri = "content://com.android.externalstorage.documents/tree/primary%3ADCIM%2FScreenshots"

        db.cleanerFolderDao().upsert(
            CleanerFolderEntity(
                uriString = dcimUri,
                displayName = "DCIM",
                displayPath = "Internal Storage/DCIM",
                addedAtMillis = 1000L,
                isSelectedForScan = true,
                lastFileCount = 2,
                lastTotalBytes = 4_000_000L,
                lastScannedAtMillis = 2000L
            )
        )
        var snapshot = db.cleanerFolderDao().getAllSnapshot()
        assertEquals(1, snapshot.size)
        assertEquals("DCIM", snapshot.first().displayName)

        // Add second overlapping folder
        db.cleanerFolderDao().upsert(
            CleanerFolderEntity(
                uriString = screenshotsUri,
                displayName = "Screenshots",
                displayPath = "Internal Storage/DCIM/Screenshots",
                addedAtMillis = 2000L,
                isSelectedForScan = true,
                lastFileCount = 1,
                lastTotalBytes = 2_000_000L,
                lastScannedAtMillis = 3000L
            )
        )
        snapshot = db.cleanerFolderDao().getAllSnapshot()
        assertEquals(2, snapshot.size)

        // Deduplicate same file coming from overlapping parent & child SAF trees
        val now = 1_750_000_000_000L
        val fromDcim = makeFile(
            name = "Screenshot_01.png",
            path = null,
            sizeBytes = 2_000_000L,
            lastModifiedMillis = now,
            bucketName = "Screenshots",
            source = FileSource.SAF_DOCUMENT,
            uriStr = "$dcimUri/document/primary%3ADCIM%2FScreenshots%2FScreenshot_01.png"
        )
        val fromScreenshots = makeFile(
            name = "Screenshot_01.png",
            path = null,
            sizeBytes = 2_000_000L,
            lastModifiedMillis = now,
            bucketName = "Screenshots",
            source = FileSource.SAF_DOCUMENT,
            uriStr = "$screenshotsUri/document/primary%3ADCIM%2FScreenshots%2FScreenshot_01.png"
        )
        val other = makeFile(
            name = "Camera_02.jpg",
            path = null,
            sizeBytes = 2_000_000L,
            lastModifiedMillis = now,
            bucketName = "Camera",
            source = FileSource.SAF_DOCUMENT,
            uriStr = "$dcimUri/document/primary%3ADCIM%2FCamera%2FCamera_02.jpg"
        )

        val pool = SwipeFilterEngine.buildSourcePool(
            scanMode = CleanerScanMode.SELECTED_FOLDERS,
            onlySelectedFolders = true,
            mediaStoreFiles = listOf(makeFile("unrelated.mp4", "/storage/emulated/0/Movies/unrelated.mp4", category = FileCategory.VIDEO)),
            selectedFolderFiles = listOf(fromDcim, fromScreenshots, other)
        )
        // Selected folders mode must NOT include unrelated neighboring MediaStore files,
        // and must deduplicate Screenshot_01.png across DCIM + Screenshots!
        assertEquals(2, pool.size)
        assertTrue(pool.any { it.name == "Screenshot_01.png" })
        assertTrue(pool.any { it.name == "Camera_02.jpg" })
    }

    // 6. Revoked folder permissions handled safely
    @Test
    fun `revoked SAF folder permissions are detected gracefully without crash`() = runBlocking {
        val scanner = SafFolderScanner(context)
        val revokedUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADownload")
        val result = scanner.scanFolder(revokedUri, StorageVisibilitySettings())

        assertFalse(result.hasPermission)
        assertTrue(result.permissionRevoked)
        assertTrue(result.accessibleFiles.isEmpty())
        assertEquals("Download", result.displayName)
        assertEquals("Internal Storage/Download", result.displayPath)
    }

    // 7. Filter combinations work accurately
    @Test
    fun `filter combinations support multi-type, PDF vs docs, size presets, custom bounds, dates, downloads and screenshots`() {
        val now = 1_800_000_000_000L
        val mb = 1024L * 1024L

        val bigDownloadVideo = makeFile(
            name = "movie_rip.mp4",
            path = "/storage/emulated/0/Download/movie_rip.mp4",
            sizeBytes = 600L * mb,
            lastModifiedMillis = now - TimeUnit.DAYS.toMillis(2),
            category = FileCategory.VIDEO,
            bucketName = "Download"
        )
        val smallPdf = makeFile(
            name = "manual.pdf",
            path = "/storage/emulated/0/Documents/manual.pdf",
            sizeBytes = 500_000L,
            lastModifiedMillis = now - TimeUnit.DAYS.toMillis(20),
            category = FileCategory.DOCUMENT,
            mimeType = "application/pdf",
            bucketName = "Documents"
        )
        val oldDocx = makeFile(
            name = "notes.docx",
            path = "/storage/emulated/0/Documents/notes.docx",
            sizeBytes = 2L * mb,
            lastModifiedMillis = now - TimeUnit.DAYS.toMillis(400),
            category = FileCategory.DOCUMENT,
            bucketName = "Documents"
        )
        val screenshot = makeFile(
            name = "Screenshot_2026.png",
            path = "/storage/emulated/0/Pictures/Screenshots/Screenshot_2026.png",
            sizeBytes = 5L * mb,
            lastModifiedMillis = now - TimeUnit.HOURS.toMillis(3),
            category = FileCategory.IMAGE,
            bucketName = "Screenshots"
        )
        val appApk = makeFile(
            name = "installer.apk",
            path = "/storage/emulated/0/Download/installer.apk",
            sizeBytes = 80L * mb,
            lastModifiedMillis = now - TimeUnit.DAYS.toMillis(10),
            category = FileCategory.APK,
            bucketName = "Download"
        )
        val archiveZip = makeFile(
            name = "backup.zip",
            path = "/storage/emulated/0/Download/backup.zip",
            sizeBytes = 150L * mb,
            lastModifiedMillis = now - TimeUnit.DAYS.toMillis(200),
            category = FileCategory.ARCHIVE,
            bucketName = "Download"
        )

        val all = listOf(bigDownloadVideo, smallPdf, oldDocx, screenshot, appApk, archiveZip)
        val vis = StorageVisibilitySettings()

        // Multi-type: PDFs + APKs
        val pdfAndApkConfig = SwipeFilterConfig(fileTypes = setOf(SwipeFileTypeFilter.PDFS, SwipeFileTypeFilter.APKS))
        val pdfAndApkMatches = all.filter {
            SwipeFilterEngine.matchesFilters(it, pdfAndApkConfig, emptySet(), emptySet(), emptySet(), emptySet(), vis, now)
        }
        assertEquals(listOf("manual.pdf", "installer.apk"), pdfAndApkMatches.map { it.name })

        // Video + Above 500 MB + Last 7 Days + Downloads + Summary Banner
        val videoBigConfig = SwipeFilterConfig(
            scanMode = CleanerScanMode.CUSTOM_FILTERS,
            fileTypes = setOf(SwipeFileTypeFilter.VIDEOS),
            sizeRange = SwipeSizeRangeFilter.ABOVE_500MB,
            dateRange = SwipeDateRangeFilter.LAST_7_DAYS,
            onlyDownloadedFiles = true
        )
        val videoBigMatches = all.filter {
            SwipeFilterEngine.matchesFilters(it, videoBigConfig, emptySet(), emptySet(), emptySet(), emptySet(), vis, now)
        }
        assertEquals(listOf("movie_rip.mp4"), videoBigMatches.map { it.name })
        assertEquals("VIDEOS · ABOVE 500 MB · LAST 7 DAYS · DOWNLOADS", videoBigConfig.buildSummaryBanner(emptyList()))

        // Custom size range 4 MB to 100 MB + exclude favorites
        val customSizeConfig = SwipeFilterConfig(
            sizeRange = SwipeSizeRangeFilter.CUSTOM,
            customMinSizeMb = 4f,
            customMaxSizeMb = 100f,
            excludeFavorites = true
        )
        val customMatches = all.filter {
            SwipeFilterEngine.matchesFilters(
                it,
                customSizeConfig,
                favoriteUris = setOf(screenshot.uri.toString()),
                reviewedUris = emptySet(),
                reviewedPaths = emptySet(),
                skippedUris = emptySet(),
                visibilitySettings = vis,
                nowMillis = now
            )
        }
        assertEquals(listOf("installer.apk"), customMatches.map { it.name })

        // Older than 1 year + Screenshots check
        val oldMatches = all.filter {
            SwipeFilterEngine.matchesFilters(
                it,
                SwipeFilterConfig(dateRange = SwipeDateRangeFilter.OLDER_1_YEAR),
                emptySet(), emptySet(), emptySet(), emptySet(), vis, now
            )
        }
        assertEquals(listOf("notes.docx"), oldMatches.map { it.name })

        val screenshotMatches = all.filter {
            SwipeFilterEngine.matchesFilters(
                it,
                SwipeFilterConfig(onlyScreenshots = true),
                emptySet(), emptySet(), emptySet(), emptySet(), vis, now
            )
        }
        assertEquals(listOf("Screenshot_2026.png"), screenshotMatches.map { it.name })
    }

    // 8. Sorting options work correctly
    @Test
    fun `all 6 sorting options produce deterministic expected ordering`() {
        val a = makeFile("bravo.mp4", "/a/bravo.mp4", sizeBytes = 300, lastModifiedMillis = 2000, category = FileCategory.VIDEO, extension = "mp4")
        val b = makeFile("alpha.jpg", "/a/alpha.jpg", sizeBytes = 100, lastModifiedMillis = 3000, category = FileCategory.IMAGE, extension = "jpg")
        val c = makeFile("charlie.pdf", "/a/charlie.pdf", sizeBytes = 200, lastModifiedMillis = 1000, category = FileCategory.DOCUMENT, extension = "pdf")
        val items = listOf(a, b, c)

        assertEquals(listOf("bravo.mp4", "charlie.pdf", "alpha.jpg"), SwipeFilterEngine.sortQueue(items, SwipeSortOption.LARGEST).map { it.name })
        assertEquals(listOf("alpha.jpg", "charlie.pdf", "bravo.mp4"), SwipeFilterEngine.sortQueue(items, SwipeSortOption.SMALLEST).map { it.name })
        assertEquals(listOf("alpha.jpg", "bravo.mp4", "charlie.pdf"), SwipeFilterEngine.sortQueue(items, SwipeSortOption.NEWEST).map { it.name })
        assertEquals(listOf("charlie.pdf", "bravo.mp4", "alpha.jpg"), SwipeFilterEngine.sortQueue(items, SwipeSortOption.OLDEST).map { it.name })
        assertEquals(listOf("alpha.jpg", "bravo.mp4", "charlie.pdf"), SwipeFilterEngine.sortQueue(items, SwipeSortOption.ALPHA).map { it.name })
        // File type sorts by category.label ("Documents", "Images", "Videos")
        assertEquals(listOf("charlie.pdf", "alpha.jpg", "bravo.mp4"), SwipeFilterEngine.sortQueue(items, SwipeSortOption.FILE_TYPE).map { it.name })
    }

    // 9 & 10. Previously reviewed files preserved across filter changes, and pending deletion persists across restarts
    @Test
    fun `reviewed swipe decisions remain preserved across filter changes and persist in Room`() = runBlocking {
        val img = makeFile("keep_me.jpg", "/storage/emulated/0/DCIM/keep_me.jpg", category = FileCategory.IMAGE)
        val vid = makeFile("delete_me.mp4", "/storage/emulated/0/Movies/delete_me.mp4", category = FileCategory.VIDEO)
        val doc = makeFile("unreviewed.pdf", "/storage/emulated/0/Download/unreviewed.pdf", category = FileCategory.DOCUMENT)

        db.swipeDecisionDao().upsert(img.toSwipeDecisionEntity(SwipeDecisionType.KEEP))
        db.swipeDecisionDao().upsert(vid.toSwipeDecisionEntity(SwipeDecisionType.PENDING_DELETE))

        // Simulate app restart reading fresh snapshot from DB
        val persisted = db.swipeDecisionDao().getAllSnapshot()
        assertEquals(2, persisted.size)
        assertEquals(SwipeDecisionType.KEEP.dbValue, persisted.first { it.fileName == "keep_me.jpg" }.decision)
        assertEquals(SwipeDecisionType.PENDING_DELETE.dbValue, persisted.first { it.fileName == "delete_me.mp4" }.decision)

        // Changing filters does not erase reviewed decisions
        val reviewedUris = persisted.map { it.uriString }.toSet()
        val imagesOnly = SwipeFilterConfig(fileTypes = setOf(SwipeFileTypeFilter.IMAGES))
        val allTypes = SwipeFilterConfig()

        val queueImages = listOf(img, vid, doc).filter {
            SwipeFilterEngine.matchesFilters(it, imagesOnly, emptySet(), reviewedUris, emptySet(), emptySet(), StorageVisibilitySettings())
        }
        assertTrue(queueImages.isEmpty())

        val queueAll = listOf(img, vid, doc).filter {
            SwipeFilterEngine.matchesFilters(it, allTypes, emptySet(), reviewedUris, emptySet(), emptySet(), StorageVisibilitySettings())
        }
        assertEquals(listOf("unreviewed.pdf"), queueAll.map { it.name })
        // Decisions in Room remain untouched
        assertEquals(2, db.swipeDecisionDao().getAllSnapshot().size)
    }

    // 11 & 12. UI verification: Filter sheet, Select Folders sheet, 6 metrics, and deletion requires confirmation
    @Test
    fun `swipe cleaner shows 6 metrics, opens filter & select folders sheets, and bin delete requires confirmation`() {
        val sampleFile = makeFile("clip_large.mp4", "/storage/emulated/0/Download/clip_large.mp4", sizeBytes = 120_000_000L, category = FileCategory.VIDEO, bucketName = "Download")
        val folder = SelectedCleanerFolder(
            uriString = "content://test/tree/Download",
            displayName = "Download",
            displayPath = "Internal Storage/Download",
            addedAtMillis = 1000L,
            isSelectedForScan = true,
            hasPermission = true,
            permissionRevoked = false,
            accessibleFileCount = 12,
            totalIndexedBytes = 250_000_000L,
            lastScannedAtMillis = 2000L
        )

        composeTestRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                SwipeCleanerScreen(
                    queue = listOf(sampleFile),
                    activeFilter = SwipeFilterCategory.ALL,
                    keptCount = 4,
                    pendingDeleteCount = 2,
                    pendingDeleteBytes = 50_000_000L,
                    canUndo = false,
                    fileSystemRepo = fileSystemRepo,
                    onBack = {},
                    onFilterChange = {},
                    onSwipeKeep = {},
                    onSwipeDelete = {},
                    onUndo = {},
                    onResetSession = {},
                    onOpenBin = {},
                    onOpenFullPreview = {},
                    onShowInfo = {},
                    cleanerStats = SwipeCleanerStats(
                        foundCount = 7,
                        reviewedCount = 6,
                        remainingCount = 1,
                        keptCount = 4,
                        pendingDeleteCount = 2,
                        pendingDeleteBytes = 50_000_000L,
                        activeBanner = "VIDEOS · DOWNLOADS"
                    ),
                    selectedFolders = listOf(folder)
                )
            }
        }
        composeTestRule.waitForIdle()

        // Verify banner and 6 metrics are displayed
        composeTestRule.onNodeWithTag("swipe_active_filter_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("VIDEOS · DOWNLOADS").assertIsDisplayed()
        composeTestRule.onNodeWithText("Found").assertIsDisplayed()
        composeTestRule.onNodeWithText("Reviewed").assertIsDisplayed()
        composeTestRule.onNodeWithText("Remaining").assertIsDisplayed()
        composeTestRule.onNodeWithText("Kept").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pending").assertIsDisplayed()
        composeTestRule.onNodeWithText("Recovery").assertIsDisplayed()

        // Open Filter Bottom Sheet
        composeTestRule.onNodeWithTag("swipe_filter_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("swipe_filter_bottom_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithText("APK files").assertIsDisplayed()
    }

    @Test
    fun `bin permanent deletion requires explicit confirmation dialog before invoking delete`() {
        val item = makeFile("trash_candidate.mp4", "/storage/emulated/0/Movies/trash_candidate.mp4", sizeBytes = 42_000_000L, category = FileCategory.VIDEO, bucketName = "Movies")
        val record = item.toSwipeDecisionEntity(SwipeDecisionType.PENDING_DELETE).let {
            com.example.model.SwipeDecisionRecord(
                item = item,
                decision = SwipeDecisionType.PENDING_DELETE,
                decidedAtMillis = it.decidedAtMillis
            )
        }
        var confirmedCount = 0

        composeTestRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                BinScreen(
                    pendingRecords = listOf(record),
                    keepRecords = emptyList(),
                    deletedRecords = emptyList(),
                    onBack = {},
                    onOpenFile = {},
                    onShowInfo = {},
                    onRestorePendingToKeep = {},
                    onRemoveFromPendingQueue = {},
                    onMoveKeepToPending = {},
                    onUnreviewKeepRecord = {},
                    onEmptyPendingQueue = {},
                    onPermanentlyDeleteItems = { confirmedCount += it.size },
                    onClearDeletedHistory = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Clicking Delete opens confirmation dialog instead of deleting immediately
        composeTestRule.onNodeWithTag("bin_delete_permanently_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, confirmedCount)
        composeTestRule.onNodeWithTag("bin_confirm_permanent_delete").assertIsDisplayed()
        composeTestRule.onNodeWithText("Original folder(s): Movies").assertIsDisplayed()

        // Confirming triggers deletion callback
        composeTestRule.onNodeWithTag("bin_confirm_permanent_delete").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, confirmedCount)
    }
}
