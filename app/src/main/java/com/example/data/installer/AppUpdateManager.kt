package com.example.data.installer

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

@Immutable
data class GithubReleaseInfo(
    val versionName: String,
    val versionCode: Long,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val fileSize: Long,
    val sha256Checksum: String?,
    val publishedAt: String
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val currentVersion: String, val lastCheckedMillis: Long) : AppUpdateState
    data class UpdateAvailable(val release: GithubReleaseInfo, val currentVersion: String) : AppUpdateState
    data class Downloading(val release: GithubReleaseInfo, val progressFraction: Float, val speedText: String) : AppUpdateState
    data class ReadyToInstall(val release: GithubReleaseInfo, val apkFile: File) : AppUpdateState
    data class Error(val message: String) : AppUpdateState
}

class AppUpdateManager(private val context: Context) {
    private val appContext = context.applicationContext
    private val updateCacheDir: File by lazy {
        File(appContext.cacheDir, "app_updates").apply { mkdirs() }
    }

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val githubOwner = "prranaveh"
    private val githubRepo = "slyde"

    fun resetState() {
        _state.value = AppUpdateState.Idle
    }

    suspend fun checkForUpdates(manual: Boolean = true) {
        _state.value = AppUpdateState.Checking
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("https://api.github.com/repos/$githubOwner/$githubRepo/releases/latest")
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github+json")
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                val responseCode = connection.responseCode
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("GitHub API returned status $responseCode")
                }
                val jsonText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                connection.disconnect()

                val root = JSONObject(jsonText)
                val tagName = root.optString("tag_name").trim().removePrefix("v").ifEmpty { "1.0.0" }
                val releaseName = root.optString("name").trim().ifEmpty { tagName }
                val releaseNotes = root.optString("body").trim().ifEmpty { "No release notes provided." }
                val publishedAt = root.optString("published_at").trim()

                val assets = root.optJSONArray("assets")
                var apkUrl = ""
                var fileSize = 0L
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "").lowercase()
                        if (name.endsWith(".apk")) {
                            apkUrl = asset.optString("browser_download_url")
                            fileSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }

                if (apkUrl.isBlank()) {
                    apkUrl = root.optString("html_url")
                }

                val currentVersionName = getInstalledVersionName()
                val isNewer = compareVersions(tagName, currentVersionName) > 0

                val releaseInfo = GithubReleaseInfo(
                    versionName = tagName,
                    versionCode = parseVersionCode(tagName),
                    releaseNotes = releaseNotes,
                    apkDownloadUrl = apkUrl,
                    fileSize = fileSize,
                    sha256Checksum = null,
                    publishedAt = publishedAt
                )

                withContext(Dispatchers.Main) {
                    if (isNewer) {
                        _state.value = AppUpdateState.UpdateAvailable(releaseInfo, currentVersionName)
                    } else {
                        _state.value = AppUpdateState.UpToDate(currentVersionName, System.currentTimeMillis())
                    }
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    if (!manual) {
                        _state.value = AppUpdateState.Idle
                    } else {
                        _state.value = AppUpdateState.Error(err.message ?: "Failed to check for updates. Check internet connection.")
                    }
                }
            }
        }
    }

    suspend fun downloadUpdate(release: GithubReleaseInfo) {
        if (release.apkDownloadUrl.isBlank() || !release.apkDownloadUrl.startsWith("http")) {
            _state.value = AppUpdateState.Error("Invalid download URL.")
            return
        }

        withContext(Dispatchers.IO) {
            val apkFile = File(updateCacheDir, "update_${release.versionName}_${UUID.randomUUID()}.apk")
            runCatching {
                val url = URL(release.apkDownloadUrl)
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                val responseCode = connection.responseCode
                if (responseCode != HttpURLConnection.HTTP_OK && responseCode != HttpURLConnection.HTTP_PARTIAL) {
                    throw IOException("Download failed with HTTP code $responseCode")
                }
                val totalBytes = connection.contentLength.toLong().takeIf { it > 0L } ?: release.fileSize.takeIf { it > 0L } ?: 10_000_000L

                val startTime = System.currentTimeMillis()
                var downloadedBytes = 0L

                connection.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var bytesRead = input.read(buffer)
                        while (bytesRead >= 0) {
                            if (bytesRead > 0) {
                                output.write(buffer, 0, bytesRead)
                                downloadedBytes += bytesRead
                                val fraction = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                val elapsedSec = (System.currentTimeMillis() - startTime).coerceAtLeast(1L) / 1000f
                                val speedBps = downloadedBytes / elapsedSec
                                val speedText = formatSpeed(speedBps)

                                withContext(Dispatchers.Main) {
                                    _state.value = AppUpdateState.Downloading(release, fraction, speedText)
                                }
                            }
                            bytesRead = input.read(buffer)
                        }
                        output.flush()
                    }
                }
                connection.disconnect()

                if (!apkFile.exists() || apkFile.length() <= 0L) {
                    throw IOException("Downloaded APK file is empty or missing.")
                }

                withContext(Dispatchers.Main) {
                    _state.value = AppUpdateState.ReadyToInstall(release, apkFile)
                }
            }.onFailure { err ->
                runCatching { apkFile.delete() }
                withContext(Dispatchers.Main) {
                    _state.value = AppUpdateState.Error("Download failed: ${err.message}")
                }
            }
        }
    }

    private fun getInstalledVersionName(): String {
        return runCatching {
            val pInfo = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            pInfo.versionName ?: "1.0.0"
        }.getOrDefault("1.0.0")
    }

    private fun parseVersionCode(vStr: String): Long {
        val clean = vStr.replace(Regex("[^0-9.]"), "")
        val parts = clean.split('.')
        var code = 0L
        for ((idx, part) in parts.withIndex()) {
            val num = part.toLongOrNull() ?: 0L
            when (idx) {
                0 -> code += num * 1_000_000L
                1 -> code += num * 1_000L
                2 -> code += num
            }
        }
        return code.takeIf { it > 0L } ?: 1L
    }

    private fun compareVersions(v1: String, v2: String): Int {
        val c1 = parseVersionCode(v1)
        val c2 = parseVersionCode(v2)
        return c1.compareTo(c2)
    }

    private fun formatSpeed(bytesPerSec: Float): String {
        return when {
            bytesPerSec >= 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.1f MB/s", bytesPerSec / (1024 * 1024))
            bytesPerSec >= 1024 -> String.format(java.util.Locale.ROOT, "%.1f KB/s", bytesPerSec / 1024)
            else -> String.format(java.util.Locale.ROOT, "%d B/s", bytesPerSec.toInt())
        }
    }
}
