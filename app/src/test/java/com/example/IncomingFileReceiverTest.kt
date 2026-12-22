package com.example

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.storage.ArchiveEngine
import com.example.data.storage.FileSystemRepository
import com.example.model.AppSettings
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.FileTypeDetector
import com.example.model.UniversalViewerKind
import com.example.receiver.IncomingErrorKind
import com.example.receiver.IncomingFileResolver
import com.example.receiver.IncomingResolvedEntry
import com.example.receiver.IncomingSessionState
import com.example.ui.screens.IncomingFileScreen
import com.example.ui.theme.SlydeFixTheme
import com.example.vault.KeyHardwareReport
import com.example.vault.VaultCryptoEngine
import com.example.vault.VaultKeystoreBridge
import com.example.vault.VaultLockResult
import com.example.vault.VaultOriginalRemovalState
import com.example.vault.VaultRepository
import com.example.vault.WrappedKeyBlob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class IncomingFileReceiverTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var fileSystemRepo: FileSystemRepository
    private lateinit var tempDir: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        fileSystemRepo = FileSystemRepository(context)
        tempDir = File(context.externalCacheDir ?: File("/tmp"), "incoming_test_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        context.getSharedPreferences("sylde_vault_auth_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "sylde_vault").deleteRecursively()
        File(context.cacheDir, "sylde_vault_tmp").deleteRecursively()
    }

    private class FakeKeystoreBridge : VaultKeystoreBridge {
        private val keys = HashMap<String, ByteArray>()
        override fun ensureMasterKey(alias: String, strictBiometricBinding: Boolean): Result<KeyHardwareReport> {
            if (!keys.containsKey(alias)) keys[alias] = VaultCryptoEngine.generateRandomBytes(32)
            return Result.success(inspectKeyStatus(alias))
        }

        override fun inspectKeyStatus(alias: String): KeyHardwareReport =
            KeyHardwareReport(
                initialized = keys.containsKey(alias),
                levelLabel = "Software Test Keystore",
                isStrongBoxBacked = false,
                isInsideSecureHardware = false,
                healthy = true,
                errorReason = null
            )

        override fun wrapRootKey(alias: String, vrk: ByteArray, strictBiometricBinding: Boolean): Result<WrappedKeyBlob> {
            ensureMasterKey(alias, strictBiometricBinding)
            val key = keys.getValue(alias)
            val xored = ByteArray(vrk.size) { idx -> (vrk[idx].toInt() xor key[idx % key.size].toInt()).toByte() }
            return Result.success(
                WrappedKeyBlob(
                    ivBase64 = "",
                    cipherTextBase64 = android.util.Base64.encodeToString(xored, android.util.Base64.NO_WRAP),
                    keyAlias = alias
                )
            )
        }

        override fun unwrapRootKey(blob: WrappedKeyBlob): Result<ByteArray> {
            val key = keys[blob.keyAlias] ?: return Result.failure(IllegalStateException("Missing test key"))
            val enc = android.util.Base64.decode(blob.cipherTextBase64, android.util.Base64.NO_WRAP)
            return Result.success(ByteArray(enc.size) { idx -> (enc[idx].toInt() xor key[idx % key.size].toInt()).toByte() })
        }

        override fun deleteKey(alias: String) {
            keys.remove(alias)
        }
    }

    @Test
    fun extractIncomingUris_handlesViewSendMultipleAndDeduplicatesClipData() {
        val u1 = Uri.parse("content://media/external/images/1")
        val u2 = Uri.parse("content://media/external/video/2")
        val u3 = Uri.parse("content://media/external/file/3")

        val viewIntent = Intent(Intent.ACTION_VIEW).setData(u1)
        assertEquals(listOf(u1), IncomingFileResolver.extractIncomingUris(viewIntent))

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, u1)
            clipData = ClipData.newRawUri("shared", u1)
        }
        assertEquals(listOf(u1), IncomingFileResolver.extractIncomingUris(sendIntent))

        val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(u1, u2))
            clipData = ClipData.newRawUri("more", u2).apply { addItem(ClipData.Item(u3)) }
        }
        assertEquals(listOf(u1, u2, u3), IncomingFileResolver.extractIncomingUris(multiIntent))
    }

    @Test
    fun sanitizeUntrustedFileName_and_archiveTraversalBlocked() {
        val dirty = "../../etc/passwd\u0000?.pdf"
        val clean = IncomingFileResolver.sanitizeUntrustedFileName(dirty, 0)
        assertFalse(clean.contains('/'))
        assertFalse(clean.contains(".."))
        assertFalse(clean.contains('\u0000'))
        assertTrue(clean.endsWith(".pdf"))

        assertEquals("shared_file", IncomingFileResolver.sanitizeUntrustedFileName("   /../..  ", 0))
        assertNull(ArchiveEngine.safeResolveChild(tempDir, "../../escape.txt"))
        assertNull(ArchiveEngine.safeResolveChild(tempDir, "..\\..\\escape.txt"))
        val jailedAbs = ArchiveEngine.safeResolveChild(tempDir, "/abs/path.txt")
        assertNotNull(jailedAbs)
        assertTrue(jailedAbs!!.canonicalPath.startsWith(tempDir.canonicalPath + File.separator))
    }

    @Test
    fun isBlockedInternalUri_blocksPrivateVaultAndAppFiles() {
        val vaultUri = Uri.parse("file://${context.filesDir.absolutePath}/sylde_vault/blobs/secret.senc")
        assertTrue(IncomingFileResolver.isBlockedInternalUri(context, vaultUri))

        val contentVaultUri = Uri.parse("content://${context.packageName}.fileprovider/vault/secret.senc")
        assertTrue(IncomingFileResolver.isBlockedInternalUri(context, contentVaultUri))

        val externalFileUri = Uri.fromFile(File(tempDir, "photo.jpg"))
        assertFalse(IncomingFileResolver.isBlockedInternalUri(context, externalFileUri))
    }

    @Test
    fun resolveAll_detectsMagicBytes_pairsLivePhotos_andHandlesUnreadableSafely() = runBlocking<Unit> {
        val jpegFile = File(tempDir, "IMG_1024.HEIC").apply {
            // Write valid ISO-BMFF ftyp/heic header
            writeBytes(
                byteArrayOf(0x00, 0x00, 0x00, 0x18) +
                    "ftypheic".toByteArray(Charsets.US_ASCII) +
                    byteArrayOf(0x00, 0x00, 0x00, 0x00) +
                    "mif1heic".toByteArray(Charsets.US_ASCII)
            )
        }
        val movFile = File(tempDir, "IMG_1024.MOV").apply {
            writeBytes(
                byteArrayOf(0x00, 0x00, 0x00, 0x14) +
                    "ftypqt  ".toByteArray(Charsets.US_ASCII) +
                    byteArrayOf(0x00, 0x00, 0x00, 0x00) +
                    "qt  ".toByteArray(Charsets.US_ASCII)
            )
        }
        // Disguised file: JPEG bytes named with .txt extension
        val disguisedJpg = File(tempDir, "disguised.txt").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10))
        }
        val emptyFile = File(tempDir, "empty.pdf").apply { writeBytes(ByteArray(0)) }
        val missingFile = File(tempDir, "deleted_by_sender.pdf")

        // APK archive bytes
        val apkBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write("<manifest/>".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        val apkFile = File(tempDir, "app_bundle.apk").apply { writeBytes(apkBytes) }

        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(
                Intent.EXTRA_STREAM,
                arrayListOf(
                    Uri.fromFile(jpegFile),
                    Uri.fromFile(movFile),
                    Uri.fromFile(disguisedJpg),
                    Uri.fromFile(emptyFile),
                    Uri.fromFile(missingFile),
                    Uri.fromFile(apkFile),
                    Uri.parse("https://evil.example.com/payload.pdf")
                )
            )
        }

        val resolved = IncomingFileResolver.resolveAll(context, intent)
        assertEquals(7, resolved.size)

        // 0: HEIC paired with MOV Live Photo
        assertTrue(resolved[0].isReadable)
        assertEquals("HEIC", resolved[0].detected.formatLabel)
        assertEquals(UniversalViewerKind.IMAGE, resolved[0].detected.viewerKind)
        assertEquals(Uri.fromFile(movFile), resolved[0].livePhotoVideoUri)

        // 1: MOV companion linked back to HEIC still
        assertTrue(resolved[1].isReadable)
        assertEquals("MOV", resolved[1].detected.formatLabel)
        assertEquals(UniversalViewerKind.VIDEO, resolved[1].detected.viewerKind)
        assertEquals(Uri.fromFile(jpegFile), resolved[1].livePhotoStillUri)

        // 2: Disguised JPEG detected by signature despite .txt extension
        assertEquals("JPEG", resolved[2].detected.formatLabel)
        assertEquals(UniversalViewerKind.IMAGE, resolved[2].detected.viewerKind)
        assertTrue(resolved[2].detected.extensionMismatch)

        // 3: 0-byte file flagged cleanly
        assertFalse(resolved[3].isReadable)
        assertEquals(IncomingErrorKind.EMPTY_OR_CORRUPT, resolved[3].errorKind)

        // 4: Missing provider file flagged cleanly
        assertFalse(resolved[4].isReadable)
        assertEquals(IncomingErrorKind.UNAVAILABLE_PROVIDER, resolved[4].errorKind)

        // 5: APK marked as read-only inspectable package
        assertTrue(resolved[5].isReadable)
        assertTrue(resolved[5].isApkPackage)
        assertEquals(UniversalViewerKind.ARCHIVE_BROWSEABLE, resolved[5].detected.viewerKind)

        // 6: Remote https scheme blocked
        assertFalse(resolved[6].isReadable)
        assertEquals(IncomingErrorKind.UNSUPPORTED_SCHEME, resolved[6].errorKind)
    }

    @Test
    fun lockIncomingCopyIntoVault_encryptsCopyWithoutRemovingOriginal() = runBlocking<Unit> {
        val vaultRepo = VaultRepository(context, fileSystemRepo, FakeKeystoreBridge())
        val sharedPdf = File(tempDir, "contract.pdf").apply {
            writeBytes("%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".toByteArray(Charsets.US_ASCII))
        }
        val item = fileSystemRepo.fileToItem(sharedPdf).copy(
            uri = Uri.fromFile(sharedPdf),
            source = FileSource.SAF_DOCUMENT
        )

        val result = vaultRepo.lockIncomingCopyIntoVault(item)
        assertTrue("Expected SuccessOriginalRemains but got $result", result is VaultLockResult.SuccessOriginalRemains)
        val ok = result as VaultLockResult.SuccessOriginalRemains
        assertEquals(VaultOriginalRemovalState.ORIGINAL_STILL_EXISTS, ok.entry.originalRemovalState)
        assertTrue("Original shared file must remain untouched", sharedPdf.exists())

        vaultRepo.initializeOrUnlockWithKeystore().getOrThrow()
        assertEquals(1, vaultRepo.entries.value.size)
        val decrypted = vaultRepo.decryptEntryToProtectedTempFile(ok.entry).getOrThrow()
        assertEquals(sharedPdf.readBytes().toList(), decrypted.readBytes().toList())
    }

    @Test
    fun incomingFileScreen_rendersMultiFileSwitcher_livePhotoToggle_andApkSafetyBanner() {
        val imgFile = File(tempDir, "IMG_001.HEIC")
        val movFile = File(tempDir, "IMG_001.MOV")
        val apkFile = File(tempDir, "sample.apk")

        val entry1 = IncomingResolvedEntry(
            index = 0,
            uri = Uri.fromFile(imgFile),
            item = FileItem(
                id = "1",
                name = "IMG_001.HEIC",
                uri = Uri.fromFile(imgFile),
                path = imgFile.absolutePath,
                sizeBytes = 2048L,
                lastModifiedMillis = 1L,
                mimeType = "image/heic",
                extension = "heic",
                category = FileCategory.IMAGE,
                source = FileSource.LOCAL_FILE
            ),
            detected = FileTypeDetector.detectFromBytes("IMG_001.HEIC", "image/heic", ByteArray(0)),
            livePhotoVideoUri = Uri.fromFile(movFile),
            livePhotoVideoName = "IMG_001.MOV"
        )
        val entry2 = IncomingResolvedEntry(
            index = 1,
            uri = Uri.fromFile(apkFile),
            item = FileItem(
                id = "2",
                name = "sample.apk",
                uri = Uri.fromFile(apkFile),
                path = apkFile.absolutePath,
                sizeBytes = 4096L,
                lastModifiedMillis = 1L,
                mimeType = "application/vnd.android.package-archive",
                extension = "apk",
                category = FileCategory.APK,
                source = FileSource.LOCAL_FILE
            ),
            detected = FileTypeDetector.detectFromBytes("sample.apk", "application/vnd.android.package-archive", ByteArray(0))
        )

        var uiState by mutableStateOf(
            IncomingSessionState(
                isResolving = false,
                items = listOf(entry1, entry2),
                activeIndex = 0
            )
        )

        composeTestRule.setContent {
            SlydeFixTheme {
                IncomingFileScreen(
                    state = uiState,
                    settings = AppSettings(),
                    fileSystemRepo = fileSystemRepo,
                    localQuickRoots = emptyList(),
                    snackbarHostState = SnackbarHostState(),
                    onClose = {},
                    onDismissSubPreview = {},
                    onPreviousItem = {
                        uiState = uiState.copy(activeIndex = (uiState.activeIndex - 1).coerceAtLeast(0))
                    },
                    onNextItem = {
                        uiState = uiState.copy(activeIndex = (uiState.activeIndex + 1).coerceAtMost(uiState.items.lastIndex))
                    },
                    onToggleLivePhoto = {
                        uiState = uiState.copy(livePhotoMotionActive = !uiState.livePhotoMotionActive)
                    },
                    onOpenInSylde = {},
                    onOpenSaveSheet = {},
                    onDismissSaveSheet = {},
                    onSaveToLocalFolder = {},
                    onPickSafSaveFolder = {},
                    onRequestAddToVault = {},
                    onShare = {},
                    onShowInfo = {},
                    onDismissInfo = {},
                    onOpenExternally = {},
                    onPreviewArchiveEntry = { _, _ -> },
                    onExtractArchiveToLocalDir = { _, _, _ -> },
                    onPickArchiveSafDest = { _, _ -> },
                    onDismissPasscodePrompt = {},
                    onSubmitPasscode = {},
                    onOpenRecoveryFromUnlock = {},
                    onDismissRecoveryDialog = {},
                    onSubmitRecoveryKey = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("incoming_file_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 / 2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_live_photo_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_open_in_sylde").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_save_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_vault_button").assertIsDisplayed()

        // Switch to item 2 (APK) -> read-only security banner shown, raw external open hidden
        composeTestRule.onNodeWithTag("incoming_next_button").performClick()
        composeTestRule.onNodeWithText("2 / 2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incoming_apk_safety_banner").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("incoming_external_button").fetchSemanticsNodes().size)
    }
}
