package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PlaybackPositionEntity
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackEntity
import com.example.data.media.AudioPlayerUiState
import com.example.data.media.AudioRepeatMode
import com.example.data.media.SubtitleSyncParser
import com.example.data.storage.ArchiveEngine
import com.example.data.storage.ArchiveKind
import com.example.data.storage.DocumentParsers
import com.example.data.storage.OfficeDocumentContent
import com.example.model.DetectedFileType
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.FileTypeDetector
import com.example.model.UniversalViewerKind
import com.example.ui.screens.AudioMiniPlayerBar
import com.example.ui.screens.ImageViewerScreen
import com.example.ui.screens.UniversalAudioPlayerScreen
import com.example.ui.screens.UnsupportedFormatScreen
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class UniversalMediaPlayerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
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

    private fun buildTarBytes(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        for ((name, data) in entries) {
            val header = ByteArray(512)
            name.toByteArray().copyInto(header, 0)
            "0000644\u0000".toByteArray().copyInto(header, 100)
            "0000000\u0000".toByteArray().copyInto(header, 108)
            "0000000\u0000".toByteArray().copyInto(header, 116)
            val sizeOctal = data.size.toString(8).padStart(11, '0') + "\u0000"
            sizeOctal.toByteArray().copyInto(header, 124)
            "00000000000\u0000".toByteArray().copyInto(header, 136)
            header[156] = '0'.code.toByte()
            "ustar".toByteArray().copyInto(header, 257)
            // Compute checksum
            for (i in 148 until 156) header[i] = ' '.code.toByte()
            val sum = header.sumOf { it.toInt() and 0xFF }
            (sum.toString(8).padStart(6, '0') + "\u0000 ").toByteArray().copyInto(header, 148)
            baos.write(header)
            baos.write(data)
            val pad = (512 - (data.size % 512)) % 512
            if (pad > 0) baos.write(ByteArray(pad))
        }
        baos.write(ByteArray(1024))
        return baos.toByteArray()
    }

    private fun sampleFile(name: String, category: FileCategory, ext: String = name.substringAfterLast('.', "")): FileItem {
        return FileItem(
            id = "content://media/$name",
            name = name,
            uri = Uri.parse("content://media/$name"),
            path = null,
            sizeBytes = 1024L * 512L,
            lastModifiedMillis = 1_700_000_000_000L,
            mimeType = "application/octet-stream",
            extension = ext,
            category = category,
            source = FileSource.MEDIA_STORE_FILE,
            durationMillis = 120_000L
        )
    }

    @Test
    fun `file type detector identifies image, video, audio, document, and archive signatures`() {
        // JPEG disguised as .mp4 -> mismatch flagged & routed to IMAGE
        val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16)
        val jpegMismatch = FileTypeDetector.detectFromBytes("misleading.mp4", "video/mp4", jpegBytes)
        assertEquals(FileCategory.IMAGE, jpegMismatch.category)
        assertEquals(UniversalViewerKind.IMAGE, jpegMismatch.viewerKind)
        assertEquals("JPEG", jpegMismatch.formatLabel)
        assertTrue(jpegMismatch.extensionMismatch)
        assertTrue(jpegMismatch.detectedBySignature)

        // PNG, GIF, WEBP, SVG
        val png = FileTypeDetector.detectFromBytes("noext", null, byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        assertEquals("PNG", png.formatLabel)
        val gif = FileTypeDetector.detectFromBytes("anim.gif", null, "GIF89a...".toByteArray())
        assertEquals("GIF", gif.formatLabel)
        val webp = FileTypeDetector.detectFromBytes("pic.webp", null, "RIFF1234WEBP".toByteArray())
        assertEquals("WEBP", webp.formatLabel)
        val svg = FileTypeDetector.detectFromBytes("vec.svg", null, "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".toByteArray())
        assertEquals("SVG", svg.formatLabel)
        assertEquals(UniversalViewerKind.IMAGE, svg.viewerKind)

        // MP4, MKV, WEBM, AVI, FLV
        val mp4 = FileTypeDetector.detectFromBytes("clip.mp4", null, byteArrayOf(0, 0, 0, 20) + "ftypisom".toByteArray())
        assertEquals(UniversalViewerKind.VIDEO, mp4.viewerKind)
        val mkv = FileTypeDetector.detectFromBytes("movie.mkv", null, byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) + "matroska".toByteArray())
        assertEquals("MKV", mkv.formatLabel)
        val webm = FileTypeDetector.detectFromBytes("clip.webm", null, byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) + "webm".toByteArray())
        assertEquals("WEBM", webm.formatLabel)
        val avi = FileTypeDetector.detectFromBytes("vid.avi", null, "RIFF1234AVI ".toByteArray())
        assertEquals("AVI", avi.formatLabel)
        val flv = FileTypeDetector.detectFromBytes("old.flv", null, "FLV".toByteArray() + byteArrayOf(1))
        assertEquals("FLV", flv.formatLabel)

        // MP3, FLAC, WAV, OPUS, OGG, MIDI, AMR
        assertEquals("MP3", FileTypeDetector.detectFromBytes("song.mp3", null, "ID3\u0003\u0000".toByteArray()).formatLabel)
        assertEquals("FLAC", FileTypeDetector.detectFromBytes("lossless.flac", null, "fLaC\u0000".toByteArray()).formatLabel)
        assertEquals("WAV", FileTypeDetector.detectFromBytes("rec.wav", null, "RIFF1234WAVE".toByteArray()).formatLabel)
        assertEquals("OPUS", FileTypeDetector.detectFromBytes("voice.opus", null, "OggS\u0000\u0002OpusHead".toByteArray()).formatLabel)
        assertEquals("MIDI", FileTypeDetector.detectFromBytes("tune.mid", null, "MThd\u0000\u0000\u0000\u0006".toByteArray()).formatLabel)
        assertEquals("AMR", FileTypeDetector.detectFromBytes("memo.amr", null, "#!AMR\n".toByteArray()).formatLabel)

        // PDF, RTF, EPUB, DOCX, XLSX, PPTX, RAR, 7Z
        assertEquals(UniversalViewerKind.PDF, FileTypeDetector.detectFromBytes("doc.pdf", null, "%PDF-1.7".toByteArray()).viewerKind)
        assertEquals(UniversalViewerKind.TEXT_CODE, FileTypeDetector.detectFromBytes("notes.rtf", null, "{\\rtf1 Hello}".toByteArray()).viewerKind)

        val epubBytes = buildZipBytes(mapOf("mimetype" to "application/epub+zip".toByteArray()))
        assertEquals(UniversalViewerKind.EPUB, FileTypeDetector.detectFromBytes("book.epub", null, epubBytes) { ByteArrayInputStream(epubBytes) }.viewerKind)

        val docxBytes = buildZipBytes(mapOf("word/document.xml" to "<w:document/>".toByteArray()))
        assertEquals(UniversalViewerKind.OFFICE_OOXML, FileTypeDetector.detectFromBytes("letter.docx", null, docxBytes) { ByteArrayInputStream(docxBytes) }.viewerKind)

        val rar = FileTypeDetector.detectFromBytes("pack.rar", null, "Rar!\u001A\u0007".toByteArray())
        assertEquals(UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY, rar.viewerKind)
        val sevenZ = FileTypeDetector.detectFromBytes("pack.7z", null, byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C))
        assertEquals(UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY, sevenZ.viewerKind)
    }

    @Test
    fun `subtitle sync parser parses srt and vtt and applies timing offsets`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            <i>First line</i>
            Second line

            2
            00:00:05,500 --> 00:00:08,000
            Later cue
        """.trimIndent()
        val cues = SubtitleSyncParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals("First line\nSecond line", cues[0].text)
        assertEquals("First line\nSecond line", SubtitleSyncParser.activeCueText(cues, 2000L, offsetMs = 0L))
        // Positive offset delays subtitles (+4000ms -> at video 10_000ms cue 6000ms is shown)
        assertEquals("Later cue", SubtitleSyncParser.activeCueText(cues, 10_000L, offsetMs = 4000L))
        // Negative offset advances subtitles (-4000ms -> at video 2000ms cue 6000ms is shown)
        assertEquals("Later cue", SubtitleSyncParser.activeCueText(cues, 2000L, offsetMs = -4000L))

        val vtt = """
            WEBVTT

            00:10.500 --> 00:12.000
            WebVTT cue
        """.trimIndent()
        val vttCues = SubtitleSyncParser.parse(vtt)
        assertEquals(1, vttCues.size)
        assertEquals(10_500L, vttCues[0].startMillis)
        assertEquals("WebVTT cue", SubtitleSyncParser.activeCueText(vttCues, 11_000L, offsetMs = 0L))
    }

    @Test
    fun `epub and ooxml and rtf parsers decode real structured content`() {
        val epubBytes = buildZipBytes(
            mapOf(
                "mimetype" to "application/epub+zip".toByteArray(),
                "META-INF/container.xml" to """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(),
                "OEBPS/content.opf" to """
                    <package>
                      <metadata><dc:title>SLYDE Manual</dc:title><dc:creator>Ada</dc:creator></metadata>
                      <manifest><item id="ch1" href="ch1.xhtml"/></manifest>
                      <spine><itemref idref="ch1"/></spine>
                    </package>
                """.trimIndent().toByteArray(),
                "OEBPS/ch1.xhtml" to "<html><body><h1>Opening</h1><p>Welcome offline reader.</p></body></html>".toByteArray()
            )
        )
        val book = DocumentParsers.parseEpubStream(ByteArrayInputStream(epubBytes), "fallback.epub")
        assertEquals("SLYDE Manual", book.title)
        assertEquals("Ada", book.author)
        assertEquals(1, book.chapters.size)
        assertEquals("Opening", book.chapters[0].title)
        assertTrue(book.chapters[0].textContent.contains("Welcome offline reader."))

        val docxBytes = buildZipBytes(
            mapOf("word/document.xml" to "<w:document><w:body><w:p><w:r><w:t>Hello Word</w:t></w:r></w:p></w:body></w:document>".toByteArray())
        )
        val word = DocumentParsers.parseOfficeOoxmlStream(ByteArrayInputStream(docxBytes), "docx") as OfficeDocumentContent.WordDoc
        assertEquals(listOf("Hello Word"), word.paragraphs)

        val xlsxBytes = buildZipBytes(
            mapOf(
                "xl/sharedStrings.xml" to "<sst><si><t>Name</t></si><si><t>Size</t></si></sst>".toByteArray(),
                "xl/worksheets/sheet1.xml" to "<worksheet><sheetData><row><c t=\"s\"><v>0</v></c><c t=\"s\"><v>1</v></c></row><row><c><v>42</v></c></row></sheetData></worksheet>".toByteArray()
            )
        )
        val sheet = DocumentParsers.parseOfficeOoxmlStream(ByteArrayInputStream(xlsxBytes), "xlsx") as OfficeDocumentContent.SpreadsheetDoc
        assertEquals(listOf("Name", "Size"), sheet.sheets.first().rows.first())
        assertEquals(listOf("42"), sheet.sheets.first().rows[1])

        val pptxBytes = buildZipBytes(
            mapOf("ppt/slides/slide1.xml" to "<p:sld><a:p><a:r><a:t>Slide Headline</a:t></a:r></a:p></p:sld>".toByteArray())
        )
        val ppt = DocumentParsers.parseOfficeOoxmlStream(ByteArrayInputStream(pptxBytes), "pptx") as OfficeDocumentContent.PresentationDoc
        assertEquals(listOf("Slide Headline"), ppt.slides.first().lines)

        val rtfText = DocumentParsers.extractReadableRtf("""{\rtf1\ansi{\fonttbl\f0 Arial;}Hello \b World\par Line 2}""")
        assertTrue(rtfText.contains("Hello World"))
        assertTrue(rtfText.contains("Line 2"))
    }

    @Test
    fun `archive engine inspects zip and tar gz, streams single entries, extracts safely, and blocks zip slip`() {
        val zipBytes = buildZipBytes(
            mapOf(
                "docs/readme.txt" to "Hello from inside zip".toByteArray(),
                "notes/second.txt" to "Second entry".toByteArray()
            )
        )
        val inspected = ArchiveEngine.inspectArchiveStream(ByteArrayInputStream(zipBytes), "bundle.zip")
        assertEquals(ArchiveKind.ZIP, inspected.kind)
        assertEquals(2, inspected.entries.size)

        val tempRoot = kotlin.io.path.createTempDirectory("sylde_arch_test_").toFile()
        try {
            // Zip-slip guard check
            assertNull(ArchiveEngine.safeResolveChild(tempRoot, "../../etc/passwd"))
            assertNotNull(ArchiveEngine.safeResolveChild(tempRoot, "docs/readme.txt"))

            // Single entry extraction
            val singleOut = File(tempRoot, "single.txt")
            assertTrue(ArchiveEngine.extractSingleFromStream(ByteArrayInputStream(zipBytes), "bundle.zip", "docs/readme.txt", singleOut))
            assertEquals("Hello from inside zip", singleOut.readText())

            // Extract only selected entry
            val extractDir = File(tempRoot, "out")
            val extractRes = ArchiveEngine.extractStreamToLocalDir(
                ByteArrayInputStream(zipBytes),
                "bundle.zip",
                extractDir,
                selectedEntryNames = setOf("notes/second.txt")
            )
            assertEquals(1, extractRes.extractedCount)
            assertTrue(File(extractDir, "notes/second.txt").exists())
            assertFalse(File(extractDir, "docs/readme.txt").exists())

            // TAR.GZ inspection
            val tarBytes = buildTarBytes(listOf("alpha.txt" to "tar payload".toByteArray()))
            val tgzBaos = ByteArrayOutputStream()
            GZIPOutputStream(tgzBaos).use { it.write(tarBytes) }
            val tgzRes = ArchiveEngine.inspectArchiveStream(ByteArrayInputStream(tgzBaos.toByteArray()), "backup.tar.gz")
            assertEquals(ArchiveKind.TAR_GZ, tgzRes.kind)
            assertEquals("alpha.txt", tgzRes.entries.first().name)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `database playback completion and playlist crud work offline`() = runBlocking {
        val uri = "content://media/video/1"
        db.playbackPositionDao().upsert(
            PlaybackPositionEntity(
                uriString = uri,
                positionMillis = 50_000L,
                durationMillis = 100_000L,
                updatedAtMillis = 1000L,
                isCompleted = false,
                fileName = "demo.mp4",
                categoryName = "VIDEO",
                mimeType = "video/mp4",
                sizeBytes = 2048L,
                lastOpenedAtMillis = 1000L
            )
        )
        assertEquals(1, db.playbackPositionDao().observeAll().first().size)
        assertFalse(db.playbackPositionDao().getPosition(uri)!!.isCompleted)

        db.playbackPositionDao().clearAll()
        assertTrue(db.playbackPositionDao().observeAll().first().isEmpty())

        val pid = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Roadtrip", createdAtMillis = 500L))
        db.playlistDao().upsertTrack(
            PlaylistTrackEntity(
                playlistId = pid,
                uriString = "content://media/audio/1",
                name = "track1.flac",
                path = null,
                sizeBytes = 10_000_000L,
                mimeType = "audio/flac",
                extension = "flac",
                durationMillis = 180_000L,
                sortOrder = 0,
                addedAtMillis = 501L
            )
        )
        assertEquals(1, db.playlistDao().getTracksForPlaylist(pid).size)
        db.playlistDao().removeTrack(pid, "content://media/audio/1")
        assertTrue(db.playlistDao().getTracksForPlaylist(pid).isEmpty())
    }

    @Test
    fun `audio mini player renders and dispatches controls`() {
        val track1 = sampleFile("symphony.flac", FileCategory.AUDIO, "flac")
        val track2 = sampleFile("ambient.mp3", FileCategory.AUDIO, "mp3")

        var playPauseClicked = false
        var nextClicked = false
        var expandedClicked = false

        composeTestRule.setContent {
            SlydeFixTheme {
                AudioMiniPlayerBar(
                    state = AudioPlayerUiState(
                        queue = listOf(track1, track2),
                        currentIndex = 0,
                        isPlaying = true,
                        positionMillis = 30_000L,
                        durationMillis = 120_000L
                    ),
                    onExpand = { expandedClicked = true },
                    onTogglePlayPause = { playPauseClicked = true },
                    onNext = { nextClicked = true },
                    onClose = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("audio_mini_player").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("mini_player_play_pause").performClick()
        composeTestRule.onNodeWithTag("mini_player_next").performClick()
        assertTrue(expandedClicked && playPauseClicked && nextClicked)
    }

    @Test
    fun `fullscreen universal audio player renders and opens queue sheet`() {
        val track1 = sampleFile("symphony.flac", FileCategory.AUDIO, "flac")
        val track2 = sampleFile("ambient.mp3", FileCategory.AUDIO, "mp3")

        composeTestRule.setContent {
            SlydeFixTheme {
                UniversalAudioPlayerScreen(
                    state = AudioPlayerUiState(
                        queue = listOf(track1, track2),
                        currentIndex = 0,
                        isPlaying = false,
                        repeatMode = AudioRepeatMode.ALL,
                        shuffleEnabled = true,
                        isExpanded = true
                    ),
                    favoriteUris = emptySet(),
                    playlists = emptyList(),
                    selectedPlaylistId = null,
                    selectedPlaylistTracks = emptyList(),
                    outputDevices = emptyList(),
                    onMinimize = {},
                    onStopAndClose = {},
                    onTogglePlayPause = {},
                    onSeekTo = {},
                    onSeekBy = {},
                    onNext = {},
                    onPrevious = {},
                    onSpeedChange = {},
                    onCycleRepeat = {},
                    onToggleShuffle = {},
                    onToggleFavorite = {},
                    onShare = {},
                    onOpenExternal = {},
                    onPickAnotherFile = {},
                    onJumpToQueueIndex = {},
                    onRemoveFromQueue = {},
                    onMoveQueueItem = { _, _ -> },
                    onRefreshOutputDevices = {},
                    onSelectOutputDevice = {},
                    onCreatePlaylist = { _, _ -> },
                    onSelectPlaylist = {},
                    onPlayPlaylist = {},
                    onAddTrackToPlaylist = { _, _ -> },
                    onRemoveTrackFromPlaylist = { _, _ -> },
                    onDeletePlaylist = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("audio_player_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_speed_chip").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("audio_queue_chip").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Playback Queue (2)").assertIsDisplayed()
    }

    @Test
    fun `image viewer and unsupported format screens render cleanly`() {
        val img1 = sampleFile("sunset.jpg", FileCategory.IMAGE, "jpg")
        val img2 = sampleFile("vector.svg", FileCategory.IMAGE, "svg")

        composeTestRule.setContent {
            SlydeFixTheme {
                ImageViewerScreen(
                    items = listOf(img1, img2),
                    initialIndex = 0,
                    onBack = {},
                    onShare = {},
                    onDelete = {},
                    onRename = {},
                    onInfo = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("image_viewer_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_fit_fill_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_share_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_rotate_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `unsupported format screen offers honest external fallback`() {
        val rarItem = sampleFile("archive.rar", FileCategory.ARCHIVE, "rar")
        var externalClicked = false
        composeTestRule.setContent {
            SlydeFixTheme {
                UnsupportedFormatScreen(
                    item = rarItem,
                    detected = DetectedFileType(
                        category = FileCategory.ARCHIVE,
                        formatLabel = "RAR",
                        detectedMimeType = "application/vnd.rar",
                        declaredExtension = "rar",
                        detectedBySignature = true,
                        extensionMismatch = false,
                        viewerKind = UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY,
                        isPlayableMedia = false,
                        compatibilityNote = "RAR archives use a proprietary format. Use Open Externally with an extraction app."
                    ),
                    onBack = {},
                    onOpenExternal = { externalClicked = true },
                    onShare = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("unsupported_format_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open Externally").performClick()
        assertTrue(externalClicked)
    }

    @Test
    fun `external intent action view and send parse uri safely`() {
        val intentView = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("file:///storage/emulated/0/Download/report.pdf"), "application/pdf")
        }
        assertEquals("file:///storage/emulated/0/Download/report.pdf", intentView.data?.toString())
        val sendUri = Uri.parse("content://authority/media/track.flac")
        val intentSend = Intent(Intent.ACTION_SEND).apply {
            type = "audio/flac"
            putExtra(Intent.EXTRA_STREAM, sendUri)
        }
        assertEquals(sendUri, intentSend.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
    }
}
