package com.example.data.installer

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Exact GitHub Releases configuration for SYLDE.
 */
object GithubUpdateConfig {
    const val OWNER = "thephonkguyy"
    const val REPO = "SLYDE-"
    const val DEFAULT_BRANCH = "main"
    const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$OWNER/$REPO/releases"
    const val AUTO_CHECK_INTERVAL_MILLIS = 6L * 60L * 60L * 1000L // 6 hours
    const val BACKGROUND_CHECK_INTERVAL_HOURS = 12L
    const val MIN_STORAGE_MARGIN_BYTES = 32L * 1024L * 1024L // 32 MB safety margin
    const val ASSET_NAMING_EXAMPLE = "SYLDE-v1.0.0.apk"

    val PREFERRED_APK_ASSET_REGEX = Regex(
        """^SYLDE-v[0-9]+(?:\.[0-9]+)*(?:-[0-9A-Za-z.]+)?\.apk$""",
        RegexOption.IGNORE_CASE
    )
    private val SHA256_HEX_REGEX = Regex("""\b([a-fA-F0-9]{64})\b""")
    private val BODY_VERSION_CODE_REGEX = Regex(
        """(?i)(?:version[_\s-]*code|build[_\s-]*number|build)\s*[:=]\s*([0-9]+)"""
    )
    private val BODY_SHA256_REGEX = Regex(
        """(?i)sha[-\s_]*256(?:\s+checksum)?\s*[:=]\s*`?([a-fA-F0-9]{64})`?"""
    )

    fun extractVersionCodeFromBody(body: String): Long? {
        val match = BODY_VERSION_CODE_REGEX.find(body) ?: return null
        return match.groupValues.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0L }
    }

    fun extractSha256FromBody(body: String, assetName: String? = null): String? {
        BODY_SHA256_REGEX.find(body)?.groupValues?.getOrNull(1)?.let {
            return it.lowercase(Locale.ROOT)
        }
        if (!assetName.isNullOrBlank()) {
            val escaped = Regex.escape(assetName)
            Regex("""([a-fA-F0-9]{64})\s+\*?$escaped""", RegexOption.IGNORE_CASE)
                .find(body)?.groupValues?.getOrNull(1)?.let {
                    return it.lowercase(Locale.ROOT)
                }
        }
        return null
    }

    fun extractSha256FromChecksumText(text: String): String? {
        return SHA256_HEX_REGEX.find(text.trim())?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
    }

    fun normalizeDigest(rawDigest: String?): String? {
        if (rawDigest.isNullOrBlank()) return null
        val cleaned = rawDigest.trim().removePrefix("sha256:").removePrefix("SHA256:").trim()
        return if (cleaned.length == 64 && cleaned.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) {
            cleaned.lowercase(Locale.ROOT)
        } else {
            null
        }
    }

    fun isHttpsUrl(url: String): Boolean {
        return url.trim().startsWith("https://", ignoreCase = true)
    }
}

@Immutable
data class GithubReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val contentType: String,
    val digestSha256: String? = null
)

@Immutable
data class GithubReleaseInfo(
    val versionName: String,
    val versionCode: Long,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val fileSize: Long,
    val sha256Checksum: String?,
    val publishedAt: String,
    val tagName: String = "v$versionName",
    val releaseName: String = versionName,
    val htmlUrl: String = GithubUpdateConfig.RELEASES_PAGE_URL,
    val assetName: String = "",
    val assetContentType: String = "application/vnd.android.package-archive",
    val checksumAssetUrl: String? = null,
    val isDraft: Boolean = false,
    val isPrerelease: Boolean = false,
    val isSplitArchive: Boolean = false,
    val hasExplicitVersionCode: Boolean = false
) {
    val hasChecksum: Boolean get() = !sha256Checksum.isNullOrBlank() || !checksumAssetUrl.isNullOrBlank()
    val hasDownloadableApk: Boolean get() = GithubUpdateConfig.isHttpsUrl(apkDownloadUrl) && !isSplitArchive
}

