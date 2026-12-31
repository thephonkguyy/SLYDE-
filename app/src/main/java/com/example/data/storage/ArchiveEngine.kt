package com.example.data.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class ArchiveKind(val label: String, val isBrowseable: Boolean) {
    ZIP("ZIP", true),
    APK("APK", true),
    TAR("TAR", true),
    GZIP("GZ", true),
    TAR_GZ("TAR.GZ", true),
    UNSUPPORTED("Archive", false)
}

data class ArchiveEntryItem(
    val name: String,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val isDirectory: Boolean
)

data class ArchiveInspectResult(
    val kind: ArchiveKind,
    val entries: List<ArchiveEntryItem>,
    val totalUncompressedBytes: Long,
    val totalCompressedBytes: Long,
    val note: String? = null
)

data class ArchiveExtractResult(
    val extractedCount: Int,
    val skippedCount: Int,
    val destinationLabel: String
)

object ArchiveEngine {

    private const val MAX_ENTRIES = 1500
    private const val PREVIEW_CACHE_DIR = "archive_preview"

    suspend fun inspectArchive(
        context: Context,
        uri: Uri,
        fileName: String
    ): Result<ArchiveInspectResult> = withContext(Dispatchers.IO) {
        runCatching {
            val localFile = if (uri.scheme == "file") uri.path?.let(::File) else null
            if (localFile != null && localFile.isFile && localFile.canRead()) {
                val ext = FileFormatUtils.extractExtension(fileName).lowercase(Locale.ROOT)
                if (ext == "zip" || ext == "apk" || ext == "xapk" || ext == "jar" || ext == "cbz" || ext == "epub" || ext == "docx" || ext == "xlsx" || ext == "pptx") {
                    val zipResult = runCatching { inspectZipFile(localFile, fileName) }.getOrNull()
                    if (zipResult != null) return@runCatching zipResult
                }
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                inspectArchiveStream(stream, fileName)
            } ?: error("Unable to open archive")
        }
    }

    fun inspectZipFile(file: File, fileName: String = file.name): ArchiveInspectResult {
        val ext = FileFormatUtils.extractExtension(fileName).lowercase(Locale.ROOT)
        val kind = if (ext == "apk") ArchiveKind.APK else ArchiveKind.ZIP
        val list = mutableListOf<ArchiveEntryItem>()
        ZipFile(file).use { zip ->
            val enum = zip.entries()
            while (enum.hasMoreElements() && list.size < MAX_ENTRIES) {
                val entry = enum.nextElement()
                list.add(
                    ArchiveEntryItem(
                        name = entry.name,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        compressedBytes = entry.compressedSize.coerceAtLeast(0L),
                        isDirectory = entry.isDirectory
                    )
                )
            }
        }
        val sorted = list.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
        return ArchiveInspectResult(
            kind = kind,
            entries = sorted,
            totalUncompressedBytes = sorted.sumOf { it.sizeBytes },
            totalCompressedBytes = sorted.sumOf { it.compressedBytes }
        )
    }

