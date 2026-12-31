package com.example.data.installer

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ApkSignResult(
    val signedFile: File,
    val signatureScheme: String,
    val digestAlgorithm: String,
    val entryCountSigned: Int,
    val certificateSubject: String
)

/**
 * Pure Kotlin APK v1 (JAR) signer using Android's built-in JCA (RSA-2048 + SHA-256).
 * Generates a self-signed X.509 v3 certificate and a DER-encoded PKCS#7 SignedData block
 * under META-INF/SYLDE.RSA alongside META-INF/MANIFEST.MF and META-INF/SYLDE.SF.
 *
 * Note: Android 11+ (targetSdk >= 30) requires APK Signature Scheme v2/v3 (apksigner)
 * for installation on modern devices; callers must communicate this honestly to users.
 */
object ApkV1Signer {

    private const val SUBJECT_CN = "SYLDE Local Rebuilder"
    private const val STREAM_BUF_SIZE = 32 * 1024

    fun signZipV1(
        unsignedApk: File,
        signedOutputApk: File,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<ApkSignResult> = runCatching {
        require(unsignedApk.isFile && unsignedApk.canRead()) { "Unsigned APK is unreadable." }
        if (unsignedApk.canonicalPath == signedOutputApk.canonicalPath) {
            error("Refusing to sign APK in-place over input file.")
        }

        val keyPair = generateLocalSigningKeyPair()
        val serial = BigInteger.valueOf(System.currentTimeMillis().coerceAtLeast(1L))
        val notBefore = Date(System.currentTimeMillis() - 86_400_000L)
        val notAfter = Date(System.currentTimeMillis() + 365L * 10L * 86_400_000L)

        val x509CertDer = buildSelfSignedX509CertDer(keyPair, serial, notBefore, notAfter)

        val manifestSb = StringBuilder(8192)
        manifestSb.append("Manifest-Version: 1.0\r\n")
        manifestSb.append("Created-By: SYLDE Local APK Rebuilder\r\n\r\n")

        val entrySections = mutableListOf<Pair<String, String>>()
        val sigEntriesToSkip = mutableSetOf<String>()

        ZipFile(unsignedApk).use { zip ->
            val allEntries = zip.entries().toList()
            val total = allEntries.size.toFloat().coerceAtLeast(1f)
            var idx = 0

            for (entry in allEntries) {
                idx++
                val name = entry.name
                if (entry.isDirectory) continue
                if (ApkEditorEngine.isSignatureMetaEntry(name)) {
                    sigEntriesToSkip.add(name)
                    continue
                }
                onProgress((idx / total) * 0.45f, "Hashing $name")
                val digestB64 = sha256Base64(zip.getInputStream(entry))
                val section = buildString {
                    appendFoldedLine(this, "Name: $name")
                    append("SHA-256-Digest: $digestB64\r\n\r\n")
                }
                manifestSb.append(section)
                entrySections.add(name to section)
            }
        }

        val manifestBytes = manifestSb.toString().toByteArray(Charsets.UTF_8)
        val manifestDigestB64 = Base64.encodeToString(sha256(manifestBytes), Base64.NO_WRAP)

        val sfSb = StringBuilder(manifestBytes.size + 512)
        sfSb.append("Signature-Version: 1.0\r\n")
        sfSb.append("Created-By: SYLDE Local APK Rebuilder\r\n")
        sfSb.append("SHA-256-Digest-Manifest: $manifestDigestB64\r\n\r\n")
        for ((name, section) in entrySections) {
            val secDigest = Base64.encodeToString(sha256(section.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            appendFoldedLine(sfSb, "Name: $name")
            sfSb.append("SHA-256-Digest: $secDigest\r\n\r\n")
        }
        val sfBytes = sfSb.toString().toByteArray(Charsets.UTF_8)

        onProgress(0.55f, "Generating PKCS#7 v1 signature")
        val signer = Signature.getInstance("SHA256withRSA").apply {
            initSign(keyPair.private)
            update(sfBytes)
        }
        val rawSigBytes = signer.sign()
        val pkcs7Der = buildPkcs7SignedDataDer(
            x509CertDer = x509CertDer,
            serial = serial,
            signatureBytes = rawSigBytes
        )

        signedOutputApk.parentFile?.mkdirs()
        if (signedOutputApk.exists()) signedOutputApk.delete()

        try {
            ZipFile(unsignedApk).use { srcZip ->
                val allEntries = srcZip.entries().toList()
                val total = allEntries.size.toFloat().coerceAtLeast(1f)
                var copied = 0
                val buffer = ByteArray(STREAM_BUF_SIZE)

                ZipOutputStream(FileOutputStream(signedOutputApk)).use { zos ->
                    // Write signature metadata entries first for fast verification
                    writeStoredOrDeflated(zos, "META-INF/MANIFEST.MF", manifestBytes)
                    writeStoredOrDeflated(zos, "META-INF/SYLDE.SF", sfBytes)
                    writeStoredOrDeflated(zos, "META-INF/SYLDE.RSA", pkcs7Der)

                    for (entry in allEntries) {
                        copied++
                        val name = entry.name
                        if (name in sigEntriesToSkip || ApkEditorEngine.isSignatureMetaEntry(name)) continue
                        onProgress(0.6f + (copied / total) * 0.38f, "Signing $name")

                        if (entry.isDirectory) {
                            zos.putNextEntry(ZipEntry(name).apply {
                                time = entry.time.takeIf { it >= 0L } ?: System.currentTimeMillis()
                            })
                            zos.closeEntry()
                        } else if (entry.method == ZipEntry.STORED && entry.size >= 0L && entry.crc >= 0L) {
                            val newEntry = ZipEntry(name).apply {
                                method = ZipEntry.STORED
                                size = entry.size
                                compressedSize = entry.size
                                crc = entry.crc
                                time = entry.time.takeIf { it >= 0L } ?: System.currentTimeMillis()
                            }
                            zos.putNextEntry(newEntry)
                            srcZip.getInputStream(entry).use { inp ->
                                var r = inp.read(buffer)
                                while (r >= 0) {
                                    if (r > 0) zos.write(buffer, 0, r)
                                    r = inp.read(buffer)
                                }
                            }
                            zos.closeEntry()
                        } else {
                            val newEntry = ZipEntry(name).apply {
                                method = ZipEntry.DEFLATED
                                time = entry.time.takeIf { it >= 0L } ?: System.currentTimeMillis()
                            }
                            zos.putNextEntry(newEntry)
                            srcZip.getInputStream(entry).use { inp ->
                                var r = inp.read(buffer)
                                while (r >= 0) {
                                    if (r > 0) zos.write(buffer, 0, r)
                                    r = inp.read(buffer)
                                }
                            }
                            zos.closeEntry()
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            runCatching { signedOutputApk.delete() }
            throw t
        }

        onProgress(1f, "Signed ${entrySections.size} entries")
        ApkSignResult(
            signedFile = signedOutputApk,
            signatureScheme = "APK v1 (JAR)",
            digestAlgorithm = "SHA-256 / RSA-2048",
            entryCountSigned = entrySections.size,
            certificateSubject = "CN=$SUBJECT_CN"
        )
    }

    private fun generateLocalSigningKeyPair(): KeyPair {
        return KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048)
        }.generateKeyPair()
    }

    private fun writeStoredOrDeflated(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name).apply {
            method = ZipEntry.DEFLATED
            time = System.currentTimeMillis()
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun sha256Base64(input: java.io.InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(STREAM_BUF_SIZE)
        input.use { s ->
            var r = s.read(buf)
            while (r >= 0) {
                if (r > 0) md.update(buf, 0, r)
                r = s.read(buf)
            }
        }
        return Base64.encodeToString(md.digest(), Base64.NO_WRAP)
    }

    private fun appendFoldedLine(sb: StringBuilder, line: String) {
        val bytes = line.toByteArray(Charsets.UTF_8)
        if (bytes.size <= 70) {
            sb.append(line).append("\r\n")
            return
        }
        var offset = 0
        var first = true
        while (offset < line.length) {
            val maxChars = if (first) 70 else 69
            var end = (offset + maxChars).coerceAtMost(line.length)
            // Keep UTF-8 chunk <= 70 bytes safely
            while (end > offset && line.substring(offset, end).toByteArray(Charsets.UTF_8).size > maxChars) {
                end--
            }
            if (!first) sb.append(' ')
            sb.append(line, offset, end).append("\r\n")
            offset = end
            first = false
        }
    }

    // ---- Minimal ASN.1 DER encoder for X.509 v3 cert & PKCS#7 SignedData ----

    private val OID_COMMON_NAME = intArrayOf(2, 5, 4, 3)
    private val OID_SHA256 = intArrayOf(2, 16, 840, 1, 101, 3, 4, 2, 1)
    private val OID_RSA_ENCRYPTION = intArrayOf(1, 2, 840, 113549, 1, 1, 1)
    private val OID_SHA256_WITH_RSA = intArrayOf(1, 2, 840, 113549, 1, 1, 11)
    private val OID_DATA = intArrayOf(1, 2, 840, 113549, 1, 7, 1)
    private val OID_SIGNED_DATA = intArrayOf(1, 2, 840, 113549, 1, 7, 2)

    private fun buildNameDer(cn: String): ByteArray {
        val atv = derSeq(derOid(OID_COMMON_NAME), derUtf8String(cn))
        return derSeq(derSet(atv))
    }

    private fun buildAlgId(oid: IntArray): ByteArray = derSeq(derOid(oid), derNull())

    private fun buildSelfSignedX509CertDer(
        keyPair: KeyPair,
        serial: BigInteger,
        notBefore: Date,
        notAfter: Date
    ): ByteArray {
        val name = buildNameDer(SUBJECT_CN)
        val version = derTagged(0xA0, derInteger(BigInteger.valueOf(2))) // v3
        val validity = derSeq(derUtcTime(notBefore), derUtcTime(notAfter))
        val spki = keyPair.public.encoded // Already DER SubjectPublicKeyInfo
        val tbs = derSeq(
            version,
            derInteger(serial),
            buildAlgId(OID_SHA256_WITH_RSA),
            name,
            validity,
            name,
            spki
        )
        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(keyPair.private)
            update(tbs)
        }.sign()

        return derSeq(
            tbs,
            buildAlgId(OID_SHA256_WITH_RSA),
            derBitString(sig)
        )
    }

    private fun buildPkcs7SignedDataDer(
        x509CertDer: ByteArray,
        serial: BigInteger,
        signatureBytes: ByteArray
    ): ByteArray {
        val issuerAndSerial = derSeq(buildNameDer(SUBJECT_CN), derInteger(serial))
        val signerInfo = derSeq(
            derInteger(BigInteger.ONE), // version 1
            issuerAndSerial,
            buildAlgId(OID_SHA256),
            buildAlgId(OID_RSA_ENCRYPTION),
            derOctetString(signatureBytes)
        )
        val signedData = derSeq(
            derInteger(BigInteger.ONE), // version 1
            derSet(buildAlgId(OID_SHA256)), // digestAlgorithms
            derSeq(derOid(OID_DATA)), // detached encapContentInfo
            derTagged(0xA0, x509CertDer), // [0] IMPLICIT certificates
            derSet(signerInfo) // signerInfos
        )
        return derSeq(
            derOid(OID_SIGNED_DATA),
            derTagged(0xA0, signedData)
        )
    }

    private fun derSeq(vararg items: ByteArray): ByteArray = derWrap(0x30, concat(*items))
    private fun derSet(vararg items: ByteArray): ByteArray = derWrap(0x31, concat(*items))
    private fun derTagged(tag: Int, content: ByteArray): ByteArray = derWrap(tag, content)
    private fun derInteger(value: BigInteger): ByteArray = derWrap(0x02, value.toByteArray())
    private fun derOctetString(bytes: ByteArray): ByteArray = derWrap(0x04, bytes)
    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)
    private fun derUtf8String(value: String): ByteArray = derWrap(0x0C, value.toByteArray(Charsets.UTF_8))

    private fun derBitString(bytes: ByteArray): ByteArray {
        val payload = ByteArray(bytes.size + 1)
        payload[0] = 0x00 // zero unused bits
        System.arraycopy(bytes, 0, payload, 1, bytes.size)
        return derWrap(0x03, payload)
    }

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derWrap(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val tmp = ByteArray(5)
            var len = 0
            tmp[len++] = (v and 0x7F).toByte()
            v = v ushr 7
            while (v > 0) {
                tmp[len++] = ((v and 0x7F) or 0x80).toByte()
                v = v ushr 7
            }
            for (j in len - 1 downTo 0) out.write(tmp[j].toInt())
        }
        return derWrap(0x06, out.toByteArray())
    }

    private fun derWrap(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(content.size + 6)
        out.write(tag)
        val len = content.size
        when {
            len < 0x80 -> out.write(len)
            len <= 0xFF -> {
                out.write(0x81)
                out.write(len)
            }
            len <= 0xFFFF -> {
                out.write(0x82)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0x84)
                out.write((len ushr 24) and 0xFF)
                out.write((len ushr 16) and 0xFF)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        var total = 0
        for (a in arrays) total += a.size
        val out = ByteArray(total)
        var pos = 0
        for (a in arrays) {
            System.arraycopy(a, 0, out, pos, a.size)
            pos += a.size
        }
        return out
    }
}
