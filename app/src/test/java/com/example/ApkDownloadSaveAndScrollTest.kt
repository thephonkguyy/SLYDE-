package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.installer.ApkDestinationKind
import com.example.data.installer.ApkFileSaver
import com.example.data.installer.ApkSaveDestination
import com.example.data.installer.ApkSaveDestinationStore
import com.example.data.installer.ApkSavePayload
import com.example.data.installer.ApkSaveProgress
import com.example.data.installer.ApkSaveRequest
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.ui.screens.ApkExplorerEditorScreen
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApkDownloadSaveAndScrollTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ApkSaveDestinationStore.setRememberEnabled(context, true)
        ApkSaveDestinationStore.clearRememberedDestination(context)
    }

    @Test
    fun `save single and multiple archive entries preserves exact bytes and filenames`(): Unit = runBlocking {
        val apk = createSyntheticApk(
            mapOf(
                "assets/config.json" to "{\"mode\":\"pro\",\"v\":1}".toByteArray(Charsets.UTF_8),
                "res/raw/sample.bin" to byteArrayOf(0x00, 0x01, 0x7F, 0x55, 0x2A.toByte(), 0xFF.toByte()),
                "assets/notes.txt" to "hello spatial".toByteArray(Charsets.UTF_8)
            )
        )
        val outDir = tempFolder.newFolder("downloads_out")
        val dest = localDirDestination(outDir, "Custom Downloads")

        val progressEvents = mutableListOf<ApkSaveProgress>()
        val requests = listOf(
            ApkSaveRequest(
                fileName = "config.json",
                payload = ApkSavePayload.ArchiveEntry(apk, "assets/config.json"),
                expectedSizeBytes = 22L
            ),
            ApkSaveRequest(
                fileName = "sample.bin",
                payload = ApkSavePayload.ArchiveEntry(apk, "res/raw/sample.bin"),
                expectedSizeBytes = 6L
            ),
            ApkSaveRequest(
                fileName = "notes.txt",
                payload = ApkSavePayload.ArchiveEntry(apk, "assets/notes.txt"),
                expectedSizeBytes = 13L
            )
        )

        val result = ApkFileSaver.saveRequestsToDestination(
            context = context,
            destination = dest,
            requests = requests,
            onProgress = { progressEvents += it }
        )

        assertTrue(result.isSuccess)
        val summary = result.getOrThrow()
        assertEquals(3, summary.savedCount)
        assertFalse(summary.hasFailures)
        assertEquals(listOf("config.json", "sample.bin", "notes.txt"), summary.savedNames)
        assertTrue(progressEvents.isNotEmpty())
        assertEquals(1f, progressEvents.last().fraction, 0.001f)

        assertEquals("{\"mode\":\"pro\",\"v\":1}", File(outDir, "config.json").readText(Charsets.UTF_8))
        assertArrayEquals(
            byteArrayOf(0x00, 0x01, 0x7F, 0x55, 0x2A.toByte(), 0xFF.toByte()),
            File(outDir, "sample.bin").readBytes()
        )
        assertEquals("hello spatial", File(outDir, "notes.txt").readText(Charsets.UTF_8))
    }

    @Test
    fun `modified file saves separately leaving original untouched`(): Unit = runBlocking {
        val originalContent = "original=true"
        val modifiedContent = "original=false"
        val apk = createSyntheticApk(mapOf("assets/settings.ini" to originalContent.toByteArray(Charsets.UTF_8)))
        val outDir = tempFolder.newFolder("mod_out")
        val dest = localDirDestination(outDir, "Mod Out")

        val origReq = ApkSaveRequest(
            fileName = "settings.ini",
            payload = ApkSavePayload.ArchiveEntry(apk, "assets/settings.ini"),
            expectedSizeBytes = originalContent.length.toLong()
        )
        assertTrue(ApkFileSaver.saveRequestsToDestination(context, dest, listOf(origReq)).isSuccess)

        val modName = ApkFileSaver.buildModifiedFileName("assets/settings.ini")
        assertEquals("settings_modified.ini", modName)

        val modReq = ApkSaveRequest(
            fileName = modName,
            payload = ApkSavePayload.ArchiveEntry(apk, "assets/settings.ini", textOverride = modifiedContent),
            expectedSizeBytes = modifiedContent.length.toLong()
        )
        val modSummary = ApkFileSaver.saveRequestsToDestination(context, dest, listOf(modReq)).getOrThrow()
        assertEquals(listOf("settings_modified.ini"), modSummary.savedNames)

        assertEquals(originalContent, File(outDir, "settings.ini").readText(Charsets.UTF_8))
        assertEquals(modifiedContent, File(outDir, "settings_modified.ini").readText(Charsets.UTF_8))
    }

    @Test
    fun `conflict detection auto rename and explicit replace work accurately`(): Unit = runBlocking {
        val outDir = tempFolder.newFolder("conflict_out")
        val dest = localDirDestination(outDir, "Conflict Out")
        File(outDir, "config.json").writeText("old_version", Charsets.UTF_8)

        val conflicts = ApkFileSaver.checkExistingConflicts(context, dest, listOf("config.json", "fresh.txt"))
        assertEquals(listOf("config.json"), conflicts)

        // Keep Both
        val keepBothReq = ApkSaveRequest(
            fileName = "config.json",
            payload = ApkSavePayload.InMemoryText("new_keep_both"),
            expectedSizeBytes = 13L,
            autoRenameOnConflict = true,
            overwriteExisting = false
        )
        val keepRes = ApkFileSaver.saveRequestsToDestination(context, dest, listOf(keepBothReq)).getOrThrow()
        assertEquals(listOf("config (1).json"), keepRes.savedNames)
        assertEquals("old_version", File(outDir, "config.json").readText(Charsets.UTF_8))
        assertEquals("new_keep_both", File(outDir, "config (1).json").readText(Charsets.UTF_8))

        // Explicit Replace
        val replaceReq = ApkSaveRequest(
            fileName = "config.json",
            payload = ApkSavePayload.InMemoryText("replaced_content"),
            expectedSizeBytes = 16L,
            overwriteExisting = true,
            autoRenameOnConflict = false
        )
        val replaceRes = ApkFileSaver.saveRequestsToDestination(context, dest, listOf(replaceReq)).getOrThrow()
        assertEquals(listOf("config.json"), replaceRes.savedNames)
        assertEquals("replaced_content", File(outDir, "config.json").readText(Charsets.UTF_8))
    }

    @Test
    fun `destination store remembers last folder and clears when disabled`() {
        val dir = tempFolder.newFolder("remember_dir")
        val dest = localDirDestination(dir, "Remembered Folder")

        ApkSaveDestinationStore.setRememberEnabled(context, true)
        ApkSaveDestinationStore.saveDestination(context, dest)
        val loaded = ApkSaveDestinationStore.loadRememberedDestination(context)
        assertNotNull(loaded)
        assertEquals(dest.uriString, loaded!!.uriString)
        assertEquals("Remembered Folder", loaded.displayName)
        assertEquals(ApkDestinationKind.LOCAL_DIR, loaded.kind)

        ApkSaveDestinationStore.setRememberEnabled(context, false)
        assertFalse(ApkSaveDestinationStore.isRememberEnabled(context))
        assertNull(ApkSaveDestinationStore.loadRememberedDestination(context))

        ApkSaveDestinationStore.saveDestination(context, dest)
        assertNull(ApkSaveDestinationStore.loadRememberedDestination(context))
    }

    @Test
    fun `saveRequestToUri writes raw file content without altering format`(): Unit = runBlocking {
        val targetFile = File(tempFolder.newFolder("save_as"), "exported.xml")
        val payloadText = "<manifest package=\"com.example.test\" />"
        val res = ApkFileSaver.saveRequestToUri(
            context = context,
            destUri = Uri.fromFile(targetFile),
            request = ApkSaveRequest(
                fileName = "exported.xml",
                payload = ApkSavePayload.InMemoryText(payloadText, Charsets.UTF_8),
                expectedSizeBytes = payloadText.toByteArray(Charsets.UTF_8).size.toLong()
            )
        )
        assertTrue(res.isSuccess)
        assertEquals(payloadText, targetFile.readText(Charsets.UTF_8))
    }

    @Test
    fun `opening subfolder pins header and starts file list directly below header`() {
        val entries = linkedMapOf<String, ByteArray>()
        entries["AndroidManifest.xml"] = "<manifest/>".toByteArray(Charsets.UTF_8)
        for (i in 0 until 120) {
            val idx = i.toString().padStart(3, '0')
            entries["assets/item_$idx.txt"] = "payload $idx".toByteArray(Charsets.UTF_8)
        }
        val apkFile = createSyntheticApk(entries)
        val item = FileItem(
            id = "apk_scroll_test",
            name = "large_sample.apk",
            uri = Uri.fromFile(apkFile),
            path = apkFile.absolutePath,
            sizeBytes = apkFile.length(),
            lastModifiedMillis = apkFile.lastModified(),
            mimeType = "application/vnd.android.package-archive",
            extension = "apk",
            category = FileCategory.APK,
            source = FileSource.LOCAL_FILE
        )

        composeRule.setContent {
            SlydeFixTheme {
                ApkExplorerEditorScreen(
                    item = item,
                    onBack = {},
                    onPreviewEntry = { _, _ -> },
                    onOpenExternal = {},
                    onShare = {}
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("apk_root_file_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Scroll root list to the destination strip and folder row, then open assets/
        composeRule.onNodeWithTag("apk_root_file_list")
            .performScrollToNode(hasTestTag("apk_destination_strip"))
        composeRule.onNodeWithTag("apk_destination_strip").assertIsDisplayed()

        composeRule.onNodeWithTag("apk_root_file_list")
            .performScrollToNode(hasTestTag("apk_folder_assets"))
        composeRule.onNodeWithTag("apk_folder_assets").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("apk_subfolder_pinned_header").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("apk_subfolder_file_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Confirm pinned header & file list sit flush with no gap pushing files to the bottom
        val headerBounds = composeRule.onNodeWithTag("apk_subfolder_pinned_header").getUnclippedBoundsInRoot()
        val listBounds = composeRule.onNodeWithTag("apk_subfolder_file_list").getUnclippedBoundsInRoot()
        val verticalGapDp = (listBounds.top - headerBounds.bottom).value
        assertTrue(
            "Expected file list top (${listBounds.top}) directly below header bottom (${headerBounds.bottom}), gap=$verticalGapDp dp",
            verticalGapDp in -2f..12f
        )

        // First file entry should be immediately visible at top of subfolder
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("apk_subfolder_file_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("item_000.txt").assertIsDisplayed()

        // Up returns cleanly to root view
        composeRule.onNodeWithTag("apk_folder_up_button").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("apk_root_file_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("apk_root_file_list").assertIsDisplayed()
    }

    private fun localDirDestination(dir: File, name: String): ApkSaveDestination = ApkSaveDestination(
        uriString = Uri.fromFile(dir).toString(),
        displayName = name,
        kind = ApkDestinationKind.LOCAL_DIR,
        sourceLabel = "Internal Storage"
    )

    private fun createSyntheticApk(entries: Map<String, ByteArray>): File {
        val file = tempFolder.newFile("test_${System.nanoTime()}.apk")
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            entries.forEach { (name, bytes) ->
                val entry = ZipEntry(name)
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return file
    }
}
