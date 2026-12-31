package com.example.data.installer

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ApkEntryMeta(
    val name: String,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val isDirectory: Boolean,
    val method: Int,
    val isEditableText: Boolean,
    val isSignatureFile: Boolean
)

data class ApkPackageSummary(
    val packageName: String?,
    val versionName: String?,
    val versionCode: Long?,
    val minSdk: Int?,
    val targetSdk: Int?,
    val dexCount: Int,
    val resourceCount: Int,
    val nativeLibCount: Int,
    val assetCount: Int,
    val hasV1SignatureFiles: Boolean,
    val totalEntries: Int
)

data class ApkInspectSnapshot(
    val stagedSourceFile: File,
    val isTemporarySourceCopy: Boolean,
    val summary: ApkPackageSummary,
    val entries: List<ApkEntryMeta>
)

data class ApkRebuildResult(
    val outputFile: File,
    val entryCount: Int,
    val outputSizeBytes: Long,
    val strippedSignatureFiles: Int,
    val modificationsApplied: Int,
    val integrityVerified: Boolean,
    val isSigned: Boolean,
    val signatureScheme: String? = null,
    val statusNote: String
)

data class DecodedTextEntry(
    val text: String,
    val encodingName: String
)

data class ApkEditPlan(
    val deletedEntries: Set<String> = emptySet(),
    val renamedEntries: Map<String, String> = emptyMap(),
    val replacedTextEntries: Map<String, String> = emptyMap(),
    val replacedBinaryEntries: Map<String, ByteArray> = emptyMap(),
    val addedFiles: Map<String, ByteArray> = emptyMap(),
    val addedDirectories: Set<String> = emptySet()
) {
    val hasChanges: Boolean
        get() = deletedEntries.isNotEmpty() ||
            renamedEntries.isNotEmpty() ||
            replacedTextEntries.isNotEmpty() ||
            replacedBinaryEntries.isNotEmpty() ||
            addedFiles.isNotEmpty() ||
            addedDirectories.isNotEmpty()

    val changeCount: Int
        get() = deletedEntries.size + renamedEntries.size + replacedTextEntries.size +
            replacedBinaryEntries.size + addedFiles.size + addedDirectories.size
}

object ApkEditorEngine {

    private const val STREAM_BUFFER_SIZE = 32 * 1024
    private const val MAX_EDITABLE_TEXT_BYTES = 256 * 1024
    private const val WORK_CACHE_DIR = "apk_editor_work"

    private val TEXT_EDITABLE_EXTENSIONS = setOf(
        "txt", "json", "properties", "ini", "cfg", "conf", "yaml", "yml",
        "md", "csv", "tsv", "html", "htm", "js", "ts", "css", "xml",
        "kt", "java", "py", "sql", "sh", "gradle", "kts", "svg", "log",
        "smali", "pro", "version", "sf", "mf"
    )

    fun isSafeArchiveEntryPath(rawPath: String): Boolean {
        if (rawPath.isBlank()) return false
        if (rawPath.contains('\u0000') || rawPath.contains('\\')) return false
        if (rawPath.startsWith('/')) return false
        if (rawPath.length >= 2 && rawPath[1] == ':' && rawPath[0].isLetter()) return false
        val segments = rawPath.split('/')
        return segments.none { it == ".." || it == "." }
    }

    fun isEditableTextEntry(entryName: String): Boolean {
        val lower = entryName.lowercase(Locale.ROOT)
        if (lower.endsWith("/")) return false
        if (lower == "androidmanifest.xml") return false // Binary AXML in compiled APKs
        if (lower.startsWith("res/") && lower.endsWith(".xml")) return false // Compiled binary XML
        val ext = lower.substringAfterLast('.', "")
        return ext in TEXT_EDITABLE_EXTENSIONS
    }

    fun isSignatureMetaEntry(entryName: String): Boolean {
        val upper = entryName.uppercase(Locale.ROOT)
        if (!upper.startsWith("META-INF/")) return false
        return upper.endsWith(".SF") ||
            upper.endsWith(".RSA") ||
            upper.endsWith(".DSA") ||
            upper.endsWith(".EC") ||
            upper == "META-INF/MANIFEST.MF"
    }

