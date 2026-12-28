package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.storage.ArchiveEngine
import com.example.data.storage.FileSystemRepository
import com.example.data.storage.SmartScanner
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.SortOption
import com.example.model.FileFormatUtils
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmartAnalyzerArchiveSearchTest {

    private fun sampleItem(
        name: String,
        path: String? = "/tmp/$name",
        isDir: Boolean = false,
        category: FileCategory = FileCategory.DOCUMENT,
        size: Long = 1024L,
        modified: Long = 1_700_000_000_000L
    ): FileItem = FileItem(
        id = name,
        name = name,
        uri = Uri.fromFile(File(path ?: "/tmp/$name")),
        path = path,
        sizeBytes = size,
        lastModifiedMillis = modified,
        mimeType = if (isDir) "resource/folder" else "application/pdf",
        extension = name.substringAfterLast('.', ""),
        category = if (isDir) FileCategory.FOLDER else category,
        source = FileSource.LOCAL_FILE,
        isDirectory = isDir,
        width = if (category == FileCategory.IMAGE) 1920 else 0,
        height = if (category == FileCategory.IMAGE) 1080 else 0
    )

    @Test
    fun smartScannerDetectsLargeFilesAndSavings() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = FileSystemRepository(context)
        val scanner = SmartScanner(context, repo)

        val tmpDir = Files.createTempDirectory("slyde_smart_test").toFile()
        try {
            val largeFile = File(tmpDir, "huge.mp4").apply { writeBytes(ByteArray(30 * 1024 * 1024)) }
            val item = sampleItem("huge.mp4", largeFile.absolutePath, category = FileCategory.VIDEO, size = largeFile.length())

            val scan = scanner.runScan(emptyList(), listOf(item), listOf(item))
            assertEquals(1, scan.largeFiles.size)
            assertEquals("huge.mp4", scan.largeFiles.first().name)
            assertTrue(scan.folderUsages.isNotEmpty())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun archiveEngineCreatesAndInspectsZipArchive() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tmpDir = Files.createTempDirectory("slyde_archive_test").toFile()
        try {
            val file1 = File(tmpDir, "doc.txt").apply { writeText("Hello archive contents") }
            val item1 = sampleItem("doc.txt", file1.absolutePath, size = file1.length())

            val zipFile = File(tmpDir, "archive.zip")
            val createRes = ArchiveEngine.createZipArchive(context, listOf(item1), zipFile)
            assertTrue(createRes.isSuccess)

            val inspectRes = ArchiveEngine.inspectArchive(context, Uri.fromFile(zipFile), "archive.zip")
            assertTrue(inspectRes.isSuccess)
            val inspect = inspectRes.getOrNull()
            assertNotNull(inspect)
            assertEquals(1, inspect!!.entries.size)
            assertEquals("doc.txt", inspect.entries.first().name)

            val extractDir = File(tmpDir, "extracted").apply { mkdirs() }
            val extractRes = ArchiveEngine.extractToLocalDir(context, Uri.fromFile(zipFile), "archive.zip", extractDir)
            assertTrue(extractRes.isSuccess)
            assertTrue(File(extractDir, "doc.txt").exists())
            assertEquals("Hello archive contents", File(extractDir, "doc.txt").readText())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun searchSortingAndFilteringLogicWorks() {
        val items = listOf(
            sampleItem("report_2026.pdf", size = 2_000_000L, modified = 1_700_000_000_000L),
            sampleItem("vacation.mov", category = FileCategory.VIDEO, size = 50_000_000L, modified = 1_800_000_000_000L),
            sampleItem("song.mp3", category = FileCategory.AUDIO, size = 4_000_000L, modified = 1_600_000_000_000L)
        )

        val sortedByName = FileFormatUtils.sortItems(items, SortOption.NAME_ASC)
        assertEquals("report_2026.pdf", sortedByName.first().name)

        val sortedBySize = FileFormatUtils.sortItems(items, SortOption.SIZE_DESC)
        assertEquals("vacation.mov", sortedBySize.first().name)
    }
}
