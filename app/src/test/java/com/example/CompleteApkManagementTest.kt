package com.example

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.installer.ApkEntryMeta
import com.example.data.installer.ApkMetadata
import com.example.data.installer.ObbAssetEntry
import com.example.data.installer.PackageArchiveUtils
import com.example.data.installer.PackageInstallState
import com.example.data.installer.PackageKind
import com.example.data.installer.SplitApkEntry
import com.example.data.installer.VersionConflictStatus
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.ui.components.ApkArchiveBrowseUtils
import com.example.ui.components.ApkManagementHeader
import com.example.ui.theme.SlydeFixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompleteApkManagementTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleEntries(): List<ApkEntryMeta> = listOf(
        ApkEntryMeta("AndroidManifest.xml", 1200, 500, isDirectory = false, method = 8, isEditableText = false, isSignatureFile = false),
        ApkEntryMeta("classes.dex", 45000, 18000, isDirectory = false, method = 8, isEditableText = false, isSignatureFile = false),
        ApkEntryMeta("assets/", 0, 0, isDirectory = true, method = 0, isEditableText = false, isSignatureFile = false),
        ApkEntryMeta("assets/config.json", 420, 200, isDirectory = false, method = 8, isEditableText = true, isSignatureFile = false),
        ApkEntryMeta("assets/images/logo.png", 9200, 9100, isDirectory = false, method = 0, isEditableText = false, isSignatureFile = false),
        ApkEntryMeta("res/values/strings.xml", 800, 320, isDirectory = false, method = 8, isEditableText = false, isSignatureFile = false),
        ApkEntryMeta("lib/arm64-v8a/libcore.so", 64000, 28000, isDirectory = false, method = 8, isEditableText = false, isSignatureFile = false)
    )

    @Test
    fun folderHierarchyAndBreadcrumbsResolveCorrectly() {
        val entries = sampleEntries()

        val rootListing = ApkArchiveBrowseUtils.listChildren(entries, "")
        assertEquals(listOf("assets", "lib", "res"), rootListing.folders.map { it.name })
        assertEquals(listOf("AndroidManifest.xml", "classes.dex"), rootListing.files.map { it.name })

        val assetsListing = ApkArchiveBrowseUtils.listChildren(entries, "assets/")
        assertEquals(listOf("images"), assetsListing.folders.map { it.name })
        assertEquals(listOf("assets/config.json"), assetsListing.files.map { it.name })

        val crumbs = ApkArchiveBrowseUtils.breadcrumbs("assets/images/")
        assertEquals(
            listOf("Root" to "", "assets" to "assets/", "images" to "assets/images/"),
            crumbs
        )
    }

    @Test
    fun selectionFilterExcludesDirectoriesAndUnknownEntries() {
        val entries = sampleEntries()
        val filtered = ApkArchiveBrowseUtils.filterSelectedExtractable(
            selectedNames = setOf("assets/", "assets/config.json", "does/not/exist.txt", "classes.dex"),
            allEntries = entries
        )
        assertEquals(setOf("assets/config.json", "classes.dex"), filtered)
    }

    @Test
    fun versionConflictAndXapkCompatibilityWork() {
        assertEquals(VersionConflictStatus.NEW_INSTALL, PackageArchiveUtils.resolveVersionConflict(null, 10))
        assertEquals(VersionConflictStatus.UPGRADE, PackageArchiveUtils.resolveVersionConflict(10, 12))
        assertEquals(VersionConflictStatus.SAME_VERSION, PackageArchiveUtils.resolveVersionConflict(10, 10))
        assertEquals(VersionConflictStatus.DOWNGRADE_CONFLICT, PackageArchiveUtils.resolveVersionConflict(12, 10))

        val splits = listOf(
            SplitApkEntry("base.apk", 10_000, isBase = true, splitName = "base", abiTag = null),
            SplitApkEntry("config.arm64_v8a.apk", 5_000, isBase = false, splitName = "config.arm64_v8a", abiTag = "arm64-v8a"),
            SplitApkEntry("config.x86_64.apk", 5_000, isBase = false, splitName = "config.x86_64", abiTag = "x86_64")
        )
        val (selected, warning) = PackageArchiveUtils.filterCompatibleSplits(splits, arrayOf("arm64-v8a"))
        assertEquals(2, selected.size)
        assertTrue(selected.any { it.isBase })
        assertTrue(selected.any { it.abiTag == "arm64-v8a" })
        assertFalse(selected.any { it.abiTag == "x86_64" })
        assertEquals(null, warning)
    }

    @Test
    fun apkManagementHeaderDisplaysProminentThreeActionsAndInstalledShortcuts() {
        var installTapped = false
        var openPkg: String? = null
        var editTapped = false
        var appInfoPkg: String? = null
        var uninstallPkg: String? = null

        val fakeItem = FileItem(
            id = "apk_1",
            name = "sample_app.apk",
            uri = Uri.parse("file:///tmp/sample_app.apk"),
            path = "/tmp/sample_app.apk",
            sizeBytes = 4_200_000L,
            mimeType = "application/vnd.android.package-archive",
            extension = "apk",
            category = FileCategory.OTHER,
            lastModifiedMillis = 0L,
            source = FileSource.LOCAL_FILE
        )
        val meta = ApkMetadata(
            kind = PackageKind.XAPK,
            packageName = "com.example.sample",
            appName = "Sample App",
            versionName = "2.1.0",
            versionCode = 21,
            minSdk = 26,
            targetSdk = 35,
            icon = null,
            fileSizeBytes = 4_200_000L,
            sourceFileName = "sample_app.xapk",
            isInstalled = true,
            installedVersionName = "2.0.0",
            installedVersionCode = 20,
            versionConflict = VersionConflictStatus.UPGRADE,
            splitEntries = listOf(
                SplitApkEntry("base.apk", 3_000_000L, isBase = true, splitName = "base"),
                SplitApkEntry("config.arm64_v8a.apk", 1_000_000L, isBase = false, splitName = "config.arm64_v8a", abiTag = "arm64-v8a")
            ),
            obbEntries = listOf(
                ObbAssetEntry("Android/obb/com.example.sample/main.21.com.example.sample.obb", "Android/obb/com.example.sample/main.21.com.example.sample.obb", "com.example.sample", 200_000L)
            ),
            signingSubject = "CN=Example Release",
            signingSha256 = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
        )

        composeRule.setContent {
            SlydeFixTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ApkManagementHeader(
                        fileName = fakeItem.name,
                        fileSizeBytes = fakeItem.sizeBytes,
                        installState = PackageInstallState.Ready(fakeItem, meta),
                        isEditMode = false,
                        hasPendingEdits = false,
                        pendingEditCount = 0,
                        onInstallClick = { installTapped = true },
                        onNativeInstallClick = {},
                        onRequestInstallPermission = {},
                        onOpenInstalledApp = { openPkg = it },
                        onToggleEditMode = { editTapped = true },
                        onOpenAppInfo = { appInfoPkg = it },
                        onUninstallApp = { uninstallPkg = it },
                        onRetryInspect = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("apk_management_header").assertIsDisplayed()
        composeRule.onNodeWithText("Sample App").assertIsDisplayed()
        composeRule.onNodeWithTag("apk_action_install").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("apk_action_open").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("apk_action_edit").assertIsDisplayed().performClick()

        assertTrue(installTapped)
        assertEquals("com.example.sample", openPkg)
        assertTrue(editTapped)

        // Expand details to verify signing certificate, XAPK splits/OBBs, App Info & Uninstall
        composeRule.onNodeWithTag("apk_details_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("apk_app_info_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("apk_uninstall_button").performScrollTo().assertIsDisplayed().performClick()

        assertEquals("com.example.sample", appInfoPkg)
        assertEquals("com.example.sample", uninstallPkg)
    }

    @Test
    fun apkManagementHeaderShowsInstallPermissionBanner() {
        val fakeItem = FileItem(
            id = "apk_2",
            name = "test.apk",
            uri = Uri.parse("file:///tmp/test.apk"),
            path = "/tmp/test.apk",
            sizeBytes = 1_000_000L,
            mimeType = "application/vnd.android.package-archive",
            extension = "apk",
            category = FileCategory.OTHER,
            lastModifiedMillis = 0L,
            source = FileSource.LOCAL_FILE
        )
        val meta = ApkMetadata(
            kind = PackageKind.APK,
            packageName = "com.example.test",
            appName = "Test App",
            versionName = "1.0",
            versionCode = 1,
            minSdk = 24,
            targetSdk = 34,
            icon = null,
            fileSizeBytes = 1_000_000L,
            sourceFileName = "test.apk",
            isInstalled = false,
            installedVersionName = null,
            installedVersionCode = null,
            versionConflict = VersionConflictStatus.NEW_INSTALL
        )

        var permRequested = false
        composeRule.setContent {
            SlydeFixTheme {
                ApkManagementHeader(
                    fileName = fakeItem.name,
                    fileSizeBytes = fakeItem.sizeBytes,
                    installState = PackageInstallState.NeedsInstallPermission(fakeItem, meta),
                    isEditMode = false,
                    hasPendingEdits = false,
                    pendingEditCount = 0,
                    onInstallClick = {},
                    onNativeInstallClick = {},
                    onRequestInstallPermission = { permRequested = true },
                    onOpenInstalledApp = {},
                    onToggleEditMode = {},
                    onOpenAppInfo = {},
                    onUninstallApp = {},
                    onRetryInspect = {}
                )
            }
        }

        composeRule.onNodeWithTag("apk_permission_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("apk_action_install").performClick()
        assertTrue(permRequested)
    }
}