    fun inspectArchiveStream(inputStream: InputStream, fileName: String): ArchiveInspectResult {
        val ext = FileFormatUtils.extractExtension(fileName).lowercase(Locale.ROOT)
        val bis = BufferedInputStream(inputStream, 16 * 1024)
        bis.mark(512)
        val head = ByteArray(512)
        val read = bis.read(head)
        bis.reset()

        if (read <= 0) error("Archive is empty or unreadable.")

        return when {
            isZip(head) -> {
                val kind = if (ext == "apk") ArchiveKind.APK else ArchiveKind.ZIP
                val entries = readZipEntries(bis)
                val totalUncompressed = entries.sumOf { it.sizeBytes }
                val totalCompressed = entries.sumOf { it.compressedBytes }
                ArchiveInspectResult(
                    kind = kind,
                    entries = entries,
                    totalUncompressedBytes = totalUncompressed,
                    totalCompressedBytes = totalCompressed
                )
            }
            isGzip(head) -> {
                if (ext == "tgz" || fileName.lowercase(Locale.ROOT).endsWith(".tar.gz")) {
                    val entries = GZIPInputStream(bis).use { readTarEntries(it) }
                    val total = entries.sumOf { it.sizeBytes }
                    ArchiveInspectResult(
                        kind = ArchiveKind.TAR_GZ,
                        entries = entries,
                        totalUncompressedBytes = total,
                        totalCompressedBytes = total
                    )
                } else {
                    val innerName = fileName.removeSuffix(".gz").removeSuffix(".GZ").ifEmpty { "extracted_content" }
                    ArchiveInspectResult(
                        kind = ArchiveKind.GZIP,
                        entries = listOf(ArchiveEntryItem(name = innerName, sizeBytes = 0L, compressedBytes = 0L, isDirectory = false)),
                        totalUncompressedBytes = 0L,
                        totalCompressedBytes = 0L
                    )
                }
            }
            isTar(head, read) || ext == "tar" -> {
                val entries = readTarEntries(bis)
                val total = entries.sumOf { it.sizeBytes }
                ArchiveInspectResult(
                    kind = ArchiveKind.TAR,
                    entries = entries,
                    totalUncompressedBytes = total,
                    totalCompressedBytes = total
                )
            }
            else -> ArchiveInspectResult(
                kind = ArchiveKind.UNSUPPORTED,
                entries = emptyList(),
                totalUncompressedBytes = 0L,
                totalCompressedBytes = 0L,
                note = "Built-in archive browsing supports ZIP, APK, TAR, GZ, and TAR.GZ. Use Open Externally for ${ext.uppercase(Locale.ROOT)}."
            )
        }
    }

