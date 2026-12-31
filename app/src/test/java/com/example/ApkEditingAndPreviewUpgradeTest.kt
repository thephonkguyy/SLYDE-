package com.example

import com.example.data.installer.ApkBinaryInspectors
import com.example.data.installer.ApkEditPlan
import com.example.data.installer.ApkEditorEngine
import com.example.data.installer.BinaryInspectionKind
import com.example.model.FileTypeDetector
import com.example.model.UniversalViewerKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApkEditingAndPreviewUpgradeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `binary axml decoder converts compiled AndroidManifest to readable XML`() {
        val axml = buildSyntheticAxml()
        assertTrue(ApkBinaryInspectors.isBinaryAxml(axml))

        val result = ApkBinaryInspectors.detectAndInspect("AndroidManifest.xml", axml)
        assertNotNull(result)
        assertEquals(BinaryInspectionKind.AXML, result!!.kind)
        assertTrue(result.decodedContent.contains("<?xml version=\"1.0\""))
        assertTrue(result.decodedContent.contains("<manifest"))
        assertTrue(result.decodedContent.contains("package=\"com.example.demo\""))
        assertTrue(result.decodedContent.contains("android:debuggable=\"true\""))
        assertTrue(result.decodedContent.contains("</manifest>"))
    }

    @Test
    fun `dex arsc and elf inspectors parse valid binary headers`() {
        val dex = buildSyntheticDexHeader()
        val dexRes = ApkBinaryInspectors.detectAndInspect("classes.dex", dex)
        assertNotNull(dexRes)
        assertEquals(BinaryInspectionKind.DEX, dexRes!!.kind)
        assertTrue(dexRes.decodedContent.contains("DEX Version: 035"))
        assertTrue(dexRes.decodedContent.contains("com.example.Main"))

        val elf = buildSyntheticElf64Arm64()
        val elfRes = ApkBinaryInspectors.detectAndInspect("lib/arm64-v8a/libdemo.so", elf)
        assertNotNull(elfRes)
        assertEquals(BinaryInspectionKind.ELF, elfRes!!.kind)
        assertTrue(elfRes.decodedContent.contains("64-bit (ELF64)"))
        assertTrue(elfRes.decodedContent.contains("arm64-v8a"))
        assertTrue(elfRes.decodedContent.contains("ET_DYN"))

        val arsc = buildSyntheticArsc()
        val arscRes = ApkBinaryInspectors.detectAndInspect("resources.arsc", arsc)
        assertNotNull(arscRes)
        assertEquals(BinaryInspectionKind.ARSC, arscRes!!.kind)
        assertTrue(arscRes.decodedContent.contains("com.example.demo"))
    }

    @Test
    fun `file type detector never classifies binary axml dex arsc or elf as plain text`() {
        val axml = buildSyntheticAxml()
        val axmlDetected = FileTypeDetector.detectFromBytes("AndroidManifest.xml", "text/xml", axml)
        assertEquals("AXML", axmlDetected.formatLabel)
        assertEquals(UniversalViewerKind.EXTERNAL_FALLBACK, axmlDetected.viewerKind)

        val dexDetected = FileTypeDetector.detectFromBytes("classes.dex", "application/octet-stream", buildSyntheticDexHeader())
        assertEquals("DEX", dexDetected.formatLabel)

        val arscDetected = FileTypeDetector.detectFromBytes("resources.arsc", "application/octet-stream", buildSyntheticArsc())
        assertEquals("ARSC", arscDetected.formatLabel)

        val elfDetected = FileTypeDetector.detectFromBytes("libdemo.so", "application/octet-stream", buildSyntheticElf64Arm64())
        assertEquals("ELF", elfDetected.formatLabel)
    }

    @Test
    fun `zip slip guard rejects unsafe paths and encoding decoder handles BOMs`() {
        assertTrue(ApkEditorEngine.isSafeArchiveEntryPath("assets/config.json"))
        assertTrue(ApkEditorEngine.isSafeArchiveEntryPath("assets/sub/file.txt"))
        assertFalse(ApkEditorEngine.isSafeArchiveEntryPath("../evil.txt"))
        assertFalse(ApkEditorEngine.isSafeArchiveEntryPath("assets/../../evil.txt"))
        assertFalse(ApkEditorEngine.isSafeArchiveEntryPath("/absolute/path.txt"))
        assertFalse(ApkEditorEngine.isSafeArchiveEntryPath("assets\\windows.txt"))
        assertFalse(ApkEditorEngine.isSafeArchiveEntryPath("C:/bad.txt"))
        assertFalse(ApkEditorEngine.isSafeArchiveEntryPath("assets/null\u0000.txt"))

        val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "hello".toByteArray(Charsets.UTF_8)
        val bomDec = ApkEditorEngine.decodeTextWithEncoding(bomBytes)
        assertEquals("UTF-8 BOM", bomDec.encodingName)
        assertEquals("hello", bomDec.text)

        val utf16Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "hi".toByteArray(Charsets.UTF_16LE)
        val leDec = ApkEditorEngine.decodeTextWithEncoding(utf16Le)
        assertEquals("UTF-16 LE", leDec.encodingName)
        assertEquals("hi", leDec.text)

        val binaryRes = runCatching { ApkEditorEngine.decodeTextWithEncoding(byteArrayOf(0x01, 0x00, 0x02)) }
        assertTrue(binaryRes.isFailure)
    }

    @Test
    fun `apk rebuild supports binary replacement and real v1 JAR signing verified by JarFile`(): Unit = runBlocking {
        val original = tempFolder.newFile("app.apk")
        ZipOutputStream(FileOutputStream(original)).use { zos ->
            fun put(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
            put("AndroidManifest.xml", buildSyntheticAxml())
            put("assets/config.json", "{\"env\":\"prod\"}".toByteArray(Charsets.UTF_8))
            put("assets/logo.bin", byteArrayOf(1, 2, 3, 4))
            put("assets/remove.txt", "bye".toByteArray(Charsets.UTF_8))
            put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n".toByteArray(Charsets.UTF_8))
            put("META-INF/OLD.SF", "old".toByteArray(Charsets.UTF_8))
            put("META-INF/OLD.RSA", "old".toByteArray(Charsets.UTF_8))
        }
        val origBytes = original.readBytes()
        val outDir = tempFolder.newFolder("signed_out")

        val replacement = byteArrayOf(9, 8, 7, 6, 5)
        val plan = ApkEditPlan(
            replacedTextEntries = mapOf("assets/config.json" to "{\"env\":\"staging\"}"),
            replacedBinaryEntries = mapOf("assets/logo.bin" to replacement),
            addedFiles = mapOf("assets/extra.txt" to "added".toByteArray(Charsets.UTF_8)),
            deletedEntries = setOf("assets/remove.txt")
        )

        val built = ApkEditorEngine.rebuildToNewFile(
            sourceFile = original,
            outputDir = outDir,
            originalFileName = "app.apk",
            plan = plan,
            signOutput = true
        ).getOrThrow()

        assertArrayEquals(origBytes, original.readBytes())
        assertTrue(built.integrityVerified)
        assertTrue(built.isSigned)
        assertEquals("APK v1 (JAR)", built.signatureScheme)

        ZipFile(built.outputFile).use { zip ->
            assertNotNull(zip.getEntry("META-INF/MANIFEST.MF"))
            assertNotNull(zip.getEntry("META-INF/SYLDE.SF"))
            assertNotNull(zip.getEntry("META-INF/SYLDE.RSA"))
            assertArrayEquals(replacement, zip.getInputStream(zip.getEntry("assets/logo.bin")).readBytes())
            val cfg = zip.getInputStream(zip.getEntry("assets/config.json")).bufferedReader().readText()
            assertEquals("{\"env\":\"staging\"}", cfg)
        }

        // Verify JarFile sees valid entries and v1 signing certificate metadata
        JarFile(built.outputFile, true).use { jar ->
            val manifest = jar.manifest
            assertNotNull(manifest)
            assertTrue(manifest.entries.containsKey("assets/config.json"))
            assertTrue(manifest.entries.containsKey("assets/logo.bin"))
            val entry = jar.getJarEntry("assets/config.json")
            jar.getInputStream(entry).use { it.readBytes() }
        }
    }

    @Test
    fun `apk rebuild rejects zip slip rename path before creating output`() = runBlocking {
        val original = tempFolder.newFile("safe.apk")
        ZipOutputStream(FileOutputStream(original)).use { zos ->
            zos.putNextEntry(ZipEntry("assets/a.txt"))
            zos.write("a".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val outDir = tempFolder.newFolder("slip_out")
        val badPlan = ApkEditPlan(renamedEntries = mapOf("assets/a.txt" to "../../escape.txt"))
        val res = ApkEditorEngine.rebuildToNewFile(original, outDir, "safe.apk", badPlan, signOutput = true)
        assertTrue(res.isFailure)
        assertTrue(outDir.listFiles().isNullOrEmpty())
    }

    // ---- Compact synthetic binary fixture builders ----

    private fun buildSyntheticAxml(): ByteArray {
        val strings = listOf(
            "android",
            "http://schemas.android.com/apk/res/android",
            "manifest",
            "package",
            "com.example.demo",
            "debuggable"
        )
        val poolChunk = buildStringPoolUtf8(strings)

        fun startNs(): ByteArray {
            val b = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            b.putShort(0x0100.toShort()).putShort(16).putInt(24)
            b.putInt(1).putInt(-1)
            b.putInt(0).putInt(1)
            return b.array()
        }

        fun startManifest(): ByteArray {
            val size = 36 + 2 * 20
            val b = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
            b.putShort(0x0102.toShort()).putShort(16).putInt(size)
            b.putInt(1).putInt(-1)
            b.putInt(-1).putInt(2) // tag = manifest
            b.putShort(20).putShort(20).putShort(2).putShort(0).putShort(0).putShort(0)
            // Attr 0: package="com.example.demo" (STRING)
            b.putInt(-1).putInt(3).putInt(4)
            b.putShort(8).put(0).put(0x03).putInt(4)
            // Attr 1: android:debuggable="true" (INT_BOOLEAN)
            b.putInt(1).putInt(5).putInt(-1)
            b.putShort(8).put(0).put(0x12).putInt(-1)
            return b.array()
        }

        fun endManifest(): ByteArray {
            val b = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            b.putShort(0x0103.toShort()).putShort(16).putInt(24)
            b.putInt(1).putInt(-1)
            b.putInt(-1).putInt(2)
            return b.array()
        }

        val body = concat(poolChunk, startNs(), startManifest(), endManifest())
        val out = ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(0x0003).putShort(8).putInt(8 + body.size)
        out.put(body)
        return out.array()
    }

    private fun buildStringPoolUtf8(strings: List<String>): ByteArray {
        val dataOut = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        for ((i, s) in strings.withIndex()) {
            offsets[i] = dataOut.size()
            val bytes = s.toByteArray(Charsets.UTF_8)
            dataOut.write(s.length)
            dataOut.write(bytes.size)
            dataOut.write(bytes)
            dataOut.write(0)
        }
        val strData = dataOut.toByteArray()
        val pad = (4 - (strData.size % 4)) % 4
        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val chunkSize = stringsStart + strData.size + pad
        val b = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort(0x0001).putShort(headerSize.toShort()).putInt(chunkSize)
        b.putInt(strings.size).putInt(0).putInt(0x100) // UTF8_FLAG
        b.putInt(stringsStart).putInt(0)
        offsets.forEach { b.putInt(it) }
        b.put(strData)
        return b.array()
    }

    private fun buildSyntheticDexHeader(): ByteArray {
        val classStr = "Lcom/example/Main;"
        val strDataOff = 112 + 4 + 4 + 32
        val total = strDataOff + 2 + classStr.length
        val bytes = ByteArray(total)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        "dex\n035\u0000".toByteArray(Charsets.US_ASCII).copyInto(bytes, 0)
        buf.putInt(32, total)
        buf.putInt(40, 0x12345678)
        buf.putInt(56, 1) // string_ids_size
        buf.putInt(60, 112) // string_ids_off
        buf.putInt(64, 1) // type_ids_size
        buf.putInt(68, 116) // type_ids_off
        buf.putInt(96, 1) // class_defs_size
        buf.putInt(100, 120) // class_defs_off
        buf.putInt(112, strDataOff) // string_id[0]
        buf.putInt(116, 0) // type_id[0] -> string_id[0]
        buf.putInt(120, 0) // class_def[0].class_idx -> type_id[0]
        bytes[strDataOff] = classStr.length.toByte()
        classStr.toByteArray(Charsets.UTF_8).copyInto(bytes, strDataOff + 1)
        return bytes
    }

    private fun buildSyntheticElf64Arm64(): ByteArray {
        val bytes = ByteArray(64)
        bytes[0] = 0x7F; bytes[1] = 'E'.code.toByte(); bytes[2] = 'L'.code.toByte(); bytes[3] = 'F'.code.toByte()
        bytes[4] = 2 // ELF64
        bytes[5] = 1 // LE
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(16, 3) // ET_DYN
        buf.putShort(18, 183) // EM_AARCH64
        return bytes
    }

    private fun buildSyntheticArsc(): ByteArray {
        val pkgSize = 288
        val totalSize = 12 + pkgSize
        val b = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort(0x0002).putShort(12).putInt(totalSize).putInt(1)
        b.putShort(0x0200).putShort(288.toShort()).putInt(pkgSize)
        b.putInt(0x7F)
        val pkgNameBytes = "com.example.demo".toByteArray(Charsets.UTF_16LE)
        b.put(pkgNameBytes)
        return b.array()
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val total = arrays.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (a in arrays) {
            System.arraycopy(a, 0, out, pos, a.size)
            pos += a.size
        }
        return out
    }
}
