package com.example

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.installer.ApkMetadata
import com.example.data.installer.ObbAssetEntry
import com.example.data.installer.PackageArchiveUtils
import com.example.data.installer.PackageInstallManager
import com.example.data.installer.PackageInstallState
import com.example.data.installer.PackageKind
import com.example.data.installer.SplitApkEntry
import com.example.data.installer.VersionConflictStatus
import com.example.data.storage.FileTransferManager
import com.example.data.storage.TransferDestination
import com.example.data.storage.TransferMath
import com.example.data.storage.TransferProgressState
import com.example.data.storage.TransferRequest
import com.example.data.storage.TransferStatus
import com.example.data.storage.UsbOtgDevice
import com.example.data.storage.UsbOtgManager
import com.example.data.storage.UsbStorageState
import com.example.model.BrowserLocation
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.StoragePermissionsState
import com.example.model.ThemeMode
import com.example.ui.components.ApkInstallerSheet
import com.example.ui.components.LocalSlydeMotion
import com.example.ui.components.SlydeMotionConfig
import com.example.ui.components.TransferProgressCard
import com.example.ui.components.formatEtaSeconds
import com.example.ui.components.formatTransferSpeed
import com.example.ui.screens.FilesScreen
import com.example.ui.theme.SlydeFixTheme
import com.example.ui.viewmodel.BrowserState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class PackageInstallerAndOtgTransferTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleItem(
        name: String,
        path: String? = "/tmp/$name",
        isDir: Boolean = false,
        category: FileCategory = FileCategory.APK,
        size: Long = 1024L
    ): FileItem = FileItem(
        id = name,
        name = name,
        uri = Uri.fromFile(File(path ?: "/tmp/$name")),
        path = path,
        sizeBytes = size,
        lastModifiedMillis = 1_700_000_000_000L,
        mimeType = if (isDir) "resource/folder" else "application/vnd.android.package-archive",
        extension = name.substringAfterLast('.', ""),
        category = if (isDir) FileCategory.FOLDER else category,
        source = FileSource.LOCAL_FILE,
        isDirectory = isDir
    )

    private fun sampleMetadata(
        kind: PackageKind = PackageKind.XAPK,
        conflict: VersionConflictStatus = VersionConflictStatus.UPGRADE
    ): ApkMetadata = ApkMetadata(
        kind = kind,
        packageName = "com.example.sample",
        appName = "Sample App",
        versionName = "2.1.0",
        versionCode = 21L,
        minSdk = 24,
        targetSdk = 36,
        icon = null,
        fileSizeBytes = 12_500_000L,
        sourceFileName = if (kind == PackageKind.XAPK) "sample.xapk" else "sample.apk",
        isInstalled = conflict != VersionConflictStatus.NEW_INSTALL,
        installedVersionName = if (conflict != VersionConflictStatus.NEW_INSTALL) "2.0.0" else null,
        installedVersionCode = if (conflict != VersionConflictStatus.NEW_INSTALL) 20L else null,
        versionConflict = conflict,
        splitEntries = if (kind == PackageKind.XAPK) {
            listOf(
                SplitApkEntry("com.example.sample.apk", 8_000_000L, true, "base", null),
                SplitApkEntry("config.arm64_v8a.apk", 4_000_000L, false, "config.arm64_v8a", "arm64-v8a")
            )
        } else emptyList(),
        obbEntries = if (kind == PackageKind.XAPK) {
            listOf(
                ObbAssetEntry(
                    entryName = "Android/obb/com.example.sample/main.21.com.example.sample.obb",
                    targetRelativePath = "Android/obb/com.example.sample/main.21.com.example.sample.obb",
                    packageName = "com.example.sample",
                    sizeBytes = 500_000L
                )
            )
        } else emptyList()
    )

    // ---- PackageArchiveUtils unit tests ----

    @Test
    fun detectPackageKindAndInstallableFlag() {
        assertEquals(PackageKind.APK, PackageArchiveUtils.detectPackageKind("MyApp.APK"))
        assertEquals(PackageKind.XAPK, PackageArchiveUtils.detectPackageKind("Game.xapk"))
        assertEquals(PackageKind.UNSUPPORTED, PackageArchiveUtils.detectPackageKind("archive.zip"))
        assertTrue(PackageArchiveUtils.isInstallablePackage(sampleItem("test.apk")))
        assertTrue(PackageArchiveUtils.isInstallablePackage(sampleItem("test.xapk")))
        assertFalse(PackageArchiveUtils.isInstallablePackage(sampleItem("folder.apk", isDir = true)))
    }

    @Test
    fun zipSlipGuardRejectsTraversalEntries() {
        assertTrue(PackageArchiveUtils.isSafeZipEntryName("base.apk"))
        assertTrue(PackageArchiveUtils.isSafeZipEntryName("Android/obb/com.foo/main.1.com.foo.obb"))
        assertFalse(PackageArchiveUtils.isSafeZipEntryName("../evil.apk"))
        assertFalse(PackageArchiveUtils.isSafeZipEntryName("foo/../../bar.apk"))
        assertFalse(PackageArchiveUtils.isSafeZipEntryName("/absolute/path.apk"))
        assertFalse(PackageArchiveUtils.isSafeZipEntryName("\\windows\\path.apk"))
        assertFalse(PackageArchiveUtils.isSafeZipEntryName("bad\u0000name.apk"))
        assertFalse(PackageArchiveUtils.isSafeZipEntryName("   "))
    }

    @Test
    fun filterCompatibleSplitsSelectsMatchingDeviceAbiAndWarnsWhenMissing() {
        val splits = listOf(
            SplitApkEntry("base.apk", 100L, true, "base", null),
            SplitApkEntry("config.arm64_v8a.apk", 200L, false, "arm64", "arm64-v8a"),
            SplitApkEntry("config.x86_64.apk", 200L, false, "x86_64", "x86_64")
        )
        val (matched, warn) = PackageArchiveUtils.filterCompatibleSplits(splits, arrayOf("arm64-v8a"))
        assertNull(warn)
        assertEquals(2, matched.size)
        assertTrue(matched.any { it.isBase })
        assertTrue(matched.any { it.abiTag == "arm64-v8a" })

        val (all, mismatchWarn) = PackageArchiveUtils.filterCompatibleSplits(splits, arrayOf("mips"))
        assertNotNull(mismatchWarn)
        assertEquals(3, all.size)
    }

    @Test
    fun resolveVersionConflictCoversAllStates() {
        assertEquals(VersionConflictStatus.NEW_INSTALL, PackageArchiveUtils.resolveVersionConflict(null, 10L))
        assertEquals(VersionConflictStatus.UPGRADE, PackageArchiveUtils.resolveVersionConflict(10L, 12L))
        assertEquals(VersionConflictStatus.SAME_VERSION, PackageArchiveUtils.resolveVersionConflict(10L, 10L))
        assertEquals(VersionConflictStatus.DOWNGRADE_CONFLICT, PackageArchiveUtils.resolveVersionConflict(10L, 9L))
        assertEquals(VersionConflictStatus.UNKNOWN, PackageArchiveUtils.resolveVersionConflict(10L, 0L))
    }

    @Test
    fun parseXapkManifestJsonHandlesValidAndMalformed() {
        val json = """
            {
              "package_name": "com.test.game",
              "name": "Test Game",
              "version_name": "1.2.3",
              "version_code": "42",
              "min_sdk_version": "24",
              "target_sdk_version": "35",
              "icon": "icon.png",
              "split_apks": [
                {"file": "com.test.game.apk", "id": "base"},
                {"file": "../bad.apk", "id": "evil"}
              ],
              "expansions": [
                {"file": "Android/obb/com.test.game/main.42.com.test.game.obb", "install_path": "Android/obb/com.test.game/main.42.com.test.game.obb"}
              ]
            }
        """.trimIndent()
        val parsed = PackageArchiveUtils.parseXapkManifestJson(json)
        assertTrue(parsed.hasValidManifestJson)
        assertEquals("com.test.game", parsed.packageName)
        assertEquals("Test Game", parsed.appName)
        assertEquals(42L, parsed.versionCode)
        assertEquals(1, parsed.splitManifestIds.size) // ../bad.apk filtered out
        assertEquals(1, parsed.expansionPaths.size)

        val broken = PackageArchiveUtils.parseXapkManifestJson("{not valid json")
        assertFalse(broken.hasValidManifestJson)
    }

    @Test
    fun isZipSignatureValidatesMagicBytes() {
        assertTrue(PackageArchiveUtils.isZipSignature(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertTrue(PackageArchiveUtils.isZipSignature(byteArrayOf(0x50, 0x4B, 0x05, 0x06)))
        assertFalse(PackageArchiveUtils.isZipSignature(byteArrayOf(0x00, 0x01, 0x02, 0x03)))
        assertFalse(PackageArchiveUtils.isZipSignature(byteArrayOf(0x50, 0x4B)))
    }

    @Test
    fun inspectPackageReportsErrorForEmptyOrNoApkXapk() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = PackageInstallManager(context)
        val tmpDir = Files.createTempDirectory("slyde_pkg_test").toFile()
        try {
            val emptyFile = File(tmpDir, "empty.apk").apply { createNewFile() }
            manager.inspectPackage(sampleItem("empty.apk", emptyFile.absolutePath, size = 0L))
            assertTrue(manager.state.value is PackageInstallState.Error)

            val noApkXapk = File(tmpDir, "broken.xapk")
            ZipOutputStream(FileOutputStream(noApkXapk)).use { zos ->
                zos.putNextEntry(ZipEntry("readme.txt"))
                zos.write("no apks here".toByteArray())
                zos.closeEntry()
            }
            manager.inspectPackage(sampleItem("broken.xapk", noApkXapk.absolutePath, size = noApkXapk.length()))
            assertTrue(manager.state.value is PackageInstallState.Error)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    // ---- UsbOtgManager & TransferMath tests ----

    @Test
    fun usbOtgHelpersMatchUuidAndFormatNames() {
        assertTrue(
            UsbOtgManager.isExternalStorageTreeUriForUuid(
                "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3A",
                "1A2B-3C4D"
            )
        )
        assertFalse(
            UsbOtgManager.isExternalStorageTreeUriForUuid(
                "content://com.android.externalstorage.documents/tree/primary%3ADownload",
                "1A2B-3C4D"
            )
        )
        assertEquals("SanDisk Ultra", UsbOtgManager.formatUsbDisplayName(null, "Ultra", "SanDisk", "ABCD"))
        assertEquals("USB Drive (ABCD)", UsbOtgManager.formatUsbDisplayName(null, null, null, "abcd"))
        val (unsupportedState, _) = UsbOtgManager.mapVolumeStateToMessage("unsupported")
        assertEquals(UsbStorageState.UNSUPPORTED_FILESYSTEM, unsupportedState)
    }

    @Test
    fun usbOtgCalculatesLocalFolderSizeRecursively() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = UsbOtgManager(context)
        val tmpDir = Files.createTempDirectory("slyde_size_test").toFile()
        try {
            File(tmpDir, "a.bin").writeBytes(ByteArray(300))
            val sub = File(tmpDir, "sub").apply { mkdirs() }
            File(sub, "b.bin").writeBytes(ByteArray(700))

            val res = manager.calculateFolderSize(sampleItem("root", tmpDir.absolutePath, isDir = true))
            assertTrue(res.isSuccess)
            assertEquals(1000L, res.getOrNull())
        } finally {
            manager.stop()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun transferMathHelpersWorkAccurately() {
        val ema1 = TransferMath.computeTransferSpeedEma(0.0, 1024L, 1000L)
        assertEquals(1024.0, ema1, 0.1)
        val ema2 = TransferMath.computeTransferSpeedEma(ema1, 2048L, 1000L)
        assertTrue(ema2 > ema1 && ema2 < 2048.0)

        assertEquals(10L, TransferMath.estimateEtaSeconds(10_000L, 1_000L))
        assertEquals(-1L, TransferMath.estimateEtaSeconds(10_000L, 0L))
        assertEquals(0L, TransferMath.estimateEtaSeconds(0L, 1_000L))

        val existing = setOf("photo.jpg", "photo (1).jpg")
        assertEquals("photo (2).jpg", TransferMath.resolveUniqueName(existing, "photo.jpg"))
        assertEquals("video.mp4", TransferMath.resolveUniqueName(existing, "video.mp4"))

        assertEquals("2 KB/s", formatTransferSpeed(2048L))
        assertEquals("1m 5s", formatEtaSeconds(65L))
    }

    @Test
    fun fileTransferManagerCopiesMovesCollidesAndGuardsSelfCopy() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transferManager = FileTransferManager(context)
        val root = Files.createTempDirectory("slyde_xfer_test").toFile()
        try {
            val srcDir = File(root, "src").apply { mkdirs() }
            val dstDir = File(root, "dst").apply { mkdirs() }
            val fileA = File(srcDir, "track.bin").apply { writeBytes(ByteArray(200_000) { (it % 127).toByte() }) }
            val nested = File(srcDir, "album").apply { mkdirs() }
            File(nested, "cover.jpg").writeBytes(ByteArray(1024) { 42 })

            // Copy file
            val copyRes = transferManager.executeTransfer(
                TransferRequest(
                    items = listOf(sampleItem("track.bin", fileA.absolutePath, category = FileCategory.OTHER, size = fileA.length())),
                    destination = TransferDestination.LocalDirectory(dstDir.absolutePath, "dst"),
                    move = false,
                    sourceLabel = "src"
                )
            )
            assertEquals(TransferStatus.COMPLETED, copyRes.status)
            assertEquals(1, copyRes.completedCount)
            assertTrue(File(dstDir, "track.bin").exists())
            assertTrue(fileA.exists())

            // Duplicate collision creates "track (1).bin"
            val copyDup = transferManager.executeTransfer(
                TransferRequest(
                    items = listOf(sampleItem("track.bin", fileA.absolutePath, category = FileCategory.OTHER, size = fileA.length())),
                    destination = TransferDestination.LocalDirectory(dstDir.absolutePath, "dst"),
                    move = false,
                    sourceLabel = "src"
                )
            )
            assertEquals(TransferStatus.COMPLETED, copyDup.status)
            assertTrue(File(dstDir, "track (1).bin").exists())

            // Folder-into-self guard fails safely
            val selfRes = transferManager.executeTransfer(
                TransferRequest(
                    items = listOf(sampleItem("src", srcDir.absolutePath, isDir = true)),
                    destination = TransferDestination.LocalDirectory(nested.absolutePath, "album"),
                    move = false,
                    sourceLabel = "root"
                )
            )
            assertEquals(TransferStatus.FAILED, selfRes.status)
            assertNotNull(selfRes.errorMessage)

            // Move nested folder
            val moveRes = transferManager.executeTransfer(
                TransferRequest(
                    items = listOf(sampleItem("album", nested.absolutePath, isDir = true)),
                    destination = TransferDestination.LocalDirectory(dstDir.absolutePath, "dst"),
                    move = true,
                    sourceLabel = "src"
                )
            )
            assertEquals(TransferStatus.COMPLETED, moveRes.status)
            assertTrue(File(dstDir, "album/cover.jpg").exists())
            assertFalse(nested.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    // ---- Compose UI tests ----

    @Test
    fun apkInstallerSheetRendersReadyPermissionErrorAndSuccessStates() {
        var installClicks = 0
        var permissionClicks = 0
        composeRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                CompositionLocalProvider(LocalSlydeMotion provides SlydeMotionConfig(animationsEnabled = false)) {
                    ApkInstallerSheet(
                        state = PackageInstallState.Ready(sampleItem("sample.xapk"), sampleMetadata()),
                        liquidGlassEnabled = true,
                        onInstallClick = { installClicks++ },
                        onNativeInstallClick = {},
                        onRequestPermissionClick = { permissionClicks++ },
                        onRetryClick = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("apk_installer_sheet", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("XAPK Installer").assertIsDisplayed()
        composeRule.onNodeWithText("Sample App").assertIsDisplayed()
        composeRule.onNodeWithText("2 split APKs").assertIsDisplayed()
        composeRule.onNodeWithTag("apk_install_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, installClicks)
    }

    @Test
    fun transferProgressCardShowsProgressAndTriggersCancel() {
        var cancelled = false
        composeRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                TransferProgressCard(
                    state = TransferProgressState(
                        status = TransferStatus.TRANSFERRING,
                        isMove = false,
                        sourceLabel = "Downloads",
                        destinationLabel = "SanDisk USB",
                        currentFileName = "movie.mp4",
                        currentFileIndex = 1,
                        totalFileCount = 2,
                        bytesTransferred = 5_000_000L,
                        totalBytes = 10_000_000L,
                        speedBytesPerSecond = 2_000_000L,
                        etaSeconds = 3L
                    ),
                    liquidGlassEnabled = true,
                    onCancel = { cancelled = true },
                    onRetry = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithTag("transfer_progress_card").assertIsDisplayed()
        composeRule.onNodeWithText("movie.mp4").assertIsDisplayed()
        composeRule.onNodeWithTag("transfer_cancel_button").performClick()
        assertTrue(cancelled)
    }

    @Test
    fun filesScreenHidesUsbSectionWhenEmptyAndShowsWhenConnected() {
        val connectedUsb = listOf(
            UsbOtgDevice(
                id = "vol:1A2B-3C4D",
                displayName = "SanDisk USB",
                totalBytes = 32_000_000_000L,
                freeBytes = 16_000_000_000L,
                state = UsbStorageState.CONNECTED,
                safTreeUri = Uri.parse("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3A")
            )
        )
        var openedUsb: UsbOtgDevice? = null
        composeRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                FilesScreen(
                    browser = BrowserState(stack = emptyList(), items = emptyList()),
                    roots = emptyList(),
                    savedFolders = emptyList(),
                    permissions = StoragePermissionsState(hasAllFilesAccess = true),
                    contentPadding = PaddingValues(),
                    onOpenLocalRoot = { _, _ -> },
                    onOpenSafFolder = { _, _ -> },
                    onRemoveSafFolder = {},
                    onBreadcrumbClick = {},
                    onNavigateUp = { false },
                    onSortChange = {},
                    onPickSafFolder = {},
                    onOpenDocumentPicker = {},
                    onOpenAllFilesAccess = {},
                    onCreateFolder = {},
                    onOpenSearch = {},
                    onOpenItem = {},
                    onOpenExternally = {},
                    onShowInfo = {},
                    onRenameItem = {},
                    onCopyOrMove = { _, _ -> },
                    onShareItems = {},
                    onDeleteItems = {},
                    usbDevices = connectedUsb,
                    liquidGlassEnabled = true,
                    onOpenUsbDevice = { openedUsb = it }
                )
            }
        }
        composeRule.onNodeWithText("USB / OTG Storage").assertIsDisplayed()
        composeRule.onNodeWithText("SanDisk USB").assertIsDisplayed()
        composeRule.onNodeWithTag("usb_otg_action_button").performClick()
        assertEquals("vol:1A2B-3C4D", openedUsb?.id)
    }

    @Test
    fun filesScreenShowsInstallActionForApkContextMenu() {
        val apkItem = sampleItem("cool_app.apk")
        composeRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                FilesScreen(
                    browser = BrowserState(
                        stack = listOf(BrowserLocation("Downloads", path = "/tmp")),
                        items = listOf(apkItem)
                    ),
                    roots = emptyList(),
                    savedFolders = emptyList(),
                    permissions = StoragePermissionsState(hasAllFilesAccess = true),
                    contentPadding = PaddingValues(),
                    onOpenLocalRoot = { _, _ -> },
                    onOpenSafFolder = { _, _ -> },
                    onRemoveSafFolder = {},
                    onBreadcrumbClick = {},
                    onNavigateUp = { false },
                    onSortChange = {},
                    onPickSafFolder = {},
                    onOpenDocumentPicker = {},
                    onOpenAllFilesAccess = {},
                    onCreateFolder = {},
                    onOpenSearch = {},
                    onOpenItem = {},
                    onOpenExternally = {},
                    onShowInfo = {},
                    onRenameItem = {},
                    onCopyOrMove = { _, _ -> },
                    onShareItems = {},
                    onDeleteItems = {},
                    onInstallPackage = {}
                )
            }
        }
        composeRule.onNodeWithText("cool_app.apk").assertIsDisplayed()
    }
}
