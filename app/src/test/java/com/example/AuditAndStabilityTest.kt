package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackEntity
import com.example.data.media.SubtitleCue
import com.example.data.media.SubtitleSyncParser
import com.example.data.storage.DocumentParsers
import com.example.data.storage.FileSystemRepository
import com.example.data.storage.OfficeDocumentContent
import com.example.data.storage.StoragePrivacyPolicy
import com.example.data.storage.StorageVisibilityClassification
import com.example.data.storage.StorageVisibilitySettings
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditAndStabilityTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun formatDateAndDateTime_threadLocalIsThreadSafeUnderConcurrency() {
        val sampleMillis = 1_735_689_600_000L // 2025-01-01 00:00:00 UTC
        val expectedShort = FileFormatUtils.formatDate(sampleMillis)
        val expectedFull = FileFormatUtils.formatDateTime(sampleMillis)
        assertFalse(expectedShort.isBlank())
        assertFalse(expectedFull.isBlank())
        assertEquals("Unknown date", FileFormatUtils.formatDate(0L))
        assertEquals("Unknown date", FileFormatUtils.formatDateTime(-10L))

        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (0 until 8).map { threadIdx ->
                Callable {
                    repeat(200) { iter ->
                        val offsetMillis = sampleMillis + ((threadIdx * 31L + iter) * 86_400_000L)
                        val s = FileFormatUtils.formatDate(offsetMillis)
                        val f = FileFormatUtils.formatDateTime(offsetMillis)
                        assertTrue(s.isNotBlank() && s != "Unknown date")
                        assertTrue(f.isNotBlank() && f != "Unknown date")
                        assertEquals(expectedShort, FileFormatUtils.formatDate(sampleMillis))
                        assertEquals(expectedFull, FileFormatUtils.formatDateTime(sampleMillis))
                    }
                }
            }
            pool.invokeAll(tasks).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun documentParsers_skipBinaryMediaInsideOoxmlAndEpub() {
        val docxBytes = buildZipBytes(
            "word/media/large_photo.png" to ByteArray(64 * 1024) { 0x5A },
            "word/embeddings/chart.bin" to ByteArray(16 * 1024) { 0x3C },
            "word/document.xml" to """
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:body>
                    <w:p><w:r><w:t>Audit Verified Paragraph</w:t></w:r></w:p>
                  </w:body>
                </w:document>
            """.trimIndent().toByteArray(Charsets.UTF_8)
        )
        val docResult = DocumentParsers.parseOfficeOoxmlStream(ByteArrayInputStream(docxBytes), "docx")
        assertTrue(docResult is OfficeDocumentContent.WordDoc)
        val word = docResult as OfficeDocumentContent.WordDoc
        assertTrue(word.paragraphs.any { it.contains("Audit Verified Paragraph") })

        val epubBytes = buildZipBytes(
            "META-INF/container.xml" to """
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
            """.trimIndent().toByteArray(Charsets.UTF_8),
            "OEBPS/content.opf" to """
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>SLYDE Manual</dc:title>
                    <dc:creator>Local Author</dc:creator>
                  </metadata>
                  <manifest>
                    <item id="ch1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="img1" href="images/cover.jpg" media-type="image/jpeg"/>
                  </manifest>
                  <spine>
                    <itemref idref="ch1"/>
                  </spine>
                </package>
            """.trimIndent().toByteArray(Charsets.UTF_8),
            "OEBPS/images/cover.jpg" to ByteArray(64 * 1024) { 0x7F },
            "OEBPS/fonts/body.ttf" to ByteArray(32 * 1024) { 0x11 },
            "OEBPS/chapter1.xhtml" to """
                <html><head><title>Introduction</title></head><body><p>Hello from chapter one.</p></body></html>
            """.trimIndent().toByteArray(Charsets.UTF_8)
        )
        val book = DocumentParsers.parseEpubStream(ByteArrayInputStream(epubBytes), "manual.epub")
        assertEquals("SLYDE Manual", book.title)
        assertEquals("Local Author", book.author)
        assertEquals(1, book.chapters.size)
        assertTrue(book.chapters.first().textContent.contains("Hello from chapter one."))
    }

    @Test
    fun fileSystemRepository_blocksTraversalNamesAndSelfDescendantFolderCopy() = runBlocking {
        val repo = FileSystemRepository(context())
        val sandboxRoot = File(context().cacheDir, "fs_audit_test_${System.nanoTime()}")
        sandboxRoot.mkdirs()
        try {
            val badNames = listOf(".", "..", "foo/bar", "foo\\bar", "bad\u0000name", "   ")
            for (bad in badNames) {
                assertTrue("Expected createFolder failure for '$bad'", repo.createFolder(sandboxRoot.absolutePath, bad).isFailure)
            }

            val folderA = repo.createFolder(sandboxRoot.absolutePath, "FolderA").getOrThrow()
            val nestedChild = repo.createFolder(folderA.absolutePath, "Child").getOrThrow()
            val dummyFile = File(folderA, "note.txt").apply { writeText("hello") }

            val dummyItem = FileItem(
                id = dummyFile.absolutePath,
                uri = Uri.fromFile(dummyFile),
                name = dummyFile.name,
                path = dummyFile.absolutePath,
                sizeBytes = dummyFile.length(),
                lastModifiedMillis = dummyFile.lastModified(),
                mimeType = "text/plain",
                extension = "txt",
                category = FileCategory.DOCUMENT,
                source = FileSource.LOCAL_FILE
            )
            for (bad in badNames) {
                assertTrue("Expected renameItem failure for '$bad'", repo.renameItem(dummyItem, bad).isFailure)
            }

            val folderItem = FileItem(
                id = folderA.absolutePath,
                uri = Uri.fromFile(folderA),
                name = folderA.name,
                path = folderA.absolutePath,
                sizeBytes = 0L,
                lastModifiedMillis = folderA.lastModified(),
                mimeType = "vnd.android.document/directory",
                extension = "",
                category = FileCategory.FOLDER,
                isDirectory = true,
                source = FileSource.LOCAL_FILE
            )
            // Moving or copying folderA into itself or nestedChild must fail cleanly
            assertTrue(repo.copyOrMoveFile(folderItem, folderA.absolutePath, move = false).isFailure)
            assertTrue(repo.copyOrMoveFile(folderItem, nestedChild.absolutePath, move = true).isFailure)

            // Moving folderA into its current parent is blocked
            val sameParentRes = repo.copyOrMoveFile(folderItem, sandboxRoot.absolutePath, move = true)
            assertTrue(sameParentRes.isFailure)
            assertTrue(dummyFile.exists())
        } finally {
            sandboxRoot.deleteRecursively()
        }
    }

    @Test
    fun subtitleSyncParser_binarySearchHandlesGapsOverlapsAndOffsets() {
        val cues = listOf(
            SubtitleCue(1_000L, 4_000L, "Long cue"),
            SubtitleCue(2_500L, 3_500L, "Inner overlapping cue"),
            SubtitleCue(6_000L, 8_000L, "Third cue")
        )

        assertNull(SubtitleSyncParser.activeCueText(emptyList(), 2_000L, 0L))
        assertNull(SubtitleSyncParser.activeCueText(cues, 500L, 0L))
        assertEquals("Long cue", SubtitleSyncParser.activeCueText(cues, 1_000L, 0L))
        assertEquals("Long cue", SubtitleSyncParser.activeCueText(cues, 2_000L, 0L))
        // Inside overlap, earliest active cue matches backward scan
        assertEquals("Inner overlapping cue", SubtitleSyncParser.activeCueText(cues, 3_000L, 0L))
        // Gap between 4001..5999
        assertNull(SubtitleSyncParser.activeCueText(cues, 5_000L, 0L))
        // Positive offset shifts playback earlier relative to cue timestamps (adjusted = position - offset)
        assertEquals("Third cue", SubtitleSyncParser.activeCueText(cues, 7_500L, 1_000L)) // adjusted = 6500
        assertNull(SubtitleSyncParser.activeCueText(cues, 7_500L, 2_000L)) // adjusted = 5500 (gap)
    }

    @Test
    fun storagePrivacyPolicy_parsesEncodedSafAndDotLocationsAccurately() {
        val safAndroidData = FileItem(
            id = "saf-1",
            uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fdata%2Fcom.whatsapp%2Fcache%2Fimg.jpg"),
            name = "img.jpg",
            path = null,
            sizeBytes = 1024L,
            lastModifiedMillis = 1_700_000_000_000L,
            mimeType = "image/jpeg",
            extension = "jpg",
            category = FileCategory.IMAGE,
            source = FileSource.SAF_DOCUMENT
        )
        assertEquals(StorageVisibilityClassification.APP_PRIVATE, StoragePrivacyPolicy.classify(safAndroidData))
        assertTrue(StoragePrivacyPolicy.isProtectedLocation(safAndroidData))
        assertFalse(StoragePrivacyPolicy.shouldExposeInBrowsing(safAndroidData, StorageVisibilitySettings()))
        assertFalse(StoragePrivacyPolicy.isEligibleForSwipeCleaner(safAndroidData, StorageVisibilitySettings()))

        val dotFolderItem = FileItem(
            id = "dot-1",
            uri = Uri.parse("file:///storage/emulated/0/.secret/photo.png"),
            name = "photo.png",
            path = "/storage/emulated/0/.secret/photo.png",
            sizeBytes = 2048L,
            lastModifiedMillis = 1_700_000_000_000L,
            mimeType = "image/png",
            extension = "png",
            category = FileCategory.IMAGE,
            source = FileSource.LOCAL_FILE
        )
        assertEquals(StorageVisibilityClassification.HIDDEN_DOT, StoragePrivacyPolicy.classify(dotFolderItem))
        assertFalse(StoragePrivacyPolicy.shouldExposeInBrowsing(dotFolderItem, StorageVisibilitySettings(hideHiddenFiles = true)))
        assertTrue(StoragePrivacyPolicy.shouldExposeInBrowsing(dotFolderItem, StorageVisibilitySettings(hideHiddenFiles = false)))

        val normalPhoto = FileItem(
            id = "ms-42",
            uri = Uri.parse("content://media/external/images/media/42"),
            name = "IMG_0042.jpg",
            path = "/storage/emulated/0/DCIM/Camera/IMG_0042.jpg",
            sizeBytes = 4096L,
            lastModifiedMillis = 1_700_000_000_000L,
            mimeType = "image/jpeg",
            extension = "jpg",
            category = FileCategory.IMAGE,
            source = FileSource.MEDIA_STORE_IMAGE
        )
        assertEquals(StorageVisibilityClassification.ACCESSIBLE, StoragePrivacyPolicy.classify(normalPhoto))
        assertTrue(StoragePrivacyPolicy.isEligibleForSwipeCleaner(normalPhoto, StorageVisibilitySettings()))
    }

    @Test
    fun appDatabase_migration5To6AddsIndicesAndDeletePlaylistWithTracksIsAtomic() = runBlocking {
        val dbName = "audit_migration_5_6_${System.nanoTime()}.db"
        val dbFile = context().getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Seed an exact v5 SQLite database without the v6 indices
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            rawDb.execSQL("CREATE TABLE `recent_files` (`uriString` TEXT NOT NULL PRIMARY KEY, `name` TEXT NOT NULL, `path` TEXT, `sizeBytes` INTEGER NOT NULL, `mimeType` TEXT NOT NULL, `extension` TEXT NOT NULL, `categoryName` TEXT NOT NULL, `sourceName` TEXT NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `durationMillis` INTEGER NOT NULL, `accessedAtMillis` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `trash_items` (`id` TEXT NOT NULL PRIMARY KEY, `originalName` TEXT NOT NULL, `originalPath` TEXT NOT NULL, `trashFilePath` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `mimeType` TEXT NOT NULL, `extension` TEXT NOT NULL, `categoryName` TEXT NOT NULL, `originalModifiedMillis` INTEGER NOT NULL, `trashedAtMillis` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `saved_folders` (`uriString` TEXT NOT NULL PRIMARY KEY, `displayName` TEXT NOT NULL, `addedAtMillis` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `swipe_decisions` (`uriString` TEXT NOT NULL PRIMARY KEY, `fileName` TEXT NOT NULL, `path` TEXT, `sizeBytes` INTEGER NOT NULL, `lastModifiedMillis` INTEGER NOT NULL, `mimeType` TEXT NOT NULL, `extension` TEXT NOT NULL, `categoryName` TEXT NOT NULL, `sourceName` TEXT NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `durationMillis` INTEGER NOT NULL, `bucketName` TEXT, `mediaStoreId` INTEGER, `decision` TEXT NOT NULL, `decidedAtMillis` INTEGER NOT NULL, `deletedAtMillis` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `favorite_files` (`uriString` TEXT NOT NULL PRIMARY KEY, `addedAtMillis` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `playback_positions` (`uriString` TEXT NOT NULL PRIMARY KEY, `positionMillis` INTEGER NOT NULL, `durationMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL, `isCompleted` INTEGER NOT NULL DEFAULT 0, `fileName` TEXT NOT NULL DEFAULT '', `categoryName` TEXT NOT NULL DEFAULT '', `mimeType` TEXT NOT NULL DEFAULT '', `sizeBytes` INTEGER NOT NULL DEFAULT 0, `lastOpenedAtMillis` INTEGER NOT NULL DEFAULT 0)")
            rawDb.execSQL("CREATE TABLE `audio_playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
            rawDb.execSQL("CREATE TABLE `audio_playlist_tracks` (`playlistId` INTEGER NOT NULL, `uriString` TEXT NOT NULL, `name` TEXT NOT NULL, `path` TEXT, `sizeBytes` INTEGER NOT NULL, `mimeType` TEXT NOT NULL, `extension` TEXT NOT NULL, `durationMillis` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `addedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `uriString`))")
            rawDb.execSQL("CREATE TABLE `cleaner_folders` (`uriString` TEXT NOT NULL PRIMARY KEY, `displayName` TEXT NOT NULL, `displayPath` TEXT NOT NULL, `addedAtMillis` INTEGER NOT NULL, `isSelectedForScan` INTEGER NOT NULL, `lastFileCount` INTEGER NOT NULL, `lastTotalBytes` INTEGER NOT NULL, `lastScannedAtMillis` INTEGER NOT NULL)")
            rawDb.version = 5
        } finally {
            rawDb.close()
        }

        val migratedDb = Room.databaseBuilder(context(), AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()
        try {
            val playlistId = migratedDb.playlistDao().insertPlaylist(
                PlaylistEntity(name = "Road Trip", createdAtMillis = 1234L)
            )
            assertTrue(playlistId > 0L)

            val sqlite = migratedDb.openHelper.writableDatabase
            val swipeIndices = mutableListOf<String>()
            sqlite.query("PRAGMA index_list(`swipe_decisions`)").use { cursor ->
                val nameCol = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameCol >= 0) swipeIndices.add(cursor.getString(nameCol))
                }
            }
            assertTrue(swipeIndices.contains("index_swipe_decisions_decision"))

            val trackIndices = mutableListOf<String>()
            sqlite.query("PRAGMA index_list(`audio_playlist_tracks`)").use { cursor ->
                val nameCol = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameCol >= 0) trackIndices.add(cursor.getString(nameCol))
                }
            }
            assertTrue(trackIndices.contains("index_audio_playlist_tracks_playlistId"))

            migratedDb.playlistDao().upsertTrack(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    uriString = "content://media/external/audio/media/99",
                    name = "track.mp3",
                    path = null,
                    sizeBytes = 1000L,
                    mimeType = "audio/mpeg",
                    extension = "mp3",
                    durationMillis = 120_000L,
                    sortOrder = 0,
                    addedAtMillis = 1235L
                )
            )
            assertEquals(1, migratedDb.playlistDao().getTracksForPlaylist(playlistId).size)

            migratedDb.playlistDao().deletePlaylistWithTracks(playlistId)
            assertTrue(migratedDb.playlistDao().getTracksForPlaylist(playlistId).isEmpty())
            assertTrue(migratedDb.playlistDao().observePlaylists().first().none { it.id == playlistId })
            assertNotNull(migratedDb.swipeDecisionDao().getAllSnapshot())
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    private fun buildZipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