@Immutable
data class InstalledAppIdentity(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isDebuggable: Boolean,
    val signingCertSha256s: Set<String>,
    val hasSplitApks: Boolean = false
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState

    data class NoReleasePublished(
        val currentVersion: String,
        val currentVersionCode: Long,
        val lastCheckedMillis: Long
    ) : AppUpdateState

    data class UpToDate(
        val currentVersion: String,
        val lastCheckedMillis: Long,
        val currentVersionCode: Long = 0L,
        val latestVersion: String? = null,
        val latestVersionCode: Long? = null,
        val publishedAt: String? = null,
        val releaseNotes: String? = null,
        val htmlUrl: String? = null
    ) : AppUpdateState

    data class UpdateAvailable(
        val release: GithubReleaseInfo,
        val currentVersion: String,
        val currentVersionCode: Long = 0L,
        val lastCheckedMillis: Long = System.currentTimeMillis()
    ) : AppUpdateState

    data class Downloading(
        val release: GithubReleaseInfo,
        val progressFraction: Float,
        val speedText: String,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = release.fileSize
    ) : AppUpdateState

    data class Verifying(
        val release: GithubReleaseInfo,
        val stepLabel: String = "Verifying checksum, package name & signature…"
    ) : AppUpdateState

    data class ReadyToInstall(
        val release: GithubReleaseInfo,
        val apkFile: File,
        val verifiedSha256: String = "",
        val verifiedCertSha256: String = "",
        val verifiedVersionCode: Long = release.versionCode
    ) : AppUpdateState

    data class PermissionRequired(
        val release: GithubReleaseInfo,
        val apkFile: File,
        val message: String = "Allow SYLDE to install unknown apps in Android settings to finish updating."
    ) : AppUpdateState

    data class Installing(
        val release: GithubReleaseInfo,
        val sessionId: Int = -1
    ) : AppUpdateState

    data class AwaitingUserConfirmation(
        val release: GithubReleaseInfo,
        val sessionId: Int = -1
    ) : AppUpdateState

    data class InstallSucceeded(
        val release: GithubReleaseInfo,
        val message: String = "SYLDE updated to v${release.versionName}."
    ) : AppUpdateState

    data class InstallCancelled(
        val release: GithubReleaseInfo,
        val apkFile: File,
        val message: String = "Installation was cancelled. Your current version and data are unchanged."
    ) : AppUpdateState

    data class Error(
        val message: String,
        val retryRelease: GithubReleaseInfo? = null,
        val lastCheckedMillis: Long = 0L,
        val isOffline: Boolean = false
    ) : AppUpdateState
}

@Immutable
data class UpdateCheckMetadata(
    val lastCheckedMillis: Long = 0L,
    val lastKnownTag: String? = null,
    val lastKnownVersionName: String? = null,
    val lastKnownVersionCode: Long = 0L,
    val lastKnownPublishedAt: String? = null,
    val lastKnownReleaseNotes: String? = null,
    val lastKnownFileSize: Long = 0L,
    val lastKnownStatus: String? = null
)

/**
 * Pure GitHub Releases API JSON parser.
 * Never constructs assumed download URLs; always reads actual browser_download_url from assets.
 */
object GithubReleaseParser {

    data class ParseOutcome(
        val release: GithubReleaseInfo? = null,
        val skippedReason: String? = null
    )