    suspend fun openForInspection(
        context: Context,
        uri: Uri,
        fileName: String
    ): Result<ApkInspectSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val localFile = if (uri.scheme == "file") uri.path?.let(::File) else null
            val sourceFile: File
            val isTempCopy: Boolean
            if (localFile != null && localFile.isFile && localFile.canRead()) {
                sourceFile = localFile
                isTempCopy = false
            } else {
                val workDir = File(context.cacheDir, WORK_CACHE_DIR).apply { mkdirs() }
                pruneOldWorkFiles(workDir, maxKeep = 4)
                val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "package.apk" }
                val copied = File(workDir, "src_${UUID.randomUUID()}_$safeName")
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Unable to open APK stream for inspection.")
                try {
                    input.use { src ->
                        FileOutputStream(copied).use { dst ->
                            src.copyTo(dst, STREAM_BUFFER_SIZE)
                        }
                    }
                } catch (e: Throwable) {
                    runCatching { copied.delete() }
                    throw e
                }
                if (copied.length() <= 0L) {
                    runCatching { copied.delete() }
                    error("APK file is empty (0 bytes).")
                }
                sourceFile = copied
                isTempCopy = true
            }

            inspectLocalFile(context, sourceFile, isTempCopy)
        }
    }

    fun inspectLocalFile(
        context: Context?,
        sourceFile: File,
        isTemporarySourceCopy: Boolean = false
    ): ApkInspectSnapshot {
        val entries = mutableListOf<ApkEntryMeta>()
        var dexCount = 0
        var resCount = 0
        var libCount = 0
        var assetCount = 0
        var hasSig = false

        ZipFile(sourceFile).use { zip ->
            val enum = zip.entries()
            while (enum.hasMoreElements()) {
                val e = enum.nextElement()
                val name = e.name
                val lower = name.lowercase(Locale.ROOT)
                val isSig = isSignatureMetaEntry(name)
                if (isSig) hasSig = true
                if (!e.isDirectory) {
                    when {
                        lower.endsWith(".dex") -> dexCount++
                        lower.startsWith("res/") || lower == "resources.arsc" -> resCount++
                        lower.startsWith("lib/") -> libCount++
                        lower.startsWith("assets/") -> assetCount++
                    }
                }
                entries.add(
                    ApkEntryMeta(
                        name = name,
                        sizeBytes = e.size.coerceAtLeast(0L),
                        compressedBytes = e.compressedSize.coerceAtLeast(0L),
                        isDirectory = e.isDirectory,
                        method = e.method,
                        isEditableText = isEditableTextEntry(name) &&
                            e.size in 0..MAX_EDITABLE_TEXT_BYTES.toLong(),
                        isSignatureFile = isSig
                    )
                )
            }
        }

        val sorted = entries.sortedWith(
            compareByDescending<ApkEntryMeta> { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )

        val pkgInfo = context?.let { ctx ->
            runCatching {
                val pm = ctx.packageManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(sourceFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(sourceFile.absolutePath, 0)
                }
            }.getOrNull()
        }

        val verCode = pkgInfo?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
            else {
                @Suppress("DEPRECATION")
                it.versionCode.toLong()
            }
        }

        val summary = ApkPackageSummary(
            packageName = pkgInfo?.packageName,
            versionName = pkgInfo?.versionName,
            versionCode = verCode,
            minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) pkgInfo?.applicationInfo?.minSdkVersion else null,
            targetSdk = pkgInfo?.applicationInfo?.targetSdkVersion,
            dexCount = dexCount,
            resourceCount = resCount,
            nativeLibCount = libCount,
            assetCount = assetCount,
            hasV1SignatureFiles = hasSig,
            totalEntries = sorted.size
        )

        return ApkInspectSnapshot(
            stagedSourceFile = sourceFile,
            isTemporarySourceCopy = isTemporarySourceCopy,
            summary = summary,
            entries = sorted
        )
    }

    suspend fun readTextEntry(sourceFile: File, entryName: String): Result<String> =
        readTextEntryWithEncoding(sourceFile, entryName).map { it.text }

    suspend fun readTextEntryWithEncoding(sourceFile: File, entryName: String): Result<DecodedTextEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = extractEntryBytesBoundedInternal(sourceFile, entryName, MAX_EDITABLE_TEXT_BYTES, failIfTruncated = true)
                decodeTextWithEncoding(raw)
            }
        }

    fun decodeTextWithEncoding(bytes: ByteArray): DecodedTextEntry {
        if (bytes.size >= 3 && (bytes[0].toInt() and 0xFF) == 0xEF && (bytes[1].toInt() and 0xFF) == 0xBB && (bytes[2].toInt() and 0xFF) == 0xBF) {
            return DecodedTextEntry(String(bytes, 3, bytes.size - 3, Charsets.UTF_8), "UTF-8 BOM")
        }
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xFE) {
            return DecodedTextEntry(String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE), "UTF-16 LE")
        }
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFE && (bytes[1].toInt() and 0xFF) == 0xFF) {
            return DecodedTextEntry(String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE), "UTF-16 BE")
        }
        if (bytes.any { it == 0.toByte() }) {
            error("Entry contains binary NUL bytes and cannot be edited as text.")
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        val badChars = utf8.count { it == '\uFFFD' }
        return if (badChars > 0 && bytes.isNotEmpty() && (badChars.toFloat() / bytes.size) > 0.02f) {
            DecodedTextEntry(String(bytes, Charsets.ISO_8859_1), "ISO-8859-1")
        } else {
            DecodedTextEntry(utf8, "UTF-8")
        }
    }

    suspend fun extractEntryBytesBounded(
        sourceFile: File,
        entryName: String,
        maxBytes: Int = 2 * 1024 * 1024
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching { extractEntryBytesBoundedInternal(sourceFile, entryName, maxBytes, failIfTruncated = false) }
    }

    private fun extractEntryBytesBoundedInternal(
        sourceFile: File,
        entryName: String,
        maxBytes: Int,
        failIfTruncated: Boolean
    ): ByteArray {
        ZipFile(sourceFile).use { zip ->
            val entry = zip.getEntry(entryName)
                ?: error("Entry '$entryName' not found in APK.")
            if (entry.isDirectory) error("Cannot read a directory entry.")
            zip.getInputStream(entry).use { inp ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (total < maxBytes) {
                    val r = inp.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (r <= 0) break
                    out.write(buf, 0, r)
                    total += r
                }
                if (failIfTruncated && inp.read() >= 0) {
                    error("Entry exceeds ${maxBytes / 1024} KB direct-edit limit.")
                }
                return out.toByteArray()
            }
        }
    }

    suspend fun extractSingleEntryToDir(
        sourceFile: File,
        entryName: String,
        destDir: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isSafeArchiveEntryPath(entryName)) error("Unsafe archive entry path blocked.")
            if (!destDir.exists()) destDir.mkdirs()
            val fileName = entryName.substringAfterLast('/').ifBlank { "entry.bin" }
            val safeFile = File(destDir, fileName)
            val destCanonical = destDir.canonicalPath
            val targetCanonical = safeFile.canonicalPath
            if (!targetCanonical.startsWith(destCanonical + File.separator) && targetCanonical != destCanonical) {
                error("ZIP-slip path blocked.")
            }
            ZipFile(sourceFile).use { zip ->
                val entry = zip.getEntry(entryName) ?: error("Entry '$entryName' not found.")
                if (entry.isDirectory) error("Cannot extract a directory entry directly.")
                zip.getInputStream(entry).use { inp ->
                    FileOutputStream(safeFile).use { fos ->
                        inp.copyTo(fos, STREAM_BUFFER_SIZE)
                    }
                }
            }
            safeFile
        }
    }

    suspend fun rebuildToNewFile(
        sourceFile: File,
        outputDir: File,
        originalFileName: String,
        plan: ApkEditPlan,
        signOutput: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<ApkRebuildResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.isFile || !sourceFile.canRead()) {
                error("Source APK file is no longer accessible.")
            }
            if (!outputDir.exists()) outputDir.mkdirs()
            if (!outputDir.isDirectory || !outputDir.canWrite()) {
                error("Output directory '${outputDir.name}' is not writable.")
            }

            // Validate all staged paths against ZIP-slip before starting work
            for ((_, newName) in plan.renamedEntries) {
                val clean = newName.trimStart('/')
                if (!isSafeArchiveEntryPath(clean)) error("Unsafe rename path blocked: $newName")
            }
            for (rawDir in plan.addedDirectories) {
                val clean = rawDir.trimStart('/')
                if (!isSafeArchiveEntryPath(clean)) error("Unsafe directory path blocked: $rawDir")
            }
            for (rawName in plan.addedFiles.keys) {
                val clean = rawName.trimStart('/')
                if (!isSafeArchiveEntryPath(clean)) error("Unsafe added file path blocked: $rawName")
            }

            val isXapkBundle = originalFileName.lowercase(Locale.ROOT).endsWith(".xapk")
            val shouldSignV1 = signOutput && !isXapkBundle
            val outExt = if (isXapkBundle) "xapk" else "apk"
            val baseName = originalFileName
                .substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "app" }
            val stamp = System.currentTimeMillis()
            val unsignedTempFile = if (shouldSignV1) {
                File(outputDir, ".${baseName}_unsigned_$stamp.tmp.$outExt")
            } else {
                File(outputDir, "${baseName}_rebuilt_$stamp.$outExt")
            }
            val destFile = if (shouldSignV1) {
                File(outputDir, "${baseName}_rebuilt_signed_$stamp.$outExt")
            } else {
                unsignedTempFile
            }
            val sourceCanonical = runCatching { sourceFile.canonicalPath }.getOrNull()
            val destCanonical = runCatching { destFile.canonicalPath }.getOrNull()
            if (sourceCanonical != null && sourceCanonical == destCanonical) {
                error("Refusing to overwrite original package file.")
            }

            val stripOldSignatures = plan.hasChanges && !isXapkBundle
            val writtenNames = HashSet<String>()
            var strippedSigCount = 0
            var writtenEntries = 0

            try {
                ZipFile(sourceFile).use { srcZip ->
                    val allEntries = srcZip.entries().toList()
                    val total = (allEntries.size + plan.addedFiles.size + plan.addedDirectories.size)
                        .toFloat()
                        .coerceAtLeast(1f)
                    var processed = 0

                    ZipOutputStream(FileOutputStream(unsignedTempFile)).use { zos ->
                        val buffer = ByteArray(STREAM_BUFFER_SIZE)
                        for (srcEntry in allEntries) {
                            currentCoroutineContext().ensureActive()
                            processed++
                            val origName = srcEntry.name

                            if (origName in plan.deletedEntries) {
                                continue
                            }
                            if (stripOldSignatures && isSignatureMetaEntry(origName)) {
                                strippedSigCount++
                                continue
                            }

                            val targetName = (plan.renamedEntries[origName] ?: origName).replace('\\', '/').trimStart('/')
                            if (!isSafeArchiveEntryPath(targetName) || !writtenNames.add(targetName)) {
                                continue
                            }

                            val progressScale = if (shouldSignV1) 0.55f else 0.96f
                            onProgress((processed / total).coerceIn(0f, progressScale), targetName)

                            if (srcEntry.isDirectory) {
                                val dirEntryName = if (targetName.endsWith('/')) targetName else "$targetName/"
                                val dirEntry = ZipEntry(dirEntryName).apply {
                                    time = srcEntry.time.takeIf { it >= 0L } ?: System.currentTimeMillis()
                                }
                                zos.putNextEntry(dirEntry)
                                zos.closeEntry()
                                writtenEntries++
                                continue
                            }

                            val overriddenBinary = plan.replacedBinaryEntries[origName]
                                ?: plan.replacedBinaryEntries[targetName]
                            val overriddenText = plan.replacedTextEntries[origName]
                                ?: plan.replacedTextEntries[targetName]

                            if (overriddenBinary != null) {
                                writeEntryBytes(zos, targetName, overriddenBinary, srcEntry.method)
                                writtenEntries++
                            } else if (overriddenText != null) {
                                val bytes = overriddenText.toByteArray(Charsets.UTF_8)
                                writeEntryBytes(zos, targetName, bytes, srcEntry.method)
                                writtenEntries++
                            } else if (srcEntry.method == ZipEntry.STORED) {
                                val tmpEntryBytes = if (srcEntry.size >= 0L && srcEntry.crc >= 0L) {
                                    null
                                } else {
                                    srcZip.getInputStream(srcEntry).use { it.readBytes() }
                                }
                                if (tmpEntryBytes != null) {
                                    writeEntryBytes(zos, targetName, tmpEntryBytes, ZipEntry.STORED)
                                } else {
                                    val newEntry = ZipEntry(targetName).apply {
                                        method = ZipEntry.STORED
                                        size = srcEntry.size
                                        compressedSize = srcEntry.size
                                        crc = srcEntry.crc
                                        time = srcEntry.time.takeIf { it >= 0L } ?: System.currentTimeMillis()
                                    }
                                    zos.putNextEntry(newEntry)
                                    srcZip.getInputStream(srcEntry).use { inp ->
                                        var r = inp.read(buffer)
                                        while (r >= 0) {
                                            currentCoroutineContext().ensureActive()
                                            if (r > 0) zos.write(buffer, 0, r)
                                            r = inp.read(buffer)
                                        }
                                    }
                                    zos.closeEntry()
                                }
                                writtenEntries++
                            } else {
                                val newEntry = ZipEntry(targetName).apply {
                                    method = ZipEntry.DEFLATED
                                    time = srcEntry.time.takeIf { it >= 0L } ?: System.currentTimeMillis()
                                }
                                zos.putNextEntry(newEntry)
                                srcZip.getInputStream(srcEntry).use { inp ->
                                    var r = inp.read(buffer)
                                    while (r >= 0) {
                                        currentCoroutineContext().ensureActive()
                                        if (r > 0) zos.write(buffer, 0, r)
                                        r = inp.read(buffer)
                                    }
                                }
                                zos.closeEntry()
                                writtenEntries++
                            }
                        }

                        // Write added directories
                        for (rawDir in plan.addedDirectories) {
                            currentCoroutineContext().ensureActive()
                            val clean = rawDir.replace('\\', '/').trimStart('/').let {
                                if (it.endsWith('/')) it else "$it/"
                            }
                            if (clean != "/" && isSafeArchiveEntryPath(clean) && writtenNames.add(clean)) {
                                zos.putNextEntry(ZipEntry(clean))
                                zos.closeEntry()
                                writtenEntries++
                            }
                        }

                        // Write added files
                        for ((rawName, bytes) in plan.addedFiles) {
                            currentCoroutineContext().ensureActive()
                            val clean = rawName.replace('\\', '/').trimStart('/')
                            if (isSafeArchiveEntryPath(clean) && writtenNames.add(clean)) {
                                onProgress(if (signOutput) 0.58f else 0.97f, clean)
                                writeEntryBytes(zos, clean, bytes, ZipEntry.DEFLATED)
                                writtenEntries++
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                runCatching { unsignedTempFile.delete() }
                if (shouldSignV1) runCatching { destFile.delete() }
                throw e
            }

            var signedScheme: String? = null
            var isActuallySigned = false
            var signFailureNote: String? = null

            if (shouldSignV1) {
                onProgress(0.60f, "Signing APK (v1 JAR)...")
                val signRes = ApkV1Signer.signZipV1(unsignedTempFile, destFile) { p, label ->
                    onProgress(0.60f + p * 0.35f, label)
                }
                runCatching { unsignedTempFile.delete() }
                signRes.onSuccess { sr ->
                    signedScheme = sr.signatureScheme
                    isActuallySigned = true
                }.onFailure { err ->
                    signFailureNote = "Signing failed: ${err.message ?: "unknown error"}"
                    throw err
                }
            }

            // Re-open the newly rebuilt APK with ZipFile to verify ZIP central-directory integrity.
            var hasManifestMf = false
            var hasSf = false
            var hasRsa = false
            val seenVerifyNames = HashSet<String>()
            var duplicateCount = 0
            var unsafeCount = 0
            val verifiedCount = ZipFile(destFile).use { verifyZip ->
                var c = 0
                val enum = verifyZip.entries()
                while (enum.hasMoreElements()) {
                    val e = enum.nextElement()
                    val upper = e.name.uppercase(Locale.ROOT)
                    if (upper == "META-INF/MANIFEST.MF") hasManifestMf = true
                    if (upper.startsWith("META-INF/") && upper.endsWith(".SF")) hasSf = true
                    if (upper.startsWith("META-INF/") && upper.endsWith(".RSA")) hasRsa = true
                    if (!seenVerifyNames.add(e.name)) duplicateCount++
                    if (!isSafeArchiveEntryPath(e.name)) unsafeCount++
                    c++
                }
                c
            }

            val expectedOk = if (isActuallySigned) {
                hasManifestMf && hasSf && hasRsa && duplicateCount == 0 && unsafeCount == 0
            } else {
                verifiedCount == writtenEntries && duplicateCount == 0 && unsafeCount == 0
            }

            onProgress(1f, "Verified $verifiedCount entries")
            val note = buildString {
                if (isXapkBundle) {
                    append("Rebuilt split-APK bundle ($verifiedCount entries). Original installed app was not modified. ")
                    append("Note: Modifying any inner APK invalidates its original signature; all base and split APKs must share matching v2/v3 signatures to install on Android 11+.")
                } else {
                    append("Rebuilt to a new APK file ($verifiedCount entries). Original APK was not modified.")
                    if (stripOldSignatures && strippedSigCount > 0) {
                        append(" Removed $strippedSigCount invalidated signature file(s).")
                    }
                    when {
                        isActuallySigned -> {
                            append(" Re-signed with local self-signed $signedScheme (SHA-256 / RSA-2048).")
                            append(" Note: Android 11+ (targetSdk 30+) requires v2/v3 signing (apksigner) for installation.")
                        }
                        signFailureNote != null -> append(" $signFailureNote")
                        else -> append(" This output is UNSIGNED — sign it with apksigner (APK Signature Scheme v2/v3) before installing on Android.")
                    }
                }
            }

            ApkRebuildResult(
                outputFile = destFile,
                entryCount = verifiedCount,
                outputSizeBytes = destFile.length(),
                strippedSignatureFiles = strippedSigCount,
                modificationsApplied = plan.changeCount,
                integrityVerified = expectedOk,
                isSigned = isActuallySigned,
                signatureScheme = signedScheme,
                statusNote = note
            )
        }
    }

    fun getDefaultRebuildOutputDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "RebuiltApks").apply { mkdirs() }
    }

    private fun writeEntryBytes(
        zos: ZipOutputStream,
        entryName: String,
        bytes: ByteArray,
        method: Int
    ) {
        val entry = ZipEntry(entryName).apply {
            time = System.currentTimeMillis()
            if (method == ZipEntry.STORED) {
                this.method = ZipEntry.STORED
                size = bytes.size.toLong()
                compressedSize = bytes.size.toLong()
                crc = CRC32().apply { update(bytes) }.value
            } else {
                this.method = ZipEntry.DEFLATED
            }
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun pruneOldWorkFiles(dir: File, maxKeep: Int) {
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        if (files.size <= maxKeep) return
        files.sortedBy { it.lastModified() }
            .take(files.size - maxKeep)
            .forEach { runCatching { it.delete() } }
    }
}
