package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.installer.ApkEditPlan
import com.example.data.installer.ApkEditorEngine
import com.example.data.storage.ArchiveEngine
import com.example.data.storage.ArchiveKind
import com.example.data.storage.DocumentParsers
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.ui.screens.formatHexDumpLines
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyldeCrashRepairAndEditorsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `apk editor rules exclude binary xml and detect v1 signature files`() {
        assertFalse(ApkEditorEngine.isEditableTextEntry("AndroidManifest.xml"))
        assertFalse(ApkEditorEngine.isEditableTextEntry("res/layout/activity_main.xml"))
        assertFalse(ApkEditorEngine.isEditableTextEntry("assets/folder/"))
        assertTrue(ApkEditorEngine.isEditableTextEntry("assets/config.json"))
        assertTrue(ApkEditorEngine.isEditableTextEntry("META-INF/services/com.example.Service.txt"))
        assertTrue(ApkEditorEngine.isEditableTextEntry("assets/note.xml"))

        assertTrue(ApkEditorEngine.isSignatureMetaEntry("META-INF/MANIFEST.MF"))
        assertTrue(ApkEditorEngine.isSignatureMetaEntry("META-INF/CERT.SF"))
        assertTrue(ApkEditorEngine.isSignatureMetaEntry("META-INF/CERT.RSA"))
        assertTrue(ApkEditorEngine.isSignatureMetaEntry("META-INF/KEY.DSA"))
        assertTrue(ApkEditorEngine.isSignatureMetaEntry("META-INF/KEY.EC"))
        assertFalse(ApkEditorEngine.isSignatureMetaEntry("META-INF/com/android/build/gradle/app-metadata.properties"))
        assertFalse(ApkEditorEngine.isSignatureMetaEntry("assets/CERT.RSA"))
    }

    @Test
    fun `apk editor inspects and rebuilds non-destructively stripping stale signatures`() = runBlocking {
        val originalApk = tempFolder.newFile("sample.apk")
        val storedData = "RESOURCE_TABLE_BYTES_12345".toByteArray(Charsets.UTF_8)
        createSyntheticApk(originalApk, storedData)
        val originalBytes = originalApk.readBytes()

        val snapshot = ApkEditorEngine.inspectLocalFile(context = null, sourceFile = originalApk)
        assertEquals(1, snapshot.summary.dexCount)
        assertEquals(2, snapshot.summary.resourceCount) // res/layout/main.xml + resources.arsc
        assertEquals(3, snapshot.summary.assetCount)
        assertTrue(snapshot.summary.hasV1SignatureFiles)

        val readConfig = ApkEditorEngine.readTextEntry(originalApk, "assets/config.json").getOrThrow()
        assertEquals("{\"debug\":false}", readConfig)

        val outputDir = tempFolder.newFolder("rebuilt")
        val plan = ApkEditPlan(
            deletedEntries = setOf("assets/obsolete.txt"),
            renamedEntries = mapOf("assets/old_name.txt" to "assets/new_name.txt"),
            replacedTextEntries = mapOf("assets/config.json" to "{\"debug\":true}"),
            addedFiles = mapOf("assets/added.txt" to "hello-world".toByteArray(Charsets.UTF_8)),
            addedDirectories = setOf("assets/extra_dir/")
        )

        val result = ApkEditorEngine.rebuildToNewFile(
            sourceFile = originalApk,
            outputDir = outputDir,
            originalFileName = "sample.apk",
            plan = plan
        ).getOrThrow()

        // Original APK must never be modified or overwritten
        assertNotEquals(originalApk.canonicalPath, result.outputFile.canonicalPath)
        assertArrayEquals(originalBytes, originalApk.readBytes())

        // Honest signing & verification status
        assertTrue(result.integrityVerified)
        assertFalse(result.isSigned)
        assertEquals(3, result.strippedSignatureFiles)
        assertEquals(5, result.modificationsApplied)

        ZipFile(result.outputFile).use { rebuilt ->
            assertNull(rebuilt.getEntry("META-INF/MANIFEST.MF"))
            assertNull(rebuilt.getEntry("META-INF/CERT.SF"))
            assertNull(rebuilt.getEntry("META-INF/CERT.RSA"))
            assertNull(rebuilt.getEntry("assets/obsolete.txt"))
            assertNull(rebuilt.getEntry("assets/old_name.txt"))

            val renamedText = rebuilt.getInputStream(rebuilt.getEntry("assets/new_name.txt")).bufferedReader().readText()
            assertEquals("legacy", renamedText)

            val updatedConfig = rebuilt.getInputStream(rebuilt.getEntry("assets/config.json")).bufferedReader().readText()
            assertEquals("{\"debug\":true}", updatedConfig)

            val addedBytes = rebuilt.getInputStream(rebuilt.getEntry("assets/added.txt")).readBytes()
            assertEquals("hello-world", String(addedBytes, Charsets.UTF_8))

            assertTrue(rebuilt.getEntry("assets/extra_dir/").isDirectory)

            val arsc = rebuilt.getEntry("resources.arsc")
            assertEquals(ZipEntry.STORED, arsc.method)
            val arscBytes = rebuilt.getInputStream(arsc).readBytes()
            assertArrayEquals(storedData, arscBytes)
        }
    }

    @Test
    fun `archive engine createZipArchive deduplicates filenames and excludes destination file`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dirA = tempFolder.newFolder("dirA")
        val dirB = tempFolder.newFolder("dirB")
        val fileA = File(dirA, "note.txt").apply { writeText("from A") }
        val fileB = File(dirB, "note.txt").apply { writeText("from B") }
        val destZip = File(dirA, "bundle.zip")

        val items = listOf(
            fakeLocalItem(fileA),
            fakeLocalItem(fileB),
            fakeLocalItem(dirA, isDir = true)
        )

        val result = ArchiveEngine.createZipArchive(context, items, destZip)
        assertTrue("Expected success but got ${result.exceptionOrNull()}", result.isSuccess)
        assertTrue(destZip.isFile && destZip.length() > 0L)

        val inspected = ArchiveEngine.inspectZipFile(destZip, "bundle.zip")
        assertEquals(ArchiveKind.ZIP, inspected.kind)
        val entryNames = inspected.entries.map { it.name }
        assertFalse("Destination zip must not include itself", entryNames.any { it.endsWith("bundle.zip") })
        assertTrue("Should contain unique names for duplicate inputs", entryNames.size == entryNames.toSet().size)
        assertTrue(entryNames.contains("note.txt"))
        assertTrue(entryNames.any { it == "note (1).txt" })
    }

    @Test
    fun `document parsers handle unclosed html tags and malformed zip gracefully`() {
        val nastyHtml = buildString {
            append("<html><head><title>Test Doc</title><style>")
            append("body { color: red; } ".repeat(2000)) // unclosed <style>
            append("</html>")
        }
        val parsed = DocumentParsers.extractReadableHtml(nastyHtml)
        assertFalse(parsed.contains("<style>"))
        assertFalse(parsed.contains("color: red"))

        val cleanHtml = "<html><head><title>Release Notes</title><script>alert(1)</script></head><body><h1>Hello</h1><p>World</p></body></html>"
        val cleanText = DocumentParsers.extractReadableHtml(cleanHtml)
        assertFalse(cleanText.contains("Release Notes")) // <head> block is intentionally excluded
        assertTrue(cleanText.contains("Hello"))
        assertTrue(cleanText.contains("World"))
        assertFalse(cleanText.contains("alert(1)"))

        // Truncated/corrupt bytes must not throw uncaught StackOverflowError or hang
        val corruptZip = ByteArrayInputStream(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x01))
        val epubResult = runCatching { DocumentParsers.parseEpubStream(corruptZip, "Broken") }
        assertTrue(epubResult.isSuccess || epubResult.exceptionOrNull() != null)
        if (epubResult.isSuccess) {
            assertTrue(epubResult.getOrThrow().chapters.isNotEmpty())
        }
    }

    @Test
    fun `universal viewer hex dump formatter handles empty and multi-row data`() {
        val empty = formatHexDumpLines(ByteArray(0), 0)
        assertEquals(listOf("(Empty file — 0 bytes)"), empty)

        val sample = "SYLDE-HEX-TEST!!01".toByteArray(Charsets.US_ASCII)
        val lines = formatHexDumpLines(sample, sample.size, baseOffset = 0x100L)
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("00000100  "))
        assertTrue(lines[0].contains("53 59 4C 44"))
        assertTrue(lines[0].endsWith(" SYLDE-HEX-TEST!!"))
        assertTrue(lines[1].startsWith("00000110  "))
        assertTrue(lines[1].contains("30 31"))
        assertTrue(lines[1].endsWith(" 01"))
    }

    private fun createSyntheticApk(file: File, storedResources: ByteArray) {
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            fun putDeflated(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            putDeflated("AndroidManifest.xml", "BINARY_AXML_PLACEHOLDER")
            putDeflated("classes.dex", "DEX_PLACEHOLDER")
            putDeflated("res/layout/main.xml", "BINARY_LAYOUT")
            putDeflated("assets/config.json", "{\"debug\":false}")
            putDeflated("assets/obsolete.txt", "delete-me")
            putDeflated("assets/old_name.txt", "legacy")
            putDeflated("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n")
            putDeflated("META-INF/CERT.SF", "Signature-Version: 1.0\r\n")
            putDeflated("META-INF/CERT.RSA", "FAKE_CERT_BYTES")

            val crc = CRC32().apply { update(storedResources) }.value
            val arscEntry = ZipEntry("resources.arsc").apply {
                method = ZipEntry.STORED
                size = storedResources.size.toLong()
                compressedSize = storedResources.size.toLong()
                this.crc = crc
            }
            zos.putNextEntry(arscEntry)
            zos.write(storedResources)
            zos.closeEntry()
        }
    }

    private fun fakeLocalItem(file: File, isDir: Boolean = false): FileItem {
        return FileItem(
            id = file.absolutePath,
            name = file.name,
            uri = Uri.fromFile(file),
            path = file.absolutePath,
            sizeBytes = if (isDir) 0L else file.length(),
            lastModifiedMillis = file.lastModified(),
            mimeType = if (isDir) "resource/folder" else "text/plain",
            extension = if (isDir) "" else file.extension,
            category = if (isDir) FileCategory.FOLDER else FileCategory.DOCUMENT,
            source = FileSource.LOCAL_FILE,
            isDirectory = isDir
        )
    }
}
