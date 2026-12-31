package com.example.data.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class UpdateHttpResponse(
    val code: Int,
    val body: String,
    val contentLength: Long = -1L
)

/**
 * Injectable HTTP transport for deterministic testing and strict HTTPS enforcement.
 */
interface UpdateHttpClient {
    suspend fun getText(url: String, headers: Map<String, String> = emptyMap()): UpdateHttpResponse
    suspend fun downloadToFile(
        url: String,
        destination: File,
        expectedSizeHint: Long,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedText: String) -> Unit
    )
}

class HttpsUrlConnectionClient : UpdateHttpClient {
    override suspend fun getText(url: String, headers: Map<String, String>): UpdateHttpResponse {
        require(GithubUpdateConfig.isHttpsUrl(url)) { "Only HTTPS URLs are permitted for update checks." }
        return withContext(Dispatchers.IO) {
            val conn = openHttpsConnectionWithRedirects(url, headers, 10_000, 12_000)
            try {
                val code = conn.responseCode
                val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                UpdateHttpResponse(code = code, body = text, contentLength = conn.contentLength.toLong())
            } finally {
                conn.disconnect()
            }
        }
    }

    override suspend fun downloadToFile(
        url: String,
        destination: File,
        expectedSizeHint: Long,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedText: String) -> Unit
    ) {
        require(GithubUpdateConfig.isHttpsUrl(url)) { "Only HTTPS URLs are permitted for APK downloads." }
        withContext(Dispatchers.IO) {
            val conn = openHttpsConnectionWithRedirects(
                url = url,
                headers = mapOf("Accept" to "application/octet-stream, application/vnd.android.package-archive"),
                connectTimeoutMs = 15_000,
                readTimeoutMs = 30_000
            )
            try {
                val code = conn.responseCode
                if (code !in 200..299 && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IOException("Download failed with HTTP $code")
                }
                val totalBytes = conn.contentLength.toLong().takeIf { it > 0L }
                    ?: expectedSizeHint.takeIf { it > 0L }
                    ?: 0L

                val startMs = System.currentTimeMillis()
                var downloaded = 0L
                var lastEmitMs = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(destination).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read = input.read(buffer)
                        while (read >= 0) {
                            if (!coroutineContext.isActive) {
                                throw CancellationException("Download cancelled by user.")
                            }
                            if (read > 0) {
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 100L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                    lastEmitMs = now
                                    val elapsedSec = (now - startMs).coerceAtLeast(1L) / 1000f
                                    val speed = formatSpeed(downloaded / elapsedSec)
                                    onProgress(downloaded, totalBytes, speed)
                                }
                            }
                            read = input.read(buffer)
                        }
                        output.flush()
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun openHttpsConnectionWithRedirects(
        url: String,
        headers: Map<String, String>,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxRedirects: Int = 5
    ): HttpURLConnection {
        var currentUrl = url
        repeat(maxRedirects + 1) {
            if (!GithubUpdateConfig.isHttpsUrl(currentUrl)) {
                throw SecurityException("Insecure redirect blocked: only HTTPS is allowed.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("User-Agent", "SYLDE-Android-Updater")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (loc.isBlank()) throw IOException("Redirect response missing Location header.")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        throw IOException("Too many redirects while contacting GitHub.")
    }

    companion object {
        fun formatSpeed(bytesPerSec: Float): String = when {
            bytesPerSec >= 1024f * 1024f -> String.format(Locale.ROOT, "%.1f MB/s", bytesPerSec / (1024f * 1024f))
            bytesPerSec >= 1024f -> String.format(Locale.ROOT, "%.1f KB/s", bytesPerSec / 1024f)
            else -> String.format(Locale.ROOT, "%d B/s", bytesPerSec.toInt())
        }
    }
}

/**
 * Abstraction for installing a verified APK update via Android's PackageInstaller.
 */
interface UpdatePackageInstaller {
    fun canInstallUnknownApps(): Boolean
    fun createUnknownSourcesIntent(): Intent
    suspend fun installVerifiedApk(apkFile: File, expectedPackageName: String): Result<Int>
    fun createFallbackViewIntent(apkFile: File): Intent?
}

class AndroidUpdatePackageInstaller(private val context: Context) : UpdatePackageInstaller {
    private val appContext = context.applicationContext

    override fun canInstallUnknownApps(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    override fun createUnknownSourcesIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    override suspend fun installVerifiedApk(apkFile: File, expectedPackageName: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val installer = appContext.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(expectedPackageName)
                    setSize(apkFile.length())
                }
                val sessionId = installer.createSession(params)
                val session = installer.openSession(sessionId)
                try {
                    session.openWrite("sylde_update.apk", 0, apkFile.length()).use { out ->
                        FileInputStream(apkFile).use { input ->
                            val buf = ByteArray(64 * 1024)
                            var read = input.read(buf)
                            while (read >= 0) {
                                if (read > 0) out.write(buf, 0, read)
                                read = input.read(buf)
                            }
                        }
                        session.fsync(out)
                    }
                    val callbackIntent = Intent(appContext, InstallResultReceiver::class.java).apply {
                        action = InstallResultReceiver.ACTION_INSTALL_COMMIT_RESULT
                    }
                    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    } else {
                        PendingIntent.FLAG_UPDATE_CURRENT
                    }
                    val sender = PendingIntent.getBroadcast(
                        appContext,
                        sessionId,
                        callbackIntent,
                        flags
                    ).intentSender
                    session.commit(sender)
                } catch (err: Throwable) {
                    runCatching { session.abandon() }
                    throw err
                } finally {
                    session.close()
                }
                sessionId
            }
        }

    override fun createFallbackViewIntent(apkFile: File): Intent? {
        return runCatching {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }
}

/**
 * Production GitHub Releases auto-update manager for SYLDE (thephonkguyy/SLYDE-).
 * Strictly offline-first: only accesses HTTPS GitHub endpoints during update checks & downloads.
 */
class AppUpdateManager(
    context: Context,
    private val httpClient: UpdateHttpClient = HttpsUrlConnectionClient(),
    private val prefsStore: UpdatePreferencesStore = UpdatePreferencesStore(context),
    private val verifier: ApkUpdateVerifier = ApkUpdateVerifier(context),
    private val packageInstaller: UpdatePackageInstaller = AndroidUpdatePackageInstaller(context),
    private val isNetworkAvailable: () -> Boolean = { checkConnectivity(context.applicationContext) },
    private val installedIdentityProvider: () -> InstalledAppIdentity = { ApkUpdateVerifier.readInstalledIdentity(context.applicationContext) },
    private val availableStorageBytesProvider: () -> Long = { queryAvailableCacheBytes(context.applicationContext) },
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val requireChecksum: Boolean = true
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val updateCacheDir: File by lazy {
        File(appContext.cacheDir, "app_updates").apply { mkdirs() }
    }

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _metadata = MutableStateFlow(prefsStore.read())
    val metadata: StateFlow<UpdateCheckMetadata> = _metadata.asStateFlow()

    @Volatile
    private var downloadJob: Job? = null

    @Volatile
    private var activeTempFile: File? = null

    @Volatile
    private var activeInstallSessionId: Int = -1

    @Volatile
    private var pendingInstallRelease: GithubReleaseInfo? = null

    @Volatile
    private var pendingInstallFile: File? = null

    @Volatile
    private var lastAttemptedRelease: GithubReleaseInfo? = null

    init {
        scope.launch {
            PackageInstallEvents.events.collect { event ->
                onInstallSessionEvent(event)
            }
        }
    }

    fun getInstalledIdentity(): InstalledAppIdentity = installedIdentityProvider()

    fun refreshMetadata() {
        _metadata.value = prefsStore.read()
    }

    fun resetState() {
        cancelDownload()
        _state.value = AppUpdateState.Idle
    }

    fun shouldRunAutoCheck(): Boolean = prefsStore.shouldAutoCheck(clockMillis())

    /**
     * Checks https://api.github.com/repos/thephonkguyy/SLYDE-/releases/latest.
     * Respects launch frequency limits when [manual] is false.
     */
    suspend fun checkForUpdates(manual: Boolean = true) {
        if (!manual && !prefsStore.shouldAutoCheck(clockMillis())) {
            return
        }
        if (!isNetworkAvailable()) {
            val now = clockMillis()
            if (manual) {
                _state.value = AppUpdateState.Error(
                    message = "No internet connection. SYLDE continues working normally offline.",
                    lastCheckedMillis = prefsStore.read().lastCheckedMillis,
                    isOffline = true
                )
            }
            return
        }

        val installed = installedIdentityProvider()
        _state.value = AppUpdateState.Checking
        val checkedAt = clockMillis()

        val result = withContext(Dispatchers.IO) {
            runCatching {
                httpClient.getText(
                    url = GithubUpdateConfig.LATEST_RELEASE_API_URL,
                    headers = mapOf("Accept" to "application/vnd.github+json")
                )
            }
        }

        result.onSuccess { response ->
            when (response.code) {
                404 -> {
                    prefsStore.recordCheck(checkedAt, "NO_RELEASE")
                    _metadata.value = prefsStore.read()
                    _state.value = AppUpdateState.NoReleasePublished(
                        currentVersion = installed.versionName,
                        currentVersionCode = installed.versionCode,
                        lastCheckedMillis = checkedAt
                    )
                }
                403, 429 -> {
                    val msg = "GitHub rate limit reached. Please try again later."
                    prefsStore.recordCheck(checkedAt, "RATE_LIMITED")
                    _metadata.value = prefsStore.read()
                    _state.value = if (manual) {
                        AppUpdateState.Error(msg, lastCheckedMillis = checkedAt)
                    } else {
                        AppUpdateState.Idle
                    }
                }
                in 200..299 -> {
                    val parsed = runCatching {
                        GithubReleaseParser.parseLatestRelease(
                            jsonText = response.body,
                            includeDrafts = false,
                            includePrereleases = false
                        )
                    }.getOrElse { err ->
                        prefsStore.recordCheck(checkedAt, "PARSE_ERROR")
                        _metadata.value = prefsStore.read()
                        _state.value = if (manual) {
                            AppUpdateState.Error(
                                "Invalid release metadata: ${err.message}",
                                lastCheckedMillis = checkedAt
                            )
                        } else {
                            AppUpdateState.Idle
                        }
                        return
                    }

                    val release = parsed.release
                    if (release == null) {
                        prefsStore.recordCheck(checkedAt, "NO_STABLE_RELEASE")
                        _metadata.value = prefsStore.read()
                        _state.value = AppUpdateState.NoReleasePublished(
                            currentVersion = installed.versionName,
                            currentVersionCode = installed.versionCode,
                            lastCheckedMillis = checkedAt
                        )
                        return
                    }

                    val isNewer = GithubReleaseParser.isUpdateNewer(
                        release = release,
                        installedVersionCode = installed.versionCode,
                        installedVersionName = installed.versionName
                    )
                    if (isNewer) {
                        prefsStore.recordCheck(checkedAt, "UPDATE_AVAILABLE", release)
                        _metadata.value = prefsStore.read()
                        _state.value = AppUpdateState.UpdateAvailable(
                            release = release,
                            currentVersion = installed.versionName,
                            currentVersionCode = installed.versionCode,
                            lastCheckedMillis = checkedAt
                        )
                    } else {
                        prefsStore.recordCheck(checkedAt, "UP_TO_DATE", release)
                        _metadata.value = prefsStore.read()
                        _state.value = AppUpdateState.UpToDate(
                            currentVersion = installed.versionName,
                            currentVersionCode = installed.versionCode,
                            lastCheckedMillis = checkedAt,
                            latestVersion = release.versionName,
                            latestVersionCode = release.versionCode,
                            publishedAt = release.publishedAt,
                            releaseNotes = release.releaseNotes,
                            htmlUrl = release.htmlUrl
                        )
                    }
                }
                else -> {
                    prefsStore.recordCheck(checkedAt, "HTTP_${response.code}")
                    _metadata.value = prefsStore.read()
                    _state.value = if (manual) {
                        AppUpdateState.Error(
                            "GitHub API returned HTTP ${response.code}.",
                            lastCheckedMillis = checkedAt
                        )
                    } else {
                        AppUpdateState.Idle
                    }
                }
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            _state.value = if (manual) {
                AppUpdateState.Error(
                    message = err.message ?: "Unable to reach GitHub. Check your internet connection.",
                    lastCheckedMillis = prefsStore.read().lastCheckedMillis,
                    isOffline = true
                )
            } else {
                AppUpdateState.Idle
            }
        }
    }

    fun startDownload(release: GithubReleaseInfo) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            downloadUpdate(release)
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        activeTempFile?.let { tmp -> runCatching { if (tmp.exists()) tmp.delete() } }
        activeTempFile = null
        val release = lastAttemptedRelease
        if (_state.value is AppUpdateState.Downloading || _state.value is AppUpdateState.Verifying) {
            if (release != null) {
                val installed = installedIdentityProvider()
                _state.value = AppUpdateState.UpdateAvailable(
                    release = release,
                    currentVersion = installed.versionName,
                    currentVersionCode = installed.versionCode,
                    lastCheckedMillis = prefsStore.read().lastCheckedMillis
                )
            } else {
                _state.value = AppUpdateState.Idle
            }
        }
    }

    fun retryDownload() {
        val target = (state.value as? AppUpdateState.Error)?.retryRelease ?: lastAttemptedRelease ?: return
        startDownload(target)
    }

    /**
     * Downloads the release asset strictly over HTTPS, checks available storage, fetches sidecar
     * SHA-256 checksum if needed, verifies archive/package/version/debug/signature, and ONLY
     * then transitions to [AppUpdateState.ReadyToInstall].
     */
    suspend fun downloadUpdate(release: GithubReleaseInfo) {
        lastAttemptedRelease = release
        if (release.isSplitArchive) {
            _state.value = AppUpdateState.Error(
                message = "This release uses a split APK bundle (${release.assetName}) which cannot be installed directly by the updater.",
                retryRelease = release
            )
            return
        }
        if (!GithubUpdateConfig.isHttpsUrl(release.apkDownloadUrl)) {
            _state.value = AppUpdateState.Error(
                message = "Blocked insecure or missing APK download URL. Only HTTPS GitHub release assets are allowed.",
                retryRelease = release
            )
            return
        }
        if (!isNetworkAvailable()) {
            _state.value = AppUpdateState.Error(
                message = "No internet connection. Reconnect and tap Retry Download.",
                retryRelease = release,
                isOffline = true
            )
            return
        }

        val requiredBytes = release.fileSize.coerceAtLeast(1L) + GithubUpdateConfig.MIN_STORAGE_MARGIN_BYTES
        val availableBytes = availableStorageBytesProvider()
        if (availableBytes in 1L until requiredBytes) {
            _state.value = AppUpdateState.Error(
                message = "Not enough free storage to download this update safely.",
                retryRelease = release
            )
            return
        }

        cleanStaleTempFiles()
        val tempFile = File(updateCacheDir, "SYLDE-v${sanitizeFilePart(release.versionName)}.apk.tmp")
        val finalFile = File(updateCacheDir, "SYLDE-v${sanitizeFilePart(release.versionName)}.apk")
        activeTempFile = tempFile

        _state.value = AppUpdateState.Downloading(
            release = release,
            progressFraction = 0f,
            speedText = "Starting…",
            downloadedBytes = 0L,
            totalBytes = release.fileSize
        )

        try {
            httpClient.downloadToFile(
                url = release.apkDownloadUrl,
                destination = tempFile,
                expectedSizeHint = release.fileSize,
                onProgress = { downloaded, total, speed ->
                    val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    _state.value = AppUpdateState.Downloading(
                        release = release,
                        progressFraction = fraction,
                        speedText = speed,
                        downloadedBytes = downloaded,
                        totalBytes = total
                    )
                }
            )

            _state.value = AppUpdateState.Verifying(release, "Verifying SHA-256 checksum & signing certificate…")

            // If checksum wasn't embedded in asset digest or body, try fetching the .sha256 sidecar asset.
            val expectedChecksum = release.sha256Checksum ?: release.checksumAssetUrl?.let { csUrl ->
                runCatching {
                    val res = httpClient.getText(csUrl)
                    if (res.code in 200..299) GithubUpdateConfig.extractSha256FromChecksumText(res.body) else null
                }.getOrNull()
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            activeTempFile = null

            val installed = installedIdentityProvider()
            val verification = withContext(Dispatchers.IO) {
                verifier.verify(
                    apkFile = finalFile,
                    expectedSha256 = expectedChecksum,
                    installed = installed,
                    isSplitAsset = release.isSplitArchive,
                    requireChecksum = requireChecksum
                )
            }

            when (verification) {
                is ApkVerificationResult.Verified -> {
                    pendingInstallRelease = release
                    pendingInstallFile = finalFile
                    _state.value = AppUpdateState.ReadyToInstall(
                        release = release,
                        apkFile = finalFile,
                        verifiedSha256 = verification.sha256Hex,
                        verifiedCertSha256 = verification.matchedCertSha256,
                        verifiedVersionCode = verification.candidateMetadata.versionCode
                    )
                }
                is ApkVerificationResult.Rejected -> {
                    runCatching { finalFile.delete() }
                    pendingInstallFile = null
                    _state.value = AppUpdateState.Error(
                        message = verification.reason,
                        retryRelease = release
                    )
                }
            }
        } catch (ce: CancellationException) {
            runCatching { tempFile.delete() }
            activeTempFile = null
            throw ce
        } catch (err: Throwable) {
            runCatching { tempFile.delete() }
            runCatching { finalFile.delete() }
            activeTempFile = null
            _state.value = AppUpdateState.Error(
                message = "Download failed: ${err.message ?: "Network error"}",
                retryRelease = release,
                isOffline = !isNetworkAvailable()
            )
        }
    }

    /**
     * Initiates Android's native PackageInstaller confirmation flow for a previously verified APK.
     * Never installs unverified files or bypasses user confirmation.
     */
    suspend fun installVerifiedUpdate(release: GithubReleaseInfo, apkFile: File) {
        pendingInstallRelease = release
        pendingInstallFile = apkFile

        if (!apkFile.exists()) {
            _state.value = AppUpdateState.Error(
                message = "Verified APK is no longer available. Please retry download.",
                retryRelease = release
            )
            return
        }

        if (!packageInstaller.canInstallUnknownApps()) {
            _state.value = AppUpdateState.PermissionRequired(release, apkFile)
            return
        }

        val installed = installedIdentityProvider()
        _state.value = AppUpdateState.Installing(release)
        val commitResult = packageInstaller.installVerifiedApk(apkFile, installed.packageName)
        commitResult.onSuccess { sessionId ->
            activeInstallSessionId = sessionId
            _state.value = AppUpdateState.AwaitingUserConfirmation(release, sessionId)
        }.onFailure { err ->
            activeInstallSessionId = -1
            _state.value = AppUpdateState.Error(
                message = "Unable to start Android installer: ${err.message}",
                retryRelease = release
            )
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent = packageInstaller.createUnknownSourcesIntent()

    fun createFallbackInstallIntent(apkFile: File): Intent? = packageInstaller.createFallbackViewIntent(apkFile)

    suspend fun recheckInstallPermissionAndContinue() {
        val permState = _state.value as? AppUpdateState.PermissionRequired ?: return
        if (packageInstaller.canInstallUnknownApps()) {
            installVerifiedUpdate(permState.release, permState.apkFile)
        }
    }

    fun onInstallSessionEvent(event: InstallSessionEvent) {
        val activeRel = pendingInstallRelease ?: return
        if (activeInstallSessionId != -1 && event.sessionId != -1 && event.sessionId != activeInstallSessionId) {
            return
        }
        when (event.status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                _state.value = AppUpdateState.AwaitingUserConfirmation(activeRel, event.sessionId)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                activeInstallSessionId = -1
                pendingInstallFile?.let { runCatching { it.delete() } }
                pendingInstallFile = null
                _state.value = AppUpdateState.InstallSucceeded(
                    release = activeRel,
                    message = "SYLDE updated to v${activeRel.versionName}. Your data has been preserved."
                )
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                activeInstallSessionId = -1
                val file = pendingInstallFile
                if (file != null && file.exists()) {
                    _state.value = AppUpdateState.InstallCancelled(
                        release = activeRel,
                        apkFile = file,
                        message = "Installation was cancelled. Your current version and data are unchanged."
                    )
                } else {
                    _state.value = AppUpdateState.Error(
                        message = "Installation was cancelled.",
                        retryRelease = activeRel
                    )
                }
            }
            else -> {
                activeInstallSessionId = -1
                _state.value = AppUpdateState.Error(
                    message = event.message?.takeIf { it.isNotBlank() }
                        ?: "Android installation failed (status ${event.status}). Your current version and data are preserved.",
                    retryRelease = activeRel
                )
            }
        }
    }

    private fun cleanStaleTempFiles() {
        runCatching {
            updateCacheDir.listFiles()?.forEach { f ->
                if (f.name.endsWith(".tmp")) f.delete()
            }
        }
    }

    private fun sanitizeFilePart(raw: String): String {
        return raw.replace(Regex("[^0-9A-Za-z._-]"), "_")
    }

    companion object {
        fun checkConnectivity(context: Context): Boolean {
            return runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return false
                val network = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(network) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }.getOrDefault(false)
        }

        private fun queryAvailableCacheBytes(context: Context): Long {
            return runCatching {
                StatFs(context.cacheDir.path).availableBytes
            }.getOrDefault(Long.MAX_VALUE)
        }
    }
}