    fun parseLatestRelease(
        jsonText: String,
        includeDrafts: Boolean = false,
        includePrereleases: Boolean = false
    ): ParseOutcome {
        val root = JSONObject(jsonText)
        val isDraft = root.optBoolean("draft", false)
        val isPrerelease = root.optBoolean("prerelease", false)

        if (isDraft && !includeDrafts) {
            return ParseOutcome(skippedReason = "Latest release is a draft.")
        }
        if (isPrerelease && !includePrereleases) {
            return ParseOutcome(skippedReason = "Latest release is a prerelease.")
        }

        val rawTag = root.optString("tag_name").trim()
        val versionName = rawTag.removePrefix("v").removePrefix("V").trim()
            .ifEmpty { root.optString("name").trim().removePrefix("v").removePrefix("V") }
            .ifEmpty { return ParseOutcome(skippedReason = "Release is missing tag_name.") }

        val releaseName = root.optString("name").trim().ifEmpty { rawTag.ifEmpty { versionName } }
        val body = root.optString("body").trim().ifEmpty { "No release notes provided." }
        val publishedAt = root.optString("published_at").trim()
        val htmlUrl = root.optString("html_url").trim()
            .takeIf { GithubUpdateConfig.isHttpsUrl(it) }
            ?: GithubUpdateConfig.RELEASES_PAGE_URL

        val assetsArray = root.optJSONArray("assets")
        val allAssets = buildList {
            if (assetsArray != null) {
                for (i in 0 until assetsArray.length()) {
                    val obj = assetsArray.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    val url = obj.optString("browser_download_url").trim()
                    val size = obj.optLong("size", 0L).coerceAtLeast(0L)
                    val contentType = obj.optString("content_type").trim()
                    val digest = GithubUpdateConfig.normalizeDigest(
                        if (obj.has("digest") && !obj.isNull("digest")) obj.optString("digest") else null
                    )
                    if (name.isNotEmpty() && url.isNotEmpty()) {
                        add(GithubReleaseAsset(name, url, size, contentType, digest))
                    }
                }
            }
        }

        // Prefer SYLDE-vVERSION.apk, then any standalone .apk, then detect split bundles explicitly.
        val apkAssets = allAssets.filter {
            it.name.endsWith(".apk", ignoreCase = true) ||
                it.contentType.equals("application/vnd.android.package-archive", ignoreCase = true)
        }
        val selectedApk = apkAssets.firstOrNull {
            GithubUpdateConfig.PREFERRED_APK_ASSET_REGEX.matches(it.name)
        } ?: apkAssets.firstOrNull()

        val splitAsset = if (selectedApk == null) {
            allAssets.firstOrNull { asset ->
                val lower = asset.name.lowercase(Locale.ROOT)
                lower.endsWith(".xapk") || lower.endsWith(".apks") || lower.endsWith(".apkm")
            }
        } else null

        val chosenAsset = selectedApk ?: splitAsset
        val checksumAsset = allAssets.firstOrNull { asset ->
            val lower = asset.name.lowercase(Locale.ROOT)
            val matchesName = selectedApk != null && lower.startsWith(selectedApk.name.lowercase(Locale.ROOT))
            (matchesName && (lower.endsWith(".sha256") || lower.endsWith(".sha256sum"))) ||
                lower == "sha256sums.txt" || lower == "checksums.txt" || lower.endsWith(".sha256")
        }

        val sha256FromDigest = selectedApk?.digestSha256
        val sha256FromBody = GithubUpdateConfig.extractSha256FromBody(body, selectedApk?.name)
        val sha256 = sha256FromDigest ?: sha256FromBody

        val explicitCode = GithubUpdateConfig.extractVersionCodeFromBody(body)
        val derivedCode = explicitCode ?: encodeSemanticVersion(versionName)

        return ParseOutcome(
            release = GithubReleaseInfo(
                versionName = versionName,
                versionCode = derivedCode,
                releaseNotes = body,
                apkDownloadUrl = chosenAsset?.downloadUrl.orEmpty(),
                fileSize = chosenAsset?.sizeBytes ?: 0L,
                sha256Checksum = sha256,
                publishedAt = publishedAt,
                tagName = rawTag.ifEmpty { "v$versionName" },
                releaseName = releaseName,
                htmlUrl = htmlUrl,
                assetName = chosenAsset?.name.orEmpty(),
                assetContentType = chosenAsset?.contentType.orEmpty().ifBlank {
                    "application/vnd.android.package-archive"
                },
                checksumAssetUrl = checksumAsset?.downloadUrl?.takeIf { GithubUpdateConfig.isHttpsUrl(it) },
                isDraft = isDraft,
                isPrerelease = isPrerelease,
                isSplitArchive = splitAsset != null,
                hasExplicitVersionCode = explicitCode != null
            )
        )
    }

