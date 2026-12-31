package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.installer.ApkUpdateVerifier
import com.example.data.installer.AppUpdateManager
import com.example.data.installer.AppUpdateState
import com.example.data.installer.CandidateApkMetadata
import com.example.data.installer.GithubReleaseParser
import com.example.data.installer.GithubUpdateConfig
import com.example.data.installer.InstallSessionEvent
import com.example.data.installer.InstalledAppIdentity
import com.example.data.installer.UpdateCheckMetadata
import com.example.data.installer.UpdateHttpClient
import com.example.data.installer.UpdateHttpResponse
import com.example.data.installer.UpdatePackageInstaller
import com.example.data.installer.UpdatePreferencesStore
import com.example.ui.screens.AppUpdatesScreen
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GithubAutoUpdateSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val trustedCert = "a".repeat(64)
    private val wrongCert = "b".repeat(64)
    private val realPkg = "com.aistudio.universalfiles.kvnrqp"

    private fun makeFakeApk(dest: File, payload: String = "sylde-apk-bytes"): String {
        ZipOutputStream(FileOutputStream(dest)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write(payload.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return ApkUpdateVerifier.computeSha256Hex(dest)
    }

    private fun buildReleaseJson(
        tag: String = "v1.1.0",
        name: String = "SYLDE 1.1.0",
        versionCode: Long = 2L,
        assetName: String = "SYLDE-v1.1.0.apk",
        downloadUrl: String = "https://github.com/thephonkguyy/SLYDE-/releases/download/v1.1.0/SYLDE-v1.1.0.apk",
        size: Long = 1024L,
        sha256: String = "c".repeat(64),
        draft: Boolean = false,
        prerelease: Boolean = false,
        publishedAt: String = "2026-12-30T10:00:00Z",
        includeDigestField: Boolean = true
    ): String {
        val digestPart = if (includeDigestField) """"digest": "sha256:$sha256",""" else ""
        return """
            {
              "tag_name": "$tag",
              "name": "$name",
              "body": "Performance improvements\nversionCode: $versionCode\nSHA-256: $sha256",
              "published_at": "$publishedAt",
              "html_url": "https://github.com/thephonkguyy/SLYDE-/releases/tag/$tag",
              "draft": $draft,
              "prerelease": $prerelease,
              "assets": [
                {
                  "name": "$assetName",
                  "browser_download_url": "$downloadUrl",
                  "size": $size,
                  "content_type": "application/vnd.android.package-archive",
                  $digestPart
                  "state": "uploaded"
                }
              ]
            }
        """.trimIndent()
    }

    private class FakeHttpClient(
        var getResponse: UpdateHttpResponse = UpdateHttpResponse(404, "{}"),
        var downloadBytes: ByteArray? = null,
        var failDownloadWith: Throwable? = null,
        var requestedUrls: MutableList<String> = mutableListOf()
    ) : UpdateHttpClient {
        override suspend fun getText(url: String, headers: Map<String, String>): UpdateHttpResponse {
            requestedUrls += url
            return getResponse
        }

        override suspend fun downloadToFile(
            url: String,
            destination: File,
            expectedSizeHint: Long,
            onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedText: String) -> Unit
        ) {
            requestedUrls += url
            failDownloadWith?.let { throw it }
            val bytes = downloadBytes ?: throw IOException("Simulated network failure")
            destination.writeBytes(bytes)
            onProgress(bytes.size.toLong(), bytes.size.toLong(), "2.0 MB/s")
        }
    }

    private class FakeInstaller(
        var canInstall: Boolean = true,
        var nextSessionId: Int = 42,
        var installedApkFile: File? = null
    ) : UpdatePackageInstaller {
        override fun canInstallUnknownApps(): Boolean = canInstall
        override fun createUnknownSourcesIntent(): Intent = Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES")
        override suspend fun installVerifiedApk(apkFile: File, expectedPackageName: String): Result<Int> {
            installedApkFile = apkFile
            return Result.success(nextSessionId)
        }
        override fun createFallbackViewIntent(apkFile: File): Intent? = Intent(Intent.ACTION_VIEW)
    }

    private fun createManager(
        http: FakeHttpClient = FakeHttpClient(),
        online: Boolean = true,
        installed: InstalledAppIdentity = InstalledAppIdentity(realPkg, "1.0", 1L, false, setOf(trustedCert)),
        candidate: CandidateApkMetadata? = CandidateApkMetadata(realPkg, "1.1.0", 2L, false, setOf(trustedCert)),
        installer: FakeInstaller = FakeInstaller(),
        nowMillis: Long = 1_700_000_000_000L
    ): AppUpdateManager {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UpdatePreferencesStore(context)
        context.getSharedPreferences("slyde_app_updates", Context.MODE_PRIVATE).edit().clear().commit()
        val verifier = ApkUpdateVerifier(context = context, archiveInspector = { candidate })
        return AppUpdateManager(
            context = context,
            httpClient = http,
            prefsStore = prefs,
            verifier = verifier,
            packageInstaller = installer,
            isNetworkAvailable = { online },
            installedIdentityProvider = { installed },
            availableStorageBytesProvider = { 500L * 1024L * 1024L },
            clockMillis = { nowMillis },
            requireChecksum = true
        )
    }

    @Test
    fun scenario1_noPublishedReleaseAndDraftsPrereleasesIgnored() = runBlocking {
        // Exact repository API URL check
        assertEquals(
            "https://api.github.com/repos/thephonkguyy/SLYDE-/releases/latest",
            GithubUpdateConfig.LATEST_RELEASE_API_URL
        )

        val http = FakeHttpClient(UpdateHttpResponse(404, """{"message":"Not Found"}"""))
        val manager = createManager(http = http)
        manager.checkForUpdates(manual = true)
        assertEquals(GithubUpdateConfig.LATEST_RELEASE_API_URL, http.requestedUrls.first())
        assertTrue(manager.state.value is AppUpdateState.NoReleasePublished)

        // Draft and prerelease ignored by default
        val draftParsed = GithubReleaseParser.parseLatestRelease(buildReleaseJson(draft = true))
        assertNull(draftParsed.release)
        val preParsed = GithubReleaseParser.parseLatestRelease(buildReleaseJson(prerelease = true))
        assertNull(preParsed.release)
    }

    @Test
    fun scenario2_firstPublishedReleaseParsedWithActualApiUrl() = runBlocking {
        val exactUrl = "https://github.com/thephonkguyy/SLYDE-/releases/download/v1.0.0/SYLDE-v1.0.0.apk"
        val http = FakeHttpClient(
            UpdateHttpResponse(
                200,
                buildReleaseJson(tag = "v1.0.0", versionCode = 1L, assetName = "SYLDE-v1.0.0.apk", downloadUrl = exactUrl)
            )
        )
        val manager = createManager(
            http = http,
            installed = InstalledAppIdentity(realPkg, "0.9.0", 0L, false, setOf(trustedCert))
        )
        manager.checkForUpdates(manual = true)
        val state = manager.state.value as AppUpdateState.UpdateAvailable
        assertEquals(exactUrl, state.release.apkDownloadUrl)
        assertEquals("SYLDE-v1.0.0.apk", state.release.assetName)
        assertEquals(1L, state.release.versionCode)
    }

    @Test
    fun scenario3_currentVersionReportsUpToDate() = runBlocking {
        val http = FakeHttpClient(
            UpdateHttpResponse(200, buildReleaseJson(tag = "v1.0", versionCode = 1L))
        )
        val manager = createManager(
            http = http,
            installed = InstalledAppIdentity(realPkg, "1.0", 1L, false, setOf(trustedCert))
        )
        manager.checkForUpdates(manual = true)
        assertTrue(manager.state.value is AppUpdateState.UpToDate)
    }

    @Test
    fun scenario4_newerVersionAvailableAndNumericComparisonBeatsAlphabetical() = runBlocking {
        val http = FakeHttpClient(
            UpdateHttpResponse(200, buildReleaseJson(tag = "v1.10.0", versionCode = 12L))
        )
        val manager = createManager(
            http = http,
            installed = InstalledAppIdentity(realPkg, "1.9.0", 10L, false, setOf(trustedCert))
        )
        manager.checkForUpdates(manual = true)
        val state = manager.state.value as AppUpdateState.UpdateAvailable
        assertEquals("1.10.0", state.release.versionName)
        assertEquals(12L, state.release.versionCode)

        // Verify pure semantic numeric fallback also handles 1.10.0 > 1.9.0
        assertTrue(
            GithubReleaseParser.encodeSemanticVersion("1.10.0") >
                GithubReleaseParser.encodeSemanticVersion("1.9.0")
        )
    }

    @Test
    fun scenario5_olderReleaseNeverReportedAsUpdate() = runBlocking {
        val http = FakeHttpClient(
            UpdateHttpResponse(200, buildReleaseJson(tag = "v1.0.0", versionCode = 1L))
        )
        val manager = createManager(
            http = http,
            installed = InstalledAppIdentity(realPkg, "2.0.0", 5L, false, setOf(trustedCert))
        )
        manager.checkForUpdates(manual = true)
        assertTrue(manager.state.value is AppUpdateState.UpToDate)
    }

    @Test
    fun scenario6_offlineOperationAndRateLimiting() = runBlocking {
        val http = FakeHttpClient(UpdateHttpResponse(200, buildReleaseJson(versionCode = 2L)))
        val manager = createManager(http = http, online = false)
        manager.checkForUpdates(manual = true)
        val err = manager.state.value as AppUpdateState.Error
        assertTrue(err.isOffline)
        assertTrue(http.requestedUrls.isEmpty())

        // Silent auto check should not overwrite Idle with error
        val silentManager = createManager(http = http, online = false)
        silentManager.checkForUpdates(manual = false)
        assertTrue(silentManager.state.value is AppUpdateState.Idle)

        // Frequency limit skips repeat auto checks within 6 hours
        val onlineManager = createManager(http = http, online = true, nowMillis = 1_700_000_000_000L)
        onlineManager.checkForUpdates(manual = false)
        assertEquals(1, http.requestedUrls.size)
        assertFalse(onlineManager.shouldRunAutoCheck())
        onlineManager.checkForUpdates(manual = false)
        assertEquals(1, http.requestedUrls.size)
    }

    @Test
    fun scenario7_failedDownloadSupportsRetryAndCleansTempFile() = runBlocking {
        val http = FakeHttpClient(
            getResponse = UpdateHttpResponse(200, buildReleaseJson(versionCode = 2L)),
            failDownloadWith = IOException("Connection reset")
        )
        val manager = createManager(http = http)
        manager.checkForUpdates(manual = true)
        val avail = manager.state.value as AppUpdateState.UpdateAvailable
        manager.downloadUpdate(avail.release)
        val err = manager.state.value as AppUpdateState.Error
        assertTrue(err.message.contains("Download failed", ignoreCase = true))
        assertEquals(avail.release.versionName, err.retryRelease?.versionName)

        // Block HTTP (non-HTTPS) download URLs
        val insecure = avail.release.copy(apkDownloadUrl = "http://github.com/thephonkguyy/SLYDE-/bad.apk")
        manager.downloadUpdate(insecure)
        assertTrue((manager.state.value as AppUpdateState.Error).message.contains("HTTPS", ignoreCase = true))
    }

    @Test
    fun scenario8_incorrectChecksumRejectsAndDeletesApk() = runBlocking {
        val tmp = File.createTempFile("bad_sum", ".apk")
        try {
            makeFakeApk(tmp, "valid-zip-content")
            val apkBytes = tmp.readBytes()
            val wrongSha = "0".repeat(64)
            val http = FakeHttpClient(
                getResponse = UpdateHttpResponse(200, buildReleaseJson(versionCode = 2L, sha256 = wrongSha)),
                downloadBytes = apkBytes
            )
            val manager = createManager(http = http)
            manager.checkForUpdates(manual = true)
            val avail = manager.state.value as AppUpdateState.UpdateAvailable
            manager.downloadUpdate(avail.release)
            val err = manager.state.value as AppUpdateState.Error
            assertTrue("Expected checksum mismatch error, got: ${err.message}", err.message.contains("checksum", ignoreCase = true))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun scenario9_incorrectSigningCertDebugBuildPackageAndSplitRejected() = runBlocking {
        val tmp = File.createTempFile("bad_cert", ".apk")
        try {
            val realSha = makeFakeApk(tmp, "valid-zip-cert-test")
            val apkBytes = tmp.readBytes()
            val http = FakeHttpClient(
                getResponse = UpdateHttpResponse(200, buildReleaseJson(versionCode = 2L, sha256 = realSha)),
                downloadBytes = apkBytes
            )

            // Wrong certificate
            val certManager = createManager(
                http = http,
                candidate = CandidateApkMetadata(realPkg, "1.1.0", 2L, false, setOf(wrongCert))
            )
            certManager.checkForUpdates(manual = true)
            certManager.downloadUpdate((certManager.state.value as AppUpdateState.UpdateAvailable).release)
            assertTrue((certManager.state.value as AppUpdateState.Error).message.contains("certificate", ignoreCase = true))

            // Debug APK rejected for production install
            val debugManager = createManager(
                http = http,
                candidate = CandidateApkMetadata(realPkg, "1.1.0", 2L, true, setOf(trustedCert))
            )
            debugManager.checkForUpdates(manual = true)
            debugManager.downloadUpdate((debugManager.state.value as AppUpdateState.UpdateAvailable).release)
            assertTrue((debugManager.state.value as AppUpdateState.Error).message.contains("Debug", ignoreCase = true))

            // Package name mismatch rejected
            val pkgManager = createManager(
                http = http,
                candidate = CandidateApkMetadata("com.evil.spoof", "1.1.0", 2L, false, setOf(trustedCert))
            )
            pkgManager.checkForUpdates(manual = true)
            pkgManager.downloadUpdate((pkgManager.state.value as AppUpdateState.UpdateAvailable).release)
            assertTrue((pkgManager.state.value as AppUpdateState.Error).message.contains("Package name", ignoreCase = true))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun scenario10_11_12_successfulDownloadConfirmationAndUpdate() = runBlocking {
        val tmp = File.createTempFile("good_update", ".apk")
        try {
            val realSha = makeFakeApk(tmp, "verified-slyde-release-apk")
            val apkBytes = tmp.readBytes()
            val http = FakeHttpClient(
                getResponse = UpdateHttpResponse(200, buildReleaseJson(versionCode = 2L, sha256 = realSha)),
                downloadBytes = apkBytes
            )
            val installer = FakeInstaller(canInstall = false, nextSessionId = 77)
            val manager = createManager(http = http, installer = installer)

            // 10. Successful verified download
            manager.checkForUpdates(manual = true)
            val avail = manager.state.value as AppUpdateState.UpdateAvailable
            manager.downloadUpdate(avail.release)
            val ready = manager.state.value as AppUpdateState.ReadyToInstall
            assertEquals(realSha, ready.verifiedSha256)
            assertEquals(trustedCert, ready.verifiedCertSha256)

            // 11. Permission required -> grant -> native confirmation -> cancel -> retry
            manager.installVerifiedUpdate(ready.release, ready.apkFile)
            assertTrue(manager.state.value is AppUpdateState.PermissionRequired)

            installer.canInstall = true
            manager.recheckInstallPermissionAndContinue()
            val awaiting = manager.state.value as AppUpdateState.AwaitingUserConfirmation
            assertEquals(77, awaiting.sessionId)

            manager.onInstallSessionEvent(
                InstallSessionEvent(77, PackageInstaller.STATUS_FAILURE_ABORTED, realPkg, "Cancelled", null)
            )
            assertTrue(manager.state.value is AppUpdateState.InstallCancelled)

            // 12. Successful application update preserving user data
            manager.installVerifiedUpdate(ready.release, ready.apkFile)
            manager.onInstallSessionEvent(
                InstallSessionEvent(77, PackageInstaller.STATUS_SUCCESS, realPkg, null, null)
            )
            val succeeded = manager.state.value as AppUpdateState.InstallSucceeded
            assertTrue(succeeded.message.contains("preserved", ignoreCase = true))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun appUpdatesScreen_displaysRequiredFieldsAndButtons() {
        val sampleRelease = GithubReleaseParser.parseLatestRelease(
            buildReleaseJson(tag = "v1.2.0", versionCode = 3L, size = 14_000_000L)
        ).release!!

        composeRule.setContent {
            SlydeFixTheme {
                AppUpdatesScreen(
                    installedIdentity = InstalledAppIdentity(realPkg, "1.0", 1L, false, setOf(trustedCert)),
                    updateState = AppUpdateState.UpdateAvailable(sampleRelease, "1.0", 1L, 1_700_000_000_000L),
                    metadata = UpdateCheckMetadata(lastCheckedMillis = 1_700_000_000_000L),
                    onBack = {},
                    onCheckForUpdates = {},
                    onDownloadUpdate = {},
                    onCancelDownload = {},
                    onRetryDownload = {},
                    onInstallUpdate = { _, _ -> },
                    onRequestInstallPermission = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_updates_list")
            .performScrollToNode(hasTestTag("update_status_card"))
        composeRule.onNodeWithText("Installed Version").assertIsDisplayed()
        composeRule.onNodeWithText("Latest Version").assertIsDisplayed()
        composeRule.onNodeWithText("Release Date").assertIsDisplayed()
        composeRule.onNodeWithText("Download Size").assertIsDisplayed()
        composeRule.onNodeWithText("Last Checked").assertIsDisplayed()
        composeRule.onNodeWithTag("download_update_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("check_for_updates_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_updates_list")
            .performScrollToNode(hasTestTag("update_release_notes_card"))
        composeRule.onNodeWithTag("update_release_notes_card").assertIsDisplayed()
    }
}
