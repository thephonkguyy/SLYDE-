package com.example.data.installer

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

data class CandidateApkMetadata(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isDebuggable: Boolean,
    val signingCertSha256s: Set<String>,
    val hasSplitRequired: Boolean = false
)

sealed interface ApkVerificationResult {
    data class Verified(
        val sha256Hex: String,
        val matchedCertSha256: String,
        val candidateMetadata: CandidateApkMetadata
    ) : ApkVerificationResult

    data class Rejected(
        val reason: String,
        val code: FailureCode
    ) : ApkVerificationResult

    enum class FailureCode {
        FILE_MISSING_OR_EMPTY,
        CORRUPT_ARCHIVE,
        MISSING_CHECKSUM,
        CHECKSUM_MISMATCH,
        UNREADABLE_APK_METADATA,
        PACKAGE_NAME_MISMATCH,
        VERSION_NOT_NEWER,
        DEBUG_BUILD_REJECTED,
        SIGNING_CERT_MISSING,
        SIGNING_CERT_MISMATCH,
        SPLIT_INCOMPATIBLE
    }
}

/**
 * Cryptographic and compatibility verifier for downloaded SYLDE APK updates.
 * Never allows installing an APK that fails checksum, package, version, debug, split,
 * or signing certificate verification.
 */
class ApkUpdateVerifier(
    private val context: Context? = null,
    private val archiveInspector: ((File) -> CandidateApkMetadata?)? = null
) {

    fun verify(
        apkFile: File,
        expectedSha256: String?,
        installed: InstalledAppIdentity,
        isSplitAsset: Boolean = false,
        requireChecksum: Boolean = true
    ): ApkVerificationResult {
        if (isSplitAsset) {
            return ApkVerificationResult.Rejected(
                reason = "This release provides a split APK bundle instead of a standalone APK. Install it via the APK manager or download the full universal APK.",
                code = ApkVerificationResult.FailureCode.SPLIT_INCOMPATIBLE
            )
        }
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return ApkVerificationResult.Rejected(
                reason = "Downloaded APK file is missing or empty.",
                code = ApkVerificationResult.FailureCode.FILE_MISSING_OR_EMPTY
            )
        }
        if (!hasZipMagicHeader(apkFile)) {
            return ApkVerificationResult.Rejected(
                reason = "Downloaded file is not a valid APK archive.",
                code = ApkVerificationResult.FailureCode.CORRUPT_ARCHIVE
            )
        }

        val normalizedExpected = GithubUpdateConfig.normalizeDigest(expectedSha256)
        if (requireChecksum && normalizedExpected == null) {
            return ApkVerificationResult.Rejected(
                reason = "Release is missing a valid SHA-256 checksum. Installation blocked for security.",
                code = ApkVerificationResult.FailureCode.MISSING_CHECKSUM
            )
        }

        val actualSha256 = computeSha256Hex(apkFile)
        if (normalizedExpected != null && !constantTimeEquals(actualSha256, normalizedExpected)) {
            return ApkVerificationResult.Rejected(
                reason = "SHA-256 checksum mismatch. The downloaded file may be corrupted or tampered with.",
                code = ApkVerificationResult.FailureCode.CHECKSUM_MISMATCH
            )
        }

        val candidate = runCatching {
            archiveInspector?.invoke(apkFile) ?: inspectWithPackageManager(apkFile)
        }.getOrNull() ?: return ApkVerificationResult.Rejected(
            reason = "Unable to inspect APK manifest and signing certificates.",
            code = ApkVerificationResult.FailureCode.UNREADABLE_APK_METADATA
        )

        if (candidate.packageName != installed.packageName) {
            return ApkVerificationResult.Rejected(
                reason = "Package name mismatch (expected ${installed.packageName}, got ${candidate.packageName}).",
                code = ApkVerificationResult.FailureCode.PACKAGE_NAME_MISMATCH
            )
        }

        if (candidate.versionCode <= installed.versionCode) {
            return ApkVerificationResult.Rejected(
                reason = "Update rejected: candidate versionCode (${candidate.versionCode}) is not newer than installed (${installed.versionCode}).",
                code = ApkVerificationResult.FailureCode.VERSION_NOT_NEWER
            )
        }

        if (!installed.isDebuggable && candidate.isDebuggable) {
            return ApkVerificationResult.Rejected(
                reason = "Debug-signed APK rejected. Production updates must be release builds.",
                code = ApkVerificationResult.FailureCode.DEBUG_BUILD_REJECTED
            )
        }

        if (candidate.hasSplitRequired && !installed.hasSplitApks) {
            return ApkVerificationResult.Rejected(
                reason = "APK requires split packages not compatible with a standalone installation.",
                code = ApkVerificationResult.FailureCode.SPLIT_INCOMPATIBLE
            )
        }

        if (installed.signingCertSha256s.isEmpty() || candidate.signingCertSha256s.isEmpty()) {
            return ApkVerificationResult.Rejected(
                reason = "Unable to verify signing certificate against the installed application.",
                code = ApkVerificationResult.FailureCode.SIGNING_CERT_MISSING
            )
        }

        val matchedCert = candidate.signingCertSha256s.firstOrNull { cand ->
            installed.signingCertSha256s.any { trust -> constantTimeEquals(cand, trust) }
        } ?: return ApkVerificationResult.Rejected(
            reason = "Signing certificate mismatch! This APK is not signed with the same key as your installed SYLDE app.",
            code = ApkVerificationResult.FailureCode.SIGNING_CERT_MISMATCH
        )

        return ApkVerificationResult.Verified(
            sha256Hex = actualSha256,
            matchedCertSha256 = matchedCert,
            candidateMetadata = candidate
        )
    }

    private fun inspectWithPackageManager(apkFile: File): CandidateApkMetadata? {
        val ctx = context?.applicationContext ?: return null
        val pm = ctx.packageManager
        val pkgInfo = getArchivePackageInfo(pm, apkFile.absolutePath) ?: return null
        val appInfo = pkgInfo.applicationInfo ?: return null
        val pkgName = pkgInfo.packageName?.takeIf { it.isNotBlank() } ?: return null
        val isDebug = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val certs = extractSigningCertSha256s(pkgInfo)
        val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        val splitRequired = !pkgInfo.splitNames.isNullOrEmpty()
        return CandidateApkMetadata(
            packageName = pkgName,
            versionName = pkgInfo.versionName ?: "",
            versionCode = vCode,
            isDebuggable = isDebug,
            signingCertSha256s = certs,
            hasSplitRequired = splitRequired
        )
    }

    companion object {
        fun readInstalledIdentity(context: Context): InstalledAppIdentity {
            val appCtx = context.applicationContext
            val pm = appCtx.packageManager
            val pkgInfo = runCatching {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> pm.getPackageInfo(
                        appCtx.packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                    )
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(appCtx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    }
                    else -> {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(appCtx.packageName, PackageManager.GET_SIGNATURES)
                    }
                }
            }.getOrNull()

            val vName = pkgInfo?.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
            val vCode = if (pkgInfo != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode.toLong()
                }
            } else 1L

            val isDebug = ((pkgInfo?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val certs = pkgInfo?.let { extractSigningCertSha256s(it) }.orEmpty()
            val hasSplits = !appCtx.applicationInfo?.splitSourceDirs.isNullOrEmpty()

            return InstalledAppIdentity(
                packageName = appCtx.packageName,
                versionName = vName,
                versionCode = vCode,
                isDebuggable = isDebug,
                signingCertSha256s = certs,
                hasSplitApks = hasSplits
            )
        }

        private fun getArchivePackageInfo(pm: PackageManager, path: String): PackageInfo? {
            return when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> pm.getPackageArchiveInfo(
                    path,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                else -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
                }
            }
        }

        private fun extractSigningCertSha256s(pkgInfo: PackageInfo): Set<String> {
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pkgInfo.signingInfo ?: return emptySet()
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.signatures
            } ?: return emptySet()

            return signatures.mapNotNull { sig ->
                runCatching { sha256Hex(sig.toByteArray()) }.getOrNull()
            }.toSet()
        }

        fun computeSha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(64 * 1024)
                var read = input.read(buffer)
                while (read >= 0) {
                    if (read > 0) digest.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun hasZipMagicHeader(file: File): Boolean {
            if (file.length() < 4L) return false
            return runCatching {
                FileInputStream(file).use { input ->
                    val header = ByteArray(4)
                    val read = input.read(header)
                    read == 4 &&
                        header[0] == 0x50.toByte() &&
                        header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() &&
                        header[3] == 0x04.toByte()
                }
            }.getOrDefault(false)
        }

        private fun constantTimeEquals(a: String, b: String): Boolean {
            return MessageDigest.isEqual(
                a.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8),
                b.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
            )
        }
    }
}