    /**
     * Encodes semantic versions numerically (major * 1_000_000 + minor * 1_000 + patch)
     * so comparisons never fall back to alphabetical ordering (e.g., 1.10.0 > 1.9.0).
     */
    fun encodeSemanticVersion(versionStr: String): Long {
        val core = versionStr.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val parts = core.split('.')
        var code = 0L
        for (i in 0 until minOf(parts.size, 3)) {
            val num = parts[i].filter { it.isDigit() }.toLongOrNull() ?: 0L
            when (i) {
                0 -> code += num * 1_000_000L
                1 -> code += num * 1_000L
                2 -> code += num
            }
        }
        return code.takeIf { it > 0L } ?: 0L
    }

    /**
     * Compares release against installed app using numeric versionCode first whenever an explicit
     * release versionCode is provided, falling back to numeric semantic comparison otherwise.
     */
    fun isUpdateNewer(
        release: GithubReleaseInfo,
        installedVersionCode: Long,
        installedVersionName: String
    ): Boolean {
        return if (release.hasExplicitVersionCode && installedVersionCode > 0L) {
            release.versionCode > installedVersionCode
        } else {
            val relSem = encodeSemanticVersion(release.versionName)
            val instSem = encodeSemanticVersion(installedVersionName)
            if (relSem > 0L && instSem > 0L) {
                relSem > instSem
            } else {
                release.versionCode > installedVersionCode
            }
        }
    }

    fun formatPublishedDate(isoString: String?): String {
        if (isoString.isNullOrBlank()) return "Unknown"
        return runCatching {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed: Date = parser.parse(isoString) ?: return isoString
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(parsed)
        }.getOrDefault(isoString)
    }
}

/**
 * Persists update check timestamps and last seen release metadata offline using SharedPreferences.
 */
class UpdatePreferencesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): UpdateCheckMetadata = UpdateCheckMetadata(
        lastCheckedMillis = prefs.getLong(KEY_LAST_CHECKED, 0L),
        lastKnownTag = prefs.getString(KEY_LAST_TAG, null),
        lastKnownVersionName = prefs.getString(KEY_LAST_VERSION_NAME, null),
        lastKnownVersionCode = prefs.getLong(KEY_LAST_VERSION_CODE, 0L),
        lastKnownPublishedAt = prefs.getString(KEY_LAST_PUBLISHED_AT, null),
        lastKnownReleaseNotes = prefs.getString(KEY_LAST_RELEASE_NOTES, null),
        lastKnownFileSize = prefs.getLong(KEY_LAST_FILE_SIZE, 0L),
        lastKnownStatus = prefs.getString(KEY_LAST_STATUS, null)
    )

    fun recordCheck(
        checkedAtMillis: Long,
        status: String,
        release: GithubReleaseInfo? = null
    ) {
        prefs.edit().apply {
            putLong(KEY_LAST_CHECKED, checkedAtMillis)
            putString(KEY_LAST_STATUS, status)
            if (release != null) {
                putString(KEY_LAST_TAG, release.tagName)
                putString(KEY_LAST_VERSION_NAME, release.versionName)
                putLong(KEY_LAST_VERSION_CODE, release.versionCode)
                putString(KEY_LAST_PUBLISHED_AT, release.publishedAt)
                putString(KEY_LAST_RELEASE_NOTES, release.releaseNotes)
                putLong(KEY_LAST_FILE_SIZE, release.fileSize)
            }
            apply()
        }
    }

    fun shouldAutoCheck(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val last = prefs.getLong(KEY_LAST_CHECKED, 0L)
        if (last <= 0L) return true
        return (nowMillis - last) >= GithubUpdateConfig.AUTO_CHECK_INTERVAL_MILLIS
    }

    companion object {
        private const val PREFS_NAME = "slyde_app_updates"
        private const val KEY_LAST_CHECKED = "last_checked_millis"
        private const val KEY_LAST_TAG = "last_known_tag"
        private const val KEY_LAST_VERSION_NAME = "last_known_version_name"
        private const val KEY_LAST_VERSION_CODE = "last_known_version_code"
        private const val KEY_LAST_PUBLISHED_AT = "last_known_published_at"
        private const val KEY_LAST_RELEASE_NOTES = "last_known_release_notes"
        private const val KEY_LAST_FILE_SIZE = "last_known_file_size"
        private const val KEY_LAST_STATUS = "last_known_status"
    }
}
