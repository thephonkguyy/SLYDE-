package com.example

import android.app.PendingIntent
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.storage.DeletionBatchProgress
import com.example.data.storage.DeletionBatchResult
import com.example.data.storage.DeletionProviderKind
import com.example.data.storage.DeletionStatus
import com.example.data.storage.FileDeletionManager
import com.example.data.storage.FileDeletionOutcome
import com.example.data.storage.MediaStoreConsentRequester
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.SwipeDecisionType
import com.example.model.ThemeMode
import com.example.model.toSwipeDecisionEntity
import com.example.ui.screens.BinScreen
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Fake Documents/SAF ContentProvider supporting normal delete, read-only flags, and SecurityException.
 */
class FakeSafProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val entry = entries[uri.toString()] ?: return null
        val cols = projection ?: arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_FLAGS
        )
        return MatrixCursor(cols).apply {
            val row: Array<Any?> = Array(cols.size) { idx ->
                when (cols[idx]) {
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID -> entry.docId
                    DocumentsContract.Document.COLUMN_FLAGS -> entry.flags
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME -> entry.name
                    else -> null
                }
            }
            addRow(row)
        }
    }

    override fun call(method: String, arg: String?, extras: android.os.Bundle?): android.os.Bundle? {
        if (method == "android:deleteDocument") {
            val docUri = extras?.getParcelable<Uri>("uri") ?: return null
            val entry = entries[docUri.toString()] ?: throw java.io.FileNotFoundException("Not found: $docUri")
            if (entry.throwSecurityOnDelete) throw SecurityException("Permission revoked for $docUri")
            if ((entry.flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) == 0) {
                throw UnsupportedOperationException("Delete not supported")
            }
            entries.remove(docUri.toString())
            return android.os.Bundle()
        }
        return super.call(method, arg, extras)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val entry = entries[uri.toString()] ?: return 0
        if (entry.throwSecurityOnDelete) throw SecurityException("Permission revoked for $uri")
        if ((entry.flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) == 0) return 0
        entries.remove(uri.toString())
        return 1
    }

    override fun getType(uri: Uri): String? = entries[uri.toString()]?.mimeType
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    data class Entry(
        val docId: String,
        val name: String,
        val mimeType: String,
        val flags: Int = DocumentsContract.Document.FLAG_SUPPORTS_DELETE,
        val throwSecurityOnDelete: Boolean = false
    )

    companion object {
        const val AUTHORITY = "com.example.test.saf.documents"
        val entries = mutableMapOf<String, Entry>()
        fun reset() = entries.clear()
    }
}

/**
 * Fake MediaStore ContentProvider that tracks rows, media_type, direct delete ability, and simulated post-consent survival.
 */
class FakeMediaStoreProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val entry = entries[uri.toString()] ?: return null
        val cols = projection ?: arrayOf(MediaStore.MediaColumns._ID)
        return MatrixCursor(cols).apply {
            val row: Array<Any?> = Array(cols.size) { idx ->
                when (cols[idx]) {
                    MediaStore.MediaColumns._ID -> entry.id
                    MediaStore.MediaColumns.IS_TRASHED -> if (entry.trashed) 1 else 0
                    MediaStore.Files.FileColumns.MEDIA_TYPE -> entry.mediaType
                    MediaStore.MediaColumns.DISPLAY_NAME -> entry.name
                    else -> null
                }
            }
            addRow(row)
        }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val entry = entries[uri.toString()] ?: return 0
        if (entry.throwSecurityOnDirectDelete) throw SecurityException("Scoped storage denied $uri")
        if (!entry.allowDirectDelete) return 0
        entries.remove(uri.toString())
        return 1
    }

    override fun getType(uri: Uri): String? = entries[uri.toString()]?.mimeType
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    data class Entry(
        val id: Long,
        val name: String,
        val mimeType: String,
        val mediaType: Int = MediaStore.Files.FileColumns.MEDIA_TYPE_NONE,
        val trashed: Boolean = false,
        val allowDirectDelete: Boolean = false,
        val throwSecurityOnDirectDelete: Boolean = true
    )

    companion object {
        val entries = mutableMapOf<String, Entry>()
        fun reset() = entries.clear()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FileDeletionManagerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FakeSafProvider.reset()
        FakeMediaStoreProvider.reset()

        Robolectric.buildContentProvider(FakeSafProvider::class.java).create(
            ProviderInfo().apply { authority = FakeSafProvider.AUTHORITY }
        )
        Robolectric.buildContentProvider(FakeMediaStoreProvider::class.java).create(
            ProviderInfo().apply { authority = MediaStore.AUTHORITY }
        )

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDir = kotlin.io.path.createTempDirectory("slyde_del_test_").toFile()
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    private fun fakePendingIntent(): PendingIntent {
        return PendingIntent.getActivity(
            context,
            42,
            Intent("com.example.TEST_CONSENT"),
            PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun makeLocalItem(name: String, ext: String, cat: FileCategory, content: String = "data"): Pair<File, FileItem> {
        val f = File(tempDir, name).apply { writeText(content) }
        val item = FileItem(
            id = f.absolutePath,
            name = name,
            uri = Uri.fromFile(f),
            path = f.absolutePath,
            sizeBytes = f.length().coerceAtLeast(1L),
            lastModifiedMillis = f.lastModified(),
            mimeType = "application/octet-stream",
            extension = ext,
            category = cat,
            source = FileSource.LOCAL_FILE
        )
        return f to item
    }

    @Test
    fun mixedLocalFilesAndApkAndArchivesDeleteSuccessfully() = runBlocking {
        val (jpg, jpgItem) = makeLocalItem("photo.jpg", "jpg", FileCategory.IMAGE, "img")
        val (mp4, mp4Item) = makeLocalItem("clip.mp4", "mp4", FileCategory.VIDEO, "vid")
        val (pdf, pdfItem) = makeLocalItem("doc.pdf", "pdf", FileCategory.DOCUMENT, "pdfdata")
        val (apk, apkItem) = makeLocalItem("installer.apk", "apk", FileCategory.APK, "apkdata")
        val (zip, zipItem) = makeLocalItem("archive.zip", "zip", FileCategory.ARCHIVE, "zipdata")
        val (docx, docxItem) = makeLocalItem("report.docx", "docx", FileCategory.DOCUMENT, "docxdata")

        val mgr = FileDeletionManager(context)
        val result = mgr.deleteBatch(listOf(jpgItem, mp4Item, pdfItem, apkItem, zipItem, docxItem))

        assertEquals(6, result.deletedCount)
        assertEquals(0, result.failedCount)
        assertEquals("6 files deleted successfully.", result.summaryMessage)
        assertFalse(jpg.exists())
        assertFalse(mp4.exists())
        assertFalse(pdf.exists())
        assertFalse(apk.exists())
        assertFalse(zip.exists())
        assertFalse(docx.exists())
    }

    @Test
    fun mixedMediaStoreBatchIsolatesRejectedApkAndPromotesAudioFileUri() = runBlocking {
        val imgUri = Uri.parse("content://media/external/images/media/101")
        val vidUri = Uri.parse("content://media/external/video/media/102")
        val audioFileUri = Uri.parse("content://media/external/file/103")
        val typedAudioUri = Uri.parse("content://media/external/audio/media/103")
        val apkFileUri = Uri.parse("content://media/external/file/104")

        FakeMediaStoreProvider.entries[imgUri.toString()] = FakeMediaStoreProvider.Entry(101, "pic.png", "image/png", MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE)
        FakeMediaStoreProvider.entries[vidUri.toString()] = FakeMediaStoreProvider.Entry(102, "clip.mov", "video/quicktime", MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)
        FakeMediaStoreProvider.entries[audioFileUri.toString()] = FakeMediaStoreProvider.Entry(103, "song.m4a", "audio/mp4", MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO)
        FakeMediaStoreProvider.entries[typedAudioUri.toString()] = FakeMediaStoreProvider.Entry(103, "song.m4a", "audio/mp4", MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO)
        FakeMediaStoreProvider.entries[apkFileUri.toString()] = FakeMediaStoreProvider.Entry(104, "app.apk", "application/vnd.android.package-archive", MediaStore.Files.FileColumns.MEDIA_TYPE_NONE)

        val requester = object : MediaStoreConsentRequester {
            override fun createDeleteRequest(resolver: ContentResolver, uris: List<Uri>): PendingIntent {
                // Simulate real Android 11+ behavior: rejects non-media file URIs
                if (uris.any { it.toString().contains("/file/") }) {
                    throw IllegalArgumentException("All requested items must be Media items")
                }
                return fakePendingIntent()
            }

            override fun createTrashRequest(resolver: ContentResolver, uris: List<Uri>, trashed: Boolean): PendingIntent {
                return fakePendingIntent()
            }
        }

        val mgr = FileDeletionManager(
            context = context,
            consentRequester = requester,
            sdkIntProvider = { Build.VERSION_CODES.TIRAMISU },
            hasAllFilesAccessProvider = { false }
        )

        val items = listOf(
            FileItem("101", "pic.png", imgUri, null, 2000L, 0L, "image/png", "png", FileCategory.IMAGE, FileSource.MEDIA_STORE_IMAGE, mediaStoreId = 101L),
            FileItem("102", "clip.mov", vidUri, null, 5000L, 0L, "video/quicktime", "mov", FileCategory.VIDEO, FileSource.MEDIA_STORE_VIDEO, mediaStoreId = 102L),
            FileItem("103", "song.m4a", audioFileUri, null, 3000L, 0L, "audio/mp4", "m4a", FileCategory.AUDIO, FileSource.MEDIA_STORE_FILE, mediaStoreId = 103L),
            FileItem("104", "app.apk", apkFileUri, null, 9000L, 0L, "application/vnd.android.package-archive", "apk", FileCategory.APK, FileSource.MEDIA_STORE_FILE, mediaStoreId = 104L)
        )

        val result = mgr.deleteBatch(items)

        // Crucial assertion: APK rejection did NOT poison the 3 valid media items!
        assertEquals(1, result.pendingConsentBatches.size)
        val batch = result.pendingConsentBatches.first()
        assertEquals(3, batch.items.size)
        assertEquals(typedAudioUri, batch.resolvedUrisByOriginal[audioFileUri.toString()])

        assertEquals(1, result.failedCount)
        val apkOutcome = result.failedOutcomes.first()
        assertEquals("app.apk", apkOutcome.item.name)
        assertEquals(DeletionStatus.NEEDS_PERMISSION, apkOutcome.status)
        assertTrue(apkOutcome.canRetry)

        // Simulate user approving consent: image + audio actually removed, video somehow still exists
        FakeMediaStoreProvider.entries.remove(imgUri.toString())
        FakeMediaStoreProvider.entries.remove(typedAudioUri.toString())
        FakeMediaStoreProvider.entries.remove(audioFileUri.toString())

        val verified = mgr.verifyConsentBatchResult(batch, approved = true)
        val merged = FileDeletionManager.mergeConsentOutcomes(result, batch.items, verified, emptyList())

        assertEquals(2, merged.deletedCount)
        assertEquals(2, merged.failedCount) // video still exists + APK needs permission
        assertEquals(5000L, merged.verifiedRecoveredBytes) // only pic.png (2000) + song.m4a (3000)
    }

    @Test
    fun safProviderHandlesDeletableReadOnlyAndRevokedPermissions() = runBlocking {
        val okUri = DocumentsContract.buildDocumentUri(FakeSafProvider.AUTHORITY, "doc_ok")
        val roUri = DocumentsContract.buildDocumentUri(FakeSafProvider.AUTHORITY, "doc_ro")
        val revUri = DocumentsContract.buildDocumentUri(FakeSafProvider.AUTHORITY, "doc_rev")

        FakeSafProvider.entries[okUri.toString()] = FakeSafProvider.Entry("doc_ok", "ok.pdf", "application/pdf", flags = DocumentsContract.Document.FLAG_SUPPORTS_DELETE)
        FakeSafProvider.entries[roUri.toString()] = FakeSafProvider.Entry("doc_ro", "ro.txt", "text/plain", flags = 0)
        FakeSafProvider.entries[revUri.toString()] = FakeSafProvider.Entry("doc_rev", "rev.mp3", "audio/mpeg", flags = DocumentsContract.Document.FLAG_SUPPORTS_DELETE, throwSecurityOnDelete = true)

        val mgr = FileDeletionManager(context)
        val result = mgr.deleteBatch(
            listOf(
                FileItem("1", "ok.pdf", okUri, null, 100L, 0L, "application/pdf", "pdf", FileCategory.DOCUMENT, FileSource.SAF_DOCUMENT),
                FileItem("2", "ro.txt", roUri, null, 100L, 0L, "text/plain", "txt", FileCategory.DOCUMENT, FileSource.SAF_DOCUMENT),
                FileItem("3", "rev.mp3", revUri, null, 100L, 0L, "audio/mpeg", "mp3", FileCategory.AUDIO, FileSource.SAF_DOCUMENT)
            )
        )

        assertEquals(1, result.deletedCount)
        assertEquals(2, result.failedCount)
        val roOutcome = result.outcomes.first { it.item.name == "ro.txt" }
        val revOutcome = result.outcomes.first { it.item.name == "rev.mp3" }
        assertEquals(DeletionStatus.READ_ONLY, roOutcome.status)
        assertFalse(roOutcome.canRetry)
        assertEquals(DeletionStatus.NEEDS_PERMISSION, revOutcome.status)
        assertTrue(revOutcome.canRetry)
    }

    @Test
    fun blocksInstalledAppsVaultAndProtectedPathsAndReconcilesMissing() = runBlocking {
        val pkgItem = FileItem("pkg", "Example App", Uri.parse("package:com.other.app"), null, 0L, 0L, "application/vnd.android.package-archive", "app", FileCategory.APK, FileSource.LOCAL_FILE)
        val vaultItem = FileItem("v1", "secret.senc", Uri.parse("file://${context.filesDir.absolutePath}/sylde_vault/blobs/secret.senc"), "${context.filesDir.absolutePath}/sylde_vault/blobs/secret.senc", 500L, 0L, "application/octet-stream", "senc", FileCategory.OTHER, FileSource.LOCAL_FILE)
        val sysItem = FileItem("s1", "cache.dat", Uri.parse("file:///storage/emulated/0/Android/data/com.other/cache.dat"), "/storage/emulated/0/Android/data/com.other/cache.dat", 500L, 0L, "application/octet-stream", "dat", FileCategory.OTHER, FileSource.LOCAL_FILE)
        val missingFile = File(tempDir, "gone.mp3")
        val missingItem = FileItem("m1", "gone.mp3", Uri.fromFile(missingFile), missingFile.absolutePath, 4096L, 0L, "audio/mpeg", "mp3", FileCategory.AUDIO, FileSource.LOCAL_FILE)

        val mgr = FileDeletionManager(context)
        val result = mgr.deleteBatch(listOf(pkgItem, vaultItem, sysItem, missingItem))

        assertEquals(DeletionStatus.INSTALLED_APP_REQUIRES_UNINSTALL, result.outcomes.first { it.item.name == "Example App" }.status)
        assertEquals(DeletionStatus.PROTECTED_PATH, result.outcomes.first { it.item.name == "secret.senc" }.status)
        assertEquals(DeletionStatus.PROTECTED_PATH, result.outcomes.first { it.item.name == "cache.dat" }.status)
        assertEquals(DeletionStatus.ALREADY_MISSING, result.outcomes.first { it.item.name == "gone.mp3" }.status)
        // Already-missing file must NOT inflate recovered bytes!
        assertEquals(0L, result.verifiedRecoveredBytes)

        val uninstallIntent = mgr.buildUninstallIntent(pkgItem)
        assertNotNull(uninstallIntent)
        assertEquals(Intent.ACTION_DELETE, uninstallIntent!!.action)
        assertEquals("package:com.other.app", uninstallIntent.dataString)
    }

    @Test
    fun roomTransactionalConsistencyPreservesKeepAndPendingOnPartialSuccess() = runBlocking {
        val dao = db.swipeDecisionDao()
        val (_, keepItem) = makeLocalItem("keep.jpg", "jpg", FileCategory.IMAGE)
        val (_, delItem) = makeLocalItem("del.jpg", "jpg", FileCategory.IMAGE)
        val (_, failItem) = makeLocalItem("fail.apk", "apk", FileCategory.APK)
        val (_, missItem) = makeLocalItem("miss.mp3", "mp3", FileCategory.AUDIO)

        dao.upsertAll(
            listOf(
                keepItem.toSwipeDecisionEntity(SwipeDecisionType.KEEP),
                delItem.toSwipeDecisionEntity(SwipeDecisionType.PENDING_DELETE),
                failItem.toSwipeDecisionEntity(SwipeDecisionType.PENDING_DELETE),
                missItem.toSwipeDecisionEntity(SwipeDecisionType.PENDING_DELETE)
            )
        )

        // Apply verified results (even accidentally passing keepItem must NOT overwrite KEEP!)
        dao.applyVerifiedDeletions(
            verifiedDeletedUris = listOf(delItem.uri.toString(), keepItem.uri.toString()),
            alreadyMissingUris = listOf(missItem.uri.toString()),
            deletedAtMillis = 123456L
        )

        val all = dao.getAllSnapshot().associateBy { it.uriString }
        assertEquals("KEEP", all[keepItem.uri.toString()]?.decision)
        assertEquals("DELETED", all[delItem.uri.toString()]?.decision)
        assertEquals("PENDING_DELETE", all[failItem.uri.toString()]?.decision)
        assertFalse(all.containsKey(missItem.uri.toString()))
    }

    @Test
    fun binScreenDisplaysProgressResultRetryAndDismissCorrectly() {
        val okItem = makeLocalItem("ok.jpg", "jpg", FileCategory.IMAGE).second
        val failItem = makeLocalItem("fail.apk", "apk", FileCategory.APK).second
        val result = DeletionBatchResult(
            outcomes = listOf(
                FileDeletionOutcome(okItem, DeletionProviderKind.LOCAL_FILE, DeletionStatus.DELETED, verifiedAbsent = true, recoveredBytes = 1024L),
                FileDeletionOutcome(
                    item = failItem,
                    providerKind = DeletionProviderKind.MEDIA_STORE_FILE,
                    status = DeletionStatus.NEEDS_PERMISSION,
                    reason = "Android Scoped Storage blocked deletion.",
                    requiredAction = "Grant All Files Access.",
                    canRetry = true
                )
            )
        )

        var retried = false
        var dismissed = false

        composeTestRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                BinScreen(
                    pendingRecords = emptyList(),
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
                    onPermanentlyDeleteItems = {},
                    onClearDeletedHistory = {},
                    deletionProgress = DeletionBatchProgress(4, 2, 1, 1, "fail.apk"),
                    deletionResult = result,
                    onRetryFailedDeletions = { retried = true },
                    onDismissDeletionResult = { dismissed = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bin_deletion_progress").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 file deleted. 1 file needs additional permission.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Android Scoped Storage blocked deletion.").assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("fail.apk")).fetchSemanticsNodes().size >= 2)
        composeTestRule.onNodeWithTag("bin_result_retry_button").performClick()
        assertTrue(retried)
        composeTestRule.onNodeWithTag("bin_result_dismiss_button").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun singleCancelledConsentMarksCancelledAndRemainsRetryable() = runBlocking {
        val imgUri = Uri.parse("content://media/external/images/media/201")
        FakeMediaStoreProvider.entries[imgUri.toString()] = FakeMediaStoreProvider.Entry(201, "cancel.jpg", "image/jpeg", MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE)

        val requester = object : MediaStoreConsentRequester {
            override fun createDeleteRequest(resolver: ContentResolver, uris: List<Uri>): PendingIntent = fakePendingIntent()
            override fun createTrashRequest(resolver: ContentResolver, uris: List<Uri>, trashed: Boolean): PendingIntent = fakePendingIntent()
        }
        val mgr = FileDeletionManager(context, requester, { Build.VERSION_CODES.TIRAMISU }, { false })
        val item = FileItem("201", "cancel.jpg", imgUri, null, 2000L, 0L, "image/jpeg", "jpg", FileCategory.IMAGE, FileSource.MEDIA_STORE_IMAGE, mediaStoreId = 201L)

        val initial = mgr.deleteBatch(listOf(item))
        val batch = initial.pendingConsentBatches.single()
        val verified = mgr.verifyConsentBatchResult(batch, approved = false)
        val merged = FileDeletionManager.mergeConsentOutcomes(initial, batch.items, verified, emptyList())

        assertEquals(0, merged.deletedCount)
        assertEquals(1, merged.cancelledCount)
        assertEquals("Deletion cancelled. 1 file remains in Pending.", merged.summaryMessage)
        assertTrue(merged.cancelledOutcomes.first().canRetry)
    }
}