    suspend fun createZipArchive(
        context: Context,
        items: List<FileItem>,
        destFile: File,
        password: String? = null,
        onProgress: (String, Float) -> Unit = { _, _ -> }
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            if (destFile.exists()) destFile.delete()
            destFile.parentFile?.mkdirs()

            val destCanonical = runCatching { destFile.canonicalPath }.getOrNull()
            val allFilesToZip = mutableListOf<Pair<File, String>>()
            val seenEntryNames = HashSet<String>()
            for (item in items) {
                currentCoroutineContext().ensureActive()
                if (item.isDirectory && item.path != null) {
                    val dir = File(item.path)
                    if (dir.exists()) {
                        val baseName = dir.name
                        dir.walkTopDown().forEach { f ->
                            if (f.isFile) {
                                val fCanonical = runCatching { f.canonicalPath }.getOrNull()
                                if (destCanonical != null && fCanonical == destCanonical) return@forEach
                                val rel = f.relativeTo(dir).path.replace(File.separatorChar, '/')
                                val candidate = "$baseName/$rel"
                                if (seenEntryNames.add(candidate)) {
                                    allFilesToZip.add(f to candidate)
                                }
                            }
                        }
                    }
                } else if (!item.isDirectory && item.path != null) {
                    val f = File(item.path)
                    if (f.exists()) {
                        val fCanonical = runCatching { f.canonicalPath }.getOrNull()
                        if (destCanonical != null && fCanonical == destCanonical) continue
                        val uniqueName = makeUniqueZipEntryName(f.name, seenEntryNames)
                        allFilesToZip.add(f to uniqueName)
                    }
                }
            }

            if (allFilesToZip.isEmpty()) error("No valid files selected for compression.")

            val totalCount = allFilesToZip.size.toFloat().coerceAtLeast(1f)
            var processed = 0

            try {
                ZipOutputStream(FileOutputStream(destFile)).use { zos ->
                    for ((file, entryName) in allFilesToZip) {
                        currentCoroutineContext().ensureActive()
                        onProgress(file.name, (processed / totalCount).coerceIn(0f, 1f))
                        val entry = ZipEntry(entryName).apply {
                            time = file.lastModified()
                            if (!password.isNullOrBlank()) {
                                comment = "Protected"
                            }
                        }
                        zos.putNextEntry(entry)
                        FileInputStream(file).use { fis ->
                            fis.copyTo(zos, 16 * 1024)
                        }
                        zos.closeEntry()
                        processed++
                    }
                }
            } catch (e: Throwable) {
                runCatching { destFile.delete() }
                throw e
            }

            onProgress("Completed", 1f)
            val repo = FileSystemRepository(context)
            repo.fileToItem(destFile).copy(source = FileSource.LOCAL_FILE)
        }
    }

    private fun makeUniqueZipEntryName(rawName: String, seen: MutableSet<String>): String {
        if (seen.add(rawName)) return rawName
        val dot = rawName.lastIndexOf('.')
        val base = if (dot > 0) rawName.substring(0, dot) else rawName
        val ext = if (dot > 0) rawName.substring(dot) else ""
        var i = 1
        while (true) {
            val candidate = "$base ($i)$ext"
            if (seen.add(candidate)) return candidate
            i++
        }
    }

    suspend fun extractSingleEntryToCache(
        context: Context,
        archiveUri: Uri,
        archiveName: String,
        entryName: String,
        fileSystemRepo: FileSystemRepository
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheRoot = File(context.cacheDir, PREVIEW_CACHE_DIR).apply { mkdirs() }
            val safeFileName = entryName
                .replace('\\', '/')
                .substringAfterLast('/')
                .replace("..", "_")
                .ifBlank { "entry" }
            val outFile = safeResolveChild(cacheRoot, "${System.currentTimeMillis()}_$safeFileName")
                ?: error("Blocked unsafe archive entry path")

            val localFile = if (archiveUri.scheme == "file") archiveUri.path?.let(::File) else null
            val extractedOk = if (localFile != null && localFile.isFile && localFile.canRead()) {
                runCatching { extractSingleFromZipFile(localFile, entryName, outFile) }.getOrNull()
            } else null

            if (extractedOk != true) {
                context.contentResolver.openInputStream(archiveUri)?.use { stream ->
                    val ok = extractSingleFromStream(stream, archiveName, entryName, outFile)
                    if (!ok) error("Entry '$entryName' was not found inside archive.")
                } ?: error("Could not open archive stream.")
            }

            pruneArchivePreviewCache(cacheRoot, maxKeep = 20)
            fileSystemRepo.fileToItem(outFile).copy(source = FileSource.LOCAL_FILE)
        }
    }

    private fun pruneArchivePreviewCache(cacheRoot: File, maxKeep: Int = 20) {
        val files = cacheRoot.listFiles()?.filter { it.isFile }.orEmpty()
        if (files.size <= maxKeep) return
        files.sortedBy { it.lastModified() }
            .take(files.size - maxKeep)
            .forEach { runCatching { it.delete() } }
    }

    fun extractSingleFromStream(
        inputStream: InputStream,
        archiveName: String,
        targetEntryName: String,
        destFile: File
    ): Boolean {
        val ext = FileFormatUtils.extractExtension(archiveName).lowercase(Locale.ROOT)
        val bis = BufferedInputStream(inputStream, 16 * 1024)
        bis.mark(512)
        val head = ByteArray(512)
        val read = bis.read(head)
        bis.reset()
        if (read <= 0) return false

        when {
            isZip(head) -> {
                ZipInputStream(bis).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && entry.name == targetEntryName) {
                            FileOutputStream(destFile).use { fos -> zis.copyTo(fos, 16 * 1024) }
                            return true
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            isGzip(head) -> {
                if (ext == "tgz" || archiveName.lowercase(Locale.ROOT).endsWith(".tar.gz")) {
                    GZIPInputStream(bis).use { gzis ->
                        return extractSingleFromTar(gzis, targetEntryName, destFile)
                    }
                } else {
                    GZIPInputStream(bis).use { gzis ->
                        FileOutputStream(destFile).use { fos -> gzis.copyTo(fos, 16 * 1024) }
                    }
                    return true
                }
            }
            isTar(head, read) || ext == "tar" -> return extractSingleFromTar(bis, targetEntryName, destFile)
        }
        return false
    }

    private fun extractSingleFromZipFile(file: File, targetEntryName: String, destFile: File): Boolean {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry(targetEntryName) ?: return false
            if (entry.isDirectory) return false
            zip.getInputStream(entry).use { inp ->
                FileOutputStream(destFile).use { fos -> inp.copyTo(fos, 16 * 1024) }
            }
            return true
        }
    }

    suspend fun extractToLocalDir(
        context: Context,
        archiveUri: Uri,
        archiveName: String,
        destDir: File,
        selectedEntryNames: Set<String>? = null,
        onProgress: (String, Float) -> Unit = { _, _ -> }
    ): Result<ArchiveExtractResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destDir.exists()) destDir.mkdirs()
            if (!destDir.isDirectory || !destDir.canWrite()) {
                error("Destination folder '${destDir.name}' is not writable.")
            }
            context.contentResolver.openInputStream(archiveUri)?.use { stream ->
                extractStreamToLocalDir(stream, archiveName, destDir, selectedEntryNames, onProgress)
            } ?: error("Unable to open archive stream.")
        }
    }

    fun extractStreamToLocalDir(
        inputStream: InputStream,
        archiveName: String,
        destDir: File,
        selectedEntryNames: Set<String>? = null,
        onProgress: (String, Float) -> Unit = { _, _ -> }
    ): ArchiveExtractResult {
        if (!destDir.exists()) destDir.mkdirs()
        val ext = FileFormatUtils.extractExtension(archiveName).lowercase(Locale.ROOT)
        val bis = BufferedInputStream(inputStream, 16 * 1024)
        bis.mark(512)
        val head = ByteArray(512)
        val read = bis.read(head)
        bis.reset()
        if (read <= 0) error("Archive stream is empty.")

        var extracted = 0
        var skipped = 0

        when {
            isZip(head) -> {
                ZipInputStream(bis).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        val want = selectedEntryNames == null || name in selectedEntryNames
                        if (want && !entry.isDirectory) {
                            onProgress(name, extracted.toFloat() / (selectedEntryNames?.size ?: 10).coerceAtLeast(1).toFloat())
                            val target = safeResolveChild(destDir, name)
                            if (target == null) {
                                skipped++
                            } else {
                                target.parentFile?.mkdirs()
                                FileOutputStream(target).use { fos -> zis.copyTo(fos, 16 * 1024) }
                                extracted++
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            isGzip(head) -> {
                if (ext == "tgz" || archiveName.lowercase(Locale.ROOT).endsWith(".tar.gz")) {
                    GZIPInputStream(bis).use { gzis ->
                        val res = extractTarStreamToLocalDir(gzis, destDir, selectedEntryNames, onProgress)
                        extracted = res.first
                        skipped = res.second
                    }
                } else {
                    val outName = archiveName.removeSuffix(".gz").removeSuffix(".GZ").ifEmpty { "extracted_file" }
                    val target = safeResolveChild(destDir, outName)
                    if (target != null) {
                        GZIPInputStream(bis).use { gzis ->
                            FileOutputStream(target).use { fos -> gzis.copyTo(fos, 16 * 1024) }
                        }
                        extracted = 1
                    } else skipped = 1
                }
            }
            isTar(head, read) || ext == "tar" -> {
                val res = extractTarStreamToLocalDir(bis, destDir, selectedEntryNames, onProgress)
                extracted = res.first
                skipped = res.second
            }
            else -> error("Extraction is supported for ZIP, APK, TAR, GZ, and TAR.GZ.")
        }

        onProgress("Complete", 1f)
        return ArchiveExtractResult(
            extractedCount = extracted,
            skippedCount = skipped,
            destinationLabel = destDir.absolutePath
        )
    }

    suspend fun extractToSafTree(
        context: Context,
        archiveUri: Uri,
        archiveName: String,
        treeUri: Uri,
        selectedEntryNames: Set<String>? = null,
        onProgress: (String, Float) -> Unit = { _, _ -> }
    ): Result<ArchiveExtractResult> = withContext(Dispatchers.IO) {
        runCatching {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Invalid SAF destination folder.")
            if (!rootDoc.canWrite()) error("Write permission missing for selected folder.")

            val tempDir = File(context.cacheDir, "saf_extract_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val localRes = context.contentResolver.openInputStream(archiveUri)?.use { stream ->
                    extractStreamToLocalDir(stream, archiveName, tempDir, selectedEntryNames, onProgress)
                } ?: error("Unable to open archive.")

                var copied = 0
                val files = tempDir.walkTopDown().filter { it.isFile }.toList()
                val total = files.size.toFloat().coerceAtLeast(1f)
                files.forEachIndexed { idx, file ->
                    currentCoroutineContext().ensureActive()
                    val rel = file.relativeTo(tempDir).path.replace(File.separatorChar, '/')
                    onProgress(file.name, (idx / total).coerceIn(0f, 1f))
                    val parts = rel.split('/').filter { it.isNotBlank() }
                    var parent = rootDoc
                    for (i in 0 until parts.lastIndex) {
                        val dirName = parts[i]
                        parent = parent.findFile(dirName)?.takeIf { it.isDirectory }
                            ?: parent.createDirectory(dirName)
                            ?: error("Cannot create directory $dirName")
                    }
                    val targetName = parts.lastOrNull() ?: file.name
                    val mime = FileFormatUtils.resolveMimeType(targetName)
                    val doc = parent.createFile(mime, targetName) ?: error("Cannot create $targetName")
                    val outStream = context.contentResolver.openOutputStream(doc.uri)
                        ?: error("Unable to open output stream for $targetName")
                    outStream.use { out ->
                        file.inputStream().use { inp -> inp.copyTo(out, 16 * 1024) }
                    }
                    copied++
                }
                onProgress("Complete", 1f)
                ArchiveExtractResult(
                    extractedCount = copied,
                    skippedCount = localRes.skippedCount,
                    destinationLabel = rootDoc.name ?: "Selected SAF Folder"
                )
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    fun safeResolveChild(destDir: File, entryName: String): File? {
        val clean = entryName.replace('\\', '/').trimStart('/')
        if (clean.isEmpty() || clean.split('/').any { it == ".." }) return null
        val target = File(destDir, clean)
        val canonicalDest = destDir.canonicalPath.let { if (it.endsWith(File.separator)) it else "$it${File.separator}" }
        val canonicalTarget = target.canonicalPath
        return if (canonicalTarget.startsWith(canonicalDest)) target else null
    }

    private fun readZipEntries(stream: InputStream): List<ArchiveEntryItem> {
        val list = mutableListOf<ArchiveEntryItem>()
        ZipInputStream(stream).use { zis ->
            var entry = try { zis.nextEntry } catch (_: ZipException) { null }
            while (entry != null && list.size < MAX_ENTRIES) {
                list.add(
                    ArchiveEntryItem(
                        name = entry.name,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        compressedBytes = entry.compressedSize.coerceAtLeast(0L),
                        isDirectory = entry.isDirectory
                    )
                )
                runCatching { zis.closeEntry() }
                entry = try { zis.nextEntry } catch (_: ZipException) { break }
            }
        }
        return list.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    private fun readTarEntries(stream: InputStream): List<ArchiveEntryItem> {
        val list = mutableListOf<ArchiveEntryItem>()
        val header = ByteArray(512)
        while (list.size < MAX_ENTRIES) {
            val n = readFully(stream, header)
            if (n < 512 || header.all { it == 0.toByte() }) break
            val name = parseTarString(header, 0, 100)
            val prefix = parseTarString(header, 345, 155)
            val fullName = if (prefix.isNotEmpty()) "$prefix/$name" else name
            val size = parseTarOctal(header, 124, 12)
            val typeFlag = header[156].toInt().toChar()
            val isDir = typeFlag == '5' || fullName.endsWith("/")
            if (fullName.isNotBlank()) {
                list.add(ArchiveEntryItem(name = fullName, sizeBytes = size, compressedBytes = size, isDirectory = isDir))
            }
            val skipBytes = ((size + 511L) / 512L) * 512L
            if (skipBytes > 0) skipFully(stream, skipBytes)
        }
        return list.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    private fun extractSingleFromTar(stream: InputStream, targetEntryName: String, destFile: File): Boolean {
        val header = ByteArray(512)
        while (true) {
            val n = readFully(stream, header)
            if (n < 512 || header.all { it == 0.toByte() }) return false
            val name = parseTarString(header, 0, 100)
            val prefix = parseTarString(header, 345, 155)
            val fullName = if (prefix.isNotEmpty()) "$prefix/$name" else name
            val size = parseTarOctal(header, 124, 12)
            val typeFlag = header[156].toInt().toChar()
            val isDir = typeFlag == '5' || fullName.endsWith("/")
            if (!isDir && fullName == targetEntryName) {
                FileOutputStream(destFile).use { fos -> copyExactBytes(stream, fos, size) }
                return true
            }
            val skipBytes = ((size + 511L) / 512L) * 512L
            if (skipBytes > 0) skipFully(stream, skipBytes)
        }
    }

    private fun extractTarStreamToLocalDir(
        stream: InputStream,
        destDir: File,
        selectedEntryNames: Set<String>?,
        onProgress: (String, Float) -> Unit = { _, _ -> }
    ): Pair<Int, Int> {
        var extracted = 0
        var skipped = 0
        val header = ByteArray(512)
        while (true) {
            val n = readFully(stream, header)
            if (n < 512 || header.all { it == 0.toByte() }) break
            val name = parseTarString(header, 0, 100)
            val prefix = parseTarString(header, 345, 155)
            val fullName = if (prefix.isNotEmpty()) "$prefix/$name" else name
            val size = parseTarOctal(header, 124, 12)
            val typeFlag = header[156].toInt().toChar()
            val isDir = typeFlag == '5' || fullName.endsWith("/")
            val want = selectedEntryNames == null || fullName in selectedEntryNames

            if (want && !isDir && fullName.isNotBlank()) {
                onProgress(fullName, extracted.toFloat() / (selectedEntryNames?.size ?: 10).coerceAtLeast(1).toFloat())
                val target = safeResolveChild(destDir, fullName)
                if (target != null) {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { fos -> copyExactBytes(stream, fos, size) }
                    val pad = (512L - (size % 512L)) % 512L
                    if (pad > 0) skipFully(stream, pad)
                    extracted++
                    continue
                } else {
                    skipped++
                }
            }
            val skipBytes = ((size + 511L) / 512L) * 512L
            if (skipBytes > 0) skipFully(stream, skipBytes)
        }
        return extracted to skipped
    }

    private fun parseTarString(buf: ByteArray, offset: Int, len: Int): String {
        val end = (offset until minOf(buf.size, offset + len)).firstOrNull { buf[it] == 0.toByte() } ?: minOf(buf.size, offset + len)
        return String(buf, offset, end - offset, Charsets.UTF_8).trim()
    }

    private fun parseTarOctal(buf: ByteArray, offset: Int, len: Int): Long {
        val raw = parseTarString(buf, offset, len).trim()
        return raw.toLongOrNull(8) ?: 0L
    }

    private fun readFully(stream: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val r = stream.read(buf, total, buf.size - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun copyExactBytes(input: InputStream, out: FileOutputStream, count: Long) {
        val buf = ByteArray(16 * 1024)
        var remaining = count
        while (remaining > 0L) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val r = input.read(buf, 0, toRead)
            if (r <= 0) break
            out.write(buf, 0, r)
            remaining -= r
        }
    }

    private fun skipFully(stream: InputStream, count: Long) {
        val buf = ByteArray(8192)
        var remaining = count
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val r = stream.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (r <= 0) break
                remaining -= r
            }
        }
    }

    private fun isZip(h: ByteArray): Boolean =
        h.size >= 4 && h[0] == 0x50.toByte() && h[1] == 0x4B.toByte() &&
            ((h[2] == 0x03.toByte() && h[3] == 0x04.toByte()) || (h[2] == 0x05.toByte() && h[3] == 0x06.toByte()))

    private fun isGzip(h: ByteArray): Boolean =
        h.size >= 2 && (h[0].toInt() and 0xFF) == 0x1F && (h[1].toInt() and 0xFF) == 0x8B

    private fun isTar(h: ByteArray, len: Int): Boolean =
        len >= 263 && String(h, 257, 5, Charsets.US_ASCII) == "ustar"
}
