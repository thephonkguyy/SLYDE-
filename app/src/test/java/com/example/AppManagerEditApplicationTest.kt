package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.installer.ApkEditPlan
import com.example.data.installer.ApkEditorEngine
import com.example.data.installer.InstalledAppApkPreparer
import com.example.data.installer.PackageArchiveUtils
import com.example.data.installer.PreparedAppPackage
import com.example.data.installer.ResolvedAppApkPaths
import com.example.ui.screens.AppActionSheetContent
import com.example.ui.screens.InstalledAppItem
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppManagerEditApplicationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createComposeRule()

    private fun writeSyntheticApk(file: File, entries: Map<String, ByteArray>): File {
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun singleUserAppCreatesSafeWorkingCopyAndSupportsModifyRebuildAndSign(): Unit = runBlocking {
        val baseApk = writeSyntheticApk(
            tempFolder.newFile("user_app_base.apk"),
            mapOf(
                "AndroidManifest.xml" to byteArrayOf(0x03, 0x00, 0x08, 0x00, 0x10, 0x00, 0x00, 0x00),
                "assets/config.json" to """{"theme":"dark","debug":false}""".toByteArray(Charsets.UTF_8),
                "classes.dex" to "dex\n035\u0000dummy".toByteArray(Charsets.UTF_8)
            )
        )
        val originalBytes = baseApk.readBytes()
        val workspaceDir = tempFolder.newFolder("workspace")
        val rebuildDir = tempFolder.newFolder("rebuilt")

        val resolved = ResolvedAppApkPaths(
            packageName = "com.example.userapp",
            appName = "User App",
            versionName = "2.0.1",
            versionCode = 201L,
            minSdk = 24,
            targetSdk = 35,
            isSystemApp = false,
            baseApkPath = baseApk.absolutePath,
            splitApkPaths = emptyList(),
            splitNames = emptyList()
        )

        val prepResult = InstalledAppApkPreparer.prepareFromResolvedPaths(
            resolved = resolved,
            outputDir = workspaceDir,
            availableStorageBytes = 500L * 1024L * 1024L
        )
        assertTrue(prepResult.isSuccess)
        val prepared = prepResult.getOrThrow()
        assertTrue(prepared is PreparedAppPackage.SingleApk)
        assertNotEquals(baseApk.canonicalPath, prepared.workingFile.canonicalPath)
        assertTrue(prepared.workingFile.name.endsWith(".apk"))

        // Modify working copy and rebuild + v1-sign into a new APK
        val plan = ApkEditPlan(
            replacedTextEntries = mapOf("assets/config.json" to """{"theme":"light","debug":true}"""),
            addedFiles = mapOf("assets/note.txt" to "edited in SYLDE".toByteArray(Charsets.UTF_8))
        )
        val rebuildRes = ApkEditorEngine.rebuildToNewFile(
            sourceFile = prepared.workingFile,
            outputDir = rebuildDir,
            originalFileName = prepared.workingFile.name,
            plan = plan,
            signOutput = true
        )
        assertTrue(rebuildRes.isSuccess)
        val built = rebuildRes.getOrThrow()
        assertTrue(built.integrityVerified)
        assertTrue(built.isSigned)
        assertTrue(built.outputFile.name.endsWith(".apk"))
        assertNotEquals(prepared.workingFile.canonicalPath, built.outputFile.canonicalPath)
        assertTrue(built.statusNote.contains("v2/v3", ignoreCase = true))

        // Verify original APK was never modified
        assertTrue(originalBytes.contentEquals(baseApk.readBytes()))

        // Verify rebuilt APK passes strict JAR v1 signature verification and contains edits
        JarFile(built.outputFile, true).use { jar ->
            val updatedConfig = jar.getInputStream(jar.getJarEntry("assets/config.json")).use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            assertTrue(updatedConfig.contains("\"light\""))
            val addedNote = jar.getInputStream(jar.getJarEntry("assets/note.txt")).use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            assertEquals("edited in SYLDE", addedNote)
        }
    }

    @Test
    fun splitApkAppBundlesBaseAndAllSplitsIntoVerifiedXapk(): Unit = runBlocking {
        val baseApk = writeSyntheticApk(
            tempFolder.newFile("split_base.apk"),
            mapOf("AndroidManifest.xml" to byteArrayOf(0x03, 0x00, 0x08, 0x00))
        )
        val armSplit = writeSyntheticApk(
            tempFolder.newFile("split_config.arm64_v8a.apk"),
            mapOf("lib/arm64-v8a/libdemo.so" to byteArrayOf(0x7F, 0x45, 0x4C, 0x46))
        )
        val enSplit = writeSyntheticApk(
            tempFolder.newFile("split_config.en.apk"),
            mapOf("resources.arsc" to byteArrayOf(0x02, 0x00, 0x0C, 0x00))
        )
        val workspaceDir = tempFolder.newFolder("split_workspace")

        val resolved = ResolvedAppApkPaths(
            packageName = "com.example.splitapp",
            appName = "Split App",
            versionName = "3.4.0",
            versionCode = 340L,
            minSdk = 26,
            targetSdk = 35,
            isSystemApp = false,
            baseApkPath = baseApk.absolutePath,
            splitApkPaths = listOf(armSplit.absolutePath, enSplit.absolutePath),
            splitNames = listOf("config.arm64_v8a", "config.en")
        )

        val prepResult = InstalledAppApkPreparer.prepareFromResolvedPaths(
            resolved = resolved,
            outputDir = workspaceDir,
            availableStorageBytes = 500L * 1024L * 1024L
        )
        assertTrue(prepResult.isSuccess)
        val bundle = prepResult.getOrThrow()
        assertTrue(bundle is PreparedAppPackage.SplitXapkBundle)
        assertEquals(3, bundle.splitCount)
        assertTrue(bundle.workingFile.name.endsWith(".xapk"))

        ZipFile(bundle.workingFile).use { zip ->
            val manifestJson = zip.getInputStream(zip.getEntry("manifest.json")).use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            val parsed = PackageArchiveUtils.parseXapkManifestJson(manifestJson)
            assertTrue(parsed.hasValidManifestJson)
            assertEquals("com.example.splitapp", parsed.packageName)
            assertEquals("3.4.0", parsed.versionName)
            assertEquals(340L, parsed.versionCode)
            assertEquals(3, parsed.splitManifestIds.size)
            assertTrue(zip.getEntry("base.apk") != null)
            assertTrue(zip.getEntry("split_config.arm64_v8a.apk") != null)
            assertTrue(zip.getEntry("split_config.en.apk") != null)
        }

        // Rebuilding outer XAPK preserves .xapk extension and skips outer JAR signing
        val outDir = tempFolder.newFolder("xapk_out")
        val rebuiltXapk = ApkEditorEngine.rebuildToNewFile(
            sourceFile = bundle.workingFile,
            outputDir = outDir,
            originalFileName = bundle.workingFile.name,
            plan = ApkEditPlan(),
            signOutput = true
        ).getOrThrow()
        assertTrue(rebuiltXapk.outputFile.name.endsWith(".xapk"))
        assertFalse(rebuiltXapk.isSigned)
        assertTrue(rebuiltXapk.integrityVerified)
        assertTrue(rebuiltXapk.statusNote.contains("split-APK bundle", ignoreCase = true))
    }

    @Test
    fun inaccessibleMissingSplitAndLowStorageReturnClearErrors(): Unit = runBlocking {
        val workspaceDir = tempFolder.newFolder("err_workspace")

        // Missing system APK
        val missingSys = ResolvedAppApkPaths(
            packageName = "com.android.protected",
            appName = "Protected System App",
            versionName = "1.0",
            versionCode = 1L,
            minSdk = 30,
            targetSdk = 35,
            isSystemApp = true,
            baseApkPath = File(tempFolder.root, "missing_system.apk").absolutePath,
            splitApkPaths = emptyList(),
            splitNames = emptyList()
        )
        val missingRes = InstalledAppApkPreparer.prepareFromResolvedPaths(missingSys, workspaceDir)
        assertTrue(missingRes.isFailure)
        assertTrue(missingRes.exceptionOrNull()?.message.orEmpty().contains("protected", ignoreCase = true))

        // Valid base APK but missing split APK -> must refuse to silently export only base
        val validBase = writeSyntheticApk(
            tempFolder.newFile("valid_base.apk"),
            mapOf("AndroidManifest.xml" to byteArrayOf(0x03, 0x00, 0x08, 0x00))
        )
        val missingSplit = ResolvedAppApkPaths(
            packageName = "com.example.incompletesplit",
            appName = "Incomplete Split",
            versionName = "1.0",
            versionCode = 1L,
            minSdk = 24,
            targetSdk = 35,
            isSystemApp = false,
            baseApkPath = validBase.absolutePath,
            splitApkPaths = listOf(File(tempFolder.root, "gone_split.apk").absolutePath),
            splitNames = listOf("config.arm64_v8a")
        )
        val splitErr = InstalledAppApkPreparer.prepareFromResolvedPaths(missingSplit, workspaceDir)
        assertTrue(splitErr.isFailure)
        assertTrue(splitErr.exceptionOrNull()?.message.orEmpty().contains("split", ignoreCase = true))

        // Insufficient storage check
        val lowSpace = ResolvedAppApkPaths(
            packageName = "com.example.big",
            appName = "Big App",
            versionName = "1.0",
            versionCode = 1L,
            minSdk = 24,
            targetSdk = 35,
            isSystemApp = false,
            baseApkPath = validBase.absolutePath,
            splitApkPaths = emptyList(),
            splitNames = emptyList()
        )
        val spaceErr = InstalledAppApkPreparer.prepareFromResolvedPaths(
            resolved = lowSpace,
            outputDir = workspaceDir,
            availableStorageBytes = 100L,
            safetyMarginBytes = 16L * 1024L * 1024L
        )
        assertTrue(spaceErr.isFailure)
        assertTrue(spaceErr.exceptionOrNull()?.message.orEmpty().contains("storage", ignoreCase = true))
    }

    @Test
    fun editApplicationCardPlacedBetweenExportAndUninstallAndTriggersAction() {
        var editClicked = false
        val app = InstalledAppItem(
            packageName = "com.example.demo",
            appName = "Demo App",
            versionName = "1.2.3",
            versionCode = 123L,
            isSystemApp = false,
            installTime = 0L,
            updateTime = 0L,
            sourceDir = "/data/app/demo/base.apk",
            icon = null,
            fileSizeBytes = 12_345_678L
        )

        composeRule.setContent {
            SlydeFixTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    AppActionSheetContent(
                        app = app,
                        onDismiss = {},
                        onOpen = {},
                        onSettings = {},
                        onUninstall = {},
                        onExportApk = {},
                        onEditApplication = { editClicked = true }
                    )
                }
            }
        }

        val exportBounds = composeRule.onNodeWithText("Export APK File").performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
        val editBounds = composeRule.onNodeWithTag("action_edit_application").performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
        val uninstallBounds = composeRule.onNodeWithText("Uninstall Application").performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Edit Application must appear below Export APK File", editBounds.top > exportBounds.top)
        assertTrue("Edit Application must appear above Uninstall Application", editBounds.top < uninstallBounds.top)

        composeRule.onNodeWithTag("action_edit_application").performScrollTo().performClick()
        assertTrue(editClicked)
    }
}
