package com.example

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.storage.FileSystemRepository
import com.example.data.storage.StoragePrivacyPolicy
import com.example.data.storage.StorageVisibilitySettings
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.ui.screens.PrivateVaultScreen
import com.example.ui.screens.SwipeCleanerScreen
import com.example.ui.screens.VaultSettingsScreen
import com.example.ui.theme.SlydeFixTheme
import com.example.vault.KeyHardwareReport
import com.example.vault.KeyInvalidatedException
import com.example.vault.VaultCryptoEngine
import com.example.vault.VaultEntryMetadata
import com.example.vault.VaultKeystoreBridge
import com.example.vault.VaultLockResult
import com.example.vault.VaultOriginalRemovalState
import com.example.vault.VaultRepository
import com.example.vault.VaultRestoreDestinationKind
import com.example.vault.VaultRestoreResult
import com.example.vault.VaultAuthMethod
import com.example.vault.VaultAutoLockTimeout
import com.example.vault.VaultSecurityStatus
import com.example.vault.VaultSettings
import com.example.vault.WrappedKeyBlob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class PrivateVaultTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var fileSystemRepo: FileSystemRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        fileSystemRepo = FileSystemRepository(context)
        context.getSharedPreferences("sylde_vault_auth_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "sylde_vault").deleteRecursively()
        File(context.cacheDir, "sylde_vault_tmp").deleteRecursively()
    }

    private class FakeKeystoreBridge : VaultKeystoreBridge {
        private val keys = HashMap<String, ByteArray>()
        var simulateInvalidated = false

        override fun ensureMasterKey(alias: String, strictBiometricBinding: Boolean): Result<KeyHardwareReport> {
            if (!keys.containsKey(alias)) {
                keys[alias] = VaultCryptoEngine.generateRandomBytes(32)
            }
            return Result.success(inspectKeyStatus(alias))
        }

        override fun wrapRootKey(alias: String, vrk: ByteArray, strictBiometricBinding: Boolean): Result<WrappedKeyBlob> {
            val kek = keys.getOrPut(alias) { VaultCryptoEngine.generateRandomBytes(32) }
            val iv = VaultCryptoEngine.generateRandomBytes(12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(128, iv))
            val ct = cipher.doFinal(vrk)
            return Result.success(
                WrappedKeyBlob(
                    ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
                    cipherTextBase64 = Base64.encodeToString(ct, Base64.NO_WRAP),
                    keyAlias = alias
                )
            )
        }

        override fun unwrapRootKey(blob: WrappedKeyBlob): Result<ByteArray> {
            if (simulateInvalidated) {
                return Result.failure(KeyInvalidatedException("Biometric enrollment changed"))
            }
            val kek = keys[blob.keyAlias] ?: return Result.failure(IllegalStateException("Missing key"))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(kek, "AES"),
                GCMParameterSpec(128, Base64.decode(blob.ivBase64, Base64.NO_WRAP))
            )
            return Result.success(cipher.doFinal(Base64.decode(blob.cipherTextBase64, Base64.NO_WRAP)))
        }

        override fun inspectKeyStatus(alias: String): KeyHardwareReport {
            return KeyHardwareReport(
                initialized = keys.containsKey(alias),
                levelLabel = "Hardware TEE (Test)",
                isStrongBoxBacked = false,
                isInsideSecureHardware = true,
                healthy = !simulateInvalidated,
                errorReason = if (simulateInvalidated) "Key invalidated" else null
            )
        }

        override fun deleteKey(alias: String) {
            keys.remove(alias)
        }
    }

    @Test
    fun chunkedAesGcmEncryptsAndDecryptsMultiChunkPayloadAndRejectsTampering() {
        val tempDir = File(context.cacheDir, "crypto_test").apply { mkdirs() }
        val vrk = VaultCryptoEngine.generateRandomBytes(32)
        // ~700 KB spans 3 chunks (256 KB + 256 KB + ~188 KB)
        val payload = Random(42).nextBytes(700 * 1024 + 137)
        val encFile = File(tempDir, "multi.senc")

        val summary = VaultCryptoEngine.encryptAndVerifyStream(
            sourceStream = ByteArrayInputStream(payload),
            destEncryptedFile = encFile,
            vrk = vrk
        ).getOrThrow()

        assertEquals(payload.size.toLong(), summary.originalBytes)
        assertTrue(encFile.exists())

        val out = ByteArrayOutputStream()
        val (decBytes, decSha) = VaultCryptoEngine.decryptFileToStream(encFile, out, vrk).getOrThrow()
        assertEquals(payload.size.toLong(), decBytes)
        assertEquals(summary.sha256Hex, decSha)
        assertArrayEquals(payload, out.toByteArray())

        // Wrong key must fail
        val wrongKey = VaultCryptoEngine.generateRandomBytes(32)
        assertTrue(VaultCryptoEngine.decryptFileToStream(encFile, ByteArrayOutputStream(), wrongKey).isFailure)

        // Tampering ciphertext near the end must fail GCM tag verification
        val tampered = encFile.copyTo(File(tempDir, "tampered.senc"), overwrite = true)
        RandomAccessFile(tampered, "rw").use { raf ->
            val pos = raf.length() - 20
            raf.seek(pos)
            val b = raf.readByte()
            raf.seek(pos)
            raf.writeByte((b.toInt() xor 0xFF))
        }
        assertTrue(VaultCryptoEngine.decryptFileToStream(tampered, ByteArrayOutputStream(), vrk).isFailure)

        // Truncating must fail
        val truncated = File(tempDir, "truncated.senc")
        truncated.writeBytes(encFile.readBytes().copyOf(encFile.length().toInt() / 2))
        assertTrue(VaultCryptoEngine.decryptFileToStream(truncated, ByteArrayOutputStream(), vrk).isFailure)
        tempDir.deleteRecursively()
    }

    @Test
    fun pbkdf2PasscodeSlotAndRecoveryKeyRescueAfterKeystoreInvalidation() = runBlocking<Unit> {
        val bridge = FakeKeystoreBridge()
        val repo = VaultRepository(context, fileSystemRepo, bridge)

        // Initialize & unlock via Keystore
        assertTrue(repo.initializeOrUnlockWithKeystore().isSuccess)
        assertTrue(repo.isUnlocked.value)

        // Configure Custom PIN and Recovery Key
        assertTrue(repo.configureCustomPin("482910".toCharArray()).isSuccess)
        val recoveryCode = repo.generateAndBindRecoveryKey().getOrThrow()
        assertTrue(recoveryCode.contains("-"))

        // Lock vault
        repo.lockVault()
        assertFalse(repo.isUnlocked.value)

        // Wrong PIN rejected
        assertTrue(repo.unlockWithCustomPin("111111".toCharArray()).isFailure)
        assertFalse(repo.isUnlocked.value)

        // Correct PIN unlocks
        assertTrue(repo.unlockWithCustomPin("482910".toCharArray()).isSuccess)
        assertTrue(repo.isUnlocked.value)
        repo.lockVault()

        // Simulate Android Keystore biometric invalidation
        bridge.simulateInvalidated = true
        val ksUnlock = repo.initializeOrUnlockWithKeystore()
        assertTrue(ksUnlock.isFailure)
        assertTrue(ksUnlock.exceptionOrNull() is KeyInvalidatedException)

        // Recovery key rescues and re-binds a fresh healthy Keystore key
        bridge.simulateInvalidated = false
        assertTrue(repo.recoverWithRecoveryKey(recoveryCode).isSuccess)
        assertTrue(repo.isUnlocked.value)
    }

    @Test
    fun lockFilePreventsDuplicatesPreservesOnDeleteFailureAndRestoresWithoutOverwrite() = runBlocking<Unit> {
        val bridge = FakeKeystoreBridge()
        val repo = VaultRepository(context, fileSystemRepo, bridge)
        repo.initializeOrUnlockWithKeystore().getOrThrow()

        val sourceDir = File(context.cacheDir, "vault_sources").apply {
            deleteRecursively()
            mkdirs()
        }
        val secretContent = "Confidential SLYDE report 2026".toByteArray()
        val origFile = File(sourceDir, "secret.txt").apply { writeBytes(secretContent) }
        val item = FileItem(
            id = origFile.absolutePath,
            name = origFile.name,
            uri = Uri.fromFile(origFile),
            path = origFile.absolutePath,
            sizeBytes = origFile.length(),
            lastModifiedMillis = origFile.lastModified(),
            mimeType = "text/plain",
            extension = "txt",
            category = FileCategory.DOCUMENT,
            source = FileSource.LOCAL_FILE
        )

        val lockRes = repo.lockFileIntoVault(item)
        assertTrue(lockRes is VaultLockResult.SuccessVerified)
        val entry = (lockRes as VaultLockResult.SuccessVerified).entry
        assertFalse("Original file should be deleted after verified encryption", origFile.exists())
        assertEquals(1, repo.entries.value.size)

        // Duplicate prevention on identical content
        val dupFile = File(sourceDir, "secret_copy.txt").apply { writeBytes(secretContent) }
        val dupItem = item.copy(id = dupFile.absolutePath, name = dupFile.name, uri = Uri.fromFile(dupFile), path = dupFile.absolutePath)
        val dupRes = repo.lockFileIntoVault(dupItem)
        assertTrue(dupRes is VaultLockResult.DuplicateAlreadyInVault)
        assertTrue("Duplicate source should remain untouched", dupFile.exists())

        // Restore Copy when same filename already exists -> must NOT overwrite
        val collision = File(sourceDir, "secret.txt").apply { writeText("Existing unrelated file") }
        val restoreCopy = repo.restoreVaultEntry(
            entry = entry,
            destinationKind = VaultRestoreDestinationKind.ORIGINAL_FOLDER,
            moveOut = false
        )
        assertTrue(restoreCopy is VaultRestoreResult.Success)
        assertEquals("Existing unrelated file", collision.readText())
        val restoredCopyFile = File(sourceDir, "secret (1).txt")
        assertTrue(restoredCopyFile.exists())
        assertArrayEquals(secretContent, restoredCopyFile.readBytes())
        assertEquals("Vault copy must remain after Restore Copy", 1, repo.entries.value.size)

        // Decrypt to temp & lockVault wipes temp and clears state
        val tempPreview = repo.decryptEntryToProtectedTempFile(entry).getOrThrow()
        assertTrue(tempPreview.exists())
        repo.lockVault()
        assertFalse(repo.isUnlocked.value)
        assertTrue(repo.entries.value.isEmpty())
        assertFalse("Temp decrypted preview must be wiped on lock", tempPreview.exists())

        // Unlock again and Move Out
        repo.initializeOrUnlockWithKeystore().getOrThrow()
        val entryReloaded = repo.entries.value.first()
        val destDir = File(sourceDir, "moved_out").apply { mkdirs() }
        val moveRes = repo.restoreVaultEntry(
            entry = entryReloaded,
            destinationKind = VaultRestoreDestinationKind.LOCAL_FOLDER,
            customLocalDir = destDir,
            moveOut = true
        )
        assertTrue(moveRes is VaultRestoreResult.Success)
        assertTrue((moveRes as VaultRestoreResult.Success).movedOut)
        assertTrue(repo.entries.value.isEmpty())
        assertArrayEquals(secretContent, File(destDir, "secret.txt").readBytes())

        // Privacy policy hides sylde_vault and sylde_vault_tmp even when showProtectedLocations=true
        val vaultItem = FileItem(
            id = "v1",
            name = "blob.senc",
            uri = Uri.parse("file://${context.filesDir.absolutePath}/sylde_vault/blobs/blob.senc"),
            path = "${context.filesDir.absolutePath}/sylde_vault/blobs/blob.senc",
            sizeBytes = 100L,
            lastModifiedMillis = 1L,
            mimeType = "application/octet-stream",
            extension = "senc",
            category = FileCategory.OTHER,
            source = FileSource.LOCAL_FILE
        )
        assertFalse(
            StoragePrivacyPolicy.shouldExposeInBrowsing(
                vaultItem,
                StorageVisibilitySettings(showProtectedLocations = true, hideAppPrivateDirs = false)
            )
        )
        sourceDir.deleteRecursively()
    }

    @Test
    fun swipeCleanerShowsLockButtonAcrossAllFileTypes() {
        val sampleDoc = FileItem(
            id = "doc_1",
            name = "tax_2026.pdf",
            uri = Uri.parse("content://media/external/file/99"),
            path = null,
            sizeBytes = 420_000L,
            lastModifiedMillis = 1_700_000_000_000L,
            mimeType = "application/pdf",
            extension = "pdf",
            category = FileCategory.DOCUMENT,
            source = FileSource.MEDIA_STORE_FILE
        )
        var lockedItem: FileItem? = null

        composeTestRule.setContent {
            SlydeFixTheme {
                SwipeCleanerScreen(
                    queue = listOf(sampleDoc),
                    activeFilter = com.example.model.SwipeFilterCategory.ALL,
                    keptCount = 0,
                    pendingDeleteCount = 0,
                    pendingDeleteBytes = 0L,
                    canUndo = false,
                    fileSystemRepo = fileSystemRepo,
                    onBack = {},
                    onFilterChange = {},
                    onSwipeKeep = {},
                    onSwipeDelete = {},
                    onUndo = {},
                    onResetSession = {},
                    onOpenBin = {},
                    onOpenFullPreview = {},
                    onShowInfo = {},
                    onLockToVault = { lockedItem = it }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("swipe_lock_button").assertIsDisplayed().performClick()
        assertEquals("doc_1", lockedItem?.id)
    }

    @Test
    fun privateVaultScreenHidesEntriesWhileLockedAndDisplaysWhenUnlocked() {
        val entry = VaultEntryMetadata(
            id = "e1",
            blobFileName = "e1.senc",
            originalName = "secret_passport_scan.jpg",
            originalPath = "/storage/emulated/0/Pictures/secret_passport_scan.jpg",
            originalUriString = "content://media/1",
            originalParentTreeUri = null,
            mimeType = "image/jpeg",
            extension = "jpg",
            categoryName = FileCategory.IMAGE.name,
            sizeBytes = 2048L,
            width = 100,
            height = 100,
            durationMillis = 0L,
            originalLastModifiedMillis = 1_700_000_000_000L,
            lockedAtMillis = 1_700_000_000_000L,
            sha256Hex = "abcd",
            originalRemovalState = VaultOriginalRemovalState.ORIGINAL_STILL_EXISTS
        )

        var unlocked = false
        composeTestRule.setContent {
            SlydeFixTheme {
                PrivateVaultScreen(
                    isUnlocked = false,
                    settings = VaultSettings(),
                    entries = listOf(entry),
                    securityStatus = VaultSecurityStatus(),
                    onBack = {},
                    onUnlockVault = { unlocked = true },
                    onUnlockWithRecoveryKey = {},
                    onLockVaultNow = {},
                    onOpenVaultSettings = {},
                    onOpenEntry = {},
                    onRequestRestore = {},
                    onRemoveOriginalCopy = {},
                    onDeleteEntriesPermanently = {},
                    loadThumbnailBytes = { null }
                )
            }
        }
        composeTestRule.waitForIdle()
        // Locked screen must NEVER leak secret filename
        assertEquals(0, composeTestRule.onAllNodesWithText("secret_passport_scan.jpg").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("vault_unlock_button").assertIsDisplayed().performClick()
        assertTrue(unlocked)
    }

    @Test
    fun vaultSettingsScreenShowsStrictBindingWarningBeforeEnabling() {
        var strictEnabled = false
        composeTestRule.setContent {
            SlydeFixTheme {
                VaultSettingsScreen(
                    settings = VaultSettings(recoveryKeyConfigured = false),
                    securityStatus = VaultSecurityStatus(keyHardwareLevel = "Hardware TEE Keystore", isInsideSecureHardware = true),
                    onBack = {},
                    onVaultEnabledChange = {},
                    onPreferredAuthMethodChange = {},
                    onConfigureCustomPin = {},
                    onConfigureCustomPassword = {},
                    onRequireAuthEveryTimeChange = {},
                    onAutoLockTimeoutChange = {},
                    onLockOnBackgroundChange = {},
                    onHideFromRecentsChange = {},
                    onStrictBiometricBindingChange = { strictEnabled = it },
                    onGenerateRecoveryKey = {},
                    onClearTempDecryptedFiles = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vault_settings_list")
            .performScrollToNode(hasTestTag("vault_strict_binding_switch"))
        composeTestRule.onNodeWithTag("vault_strict_binding_switch").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Tie Vault strictly to biometrics?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("vault_confirm_strict_binding").performClick()
        assertTrue(strictEnabled)
    }

    @Test
    fun lockedVaultScreenHasNoSettingsButtonAndUnlockedVaultExposesSettings() {
        var settingsOpened = false
        composeTestRule.setContent {
            SlydeFixTheme {
                PrivateVaultScreen(
                    isUnlocked = false,
                    settings = VaultSettings(preferredAuthMethod = VaultAuthMethod.CUSTOM_PIN, customPinConfigured = true),
                    entries = emptyList(),
                    securityStatus = VaultSecurityStatus(),
                    onBack = {},
                    onUnlockVault = {},
                    onUnlockWithRecoveryKey = {},
                    onLockVaultNow = {},
                    onOpenVaultSettings = { settingsOpened = true },
                    onOpenEntry = {},
                    onRequestRestore = {},
                    onRemoveOriginalCopy = {},
                    onDeleteEntriesPermanently = {},
                    loadThumbnailBytes = { null }
                )
            }
        }
        composeTestRule.waitForIdle()
        // Locked screen must have NO settings button and must NOT expose auth method configuration
        assertEquals(0, composeTestRule.onAllNodesWithTag("vault_open_settings_button").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("Method: Custom Vault PIN").fetchSemanticsNodes().size)
        assertFalse(settingsOpened)
    }

    @Test
    fun unlockedVaultScreenShowsSettingsButtonAndInvokesCallback() {
        var settingsOpened = false
        composeTestRule.setContent {
            SlydeFixTheme {
                PrivateVaultScreen(
                    isUnlocked = true,
                    settings = VaultSettings(),
                    entries = emptyList(),
                    securityStatus = VaultSecurityStatus(),
                    onBack = {},
                    onUnlockVault = {},
                    onUnlockWithRecoveryKey = {},
                    onLockVaultNow = {},
                    onOpenVaultSettings = { settingsOpened = true },
                    onOpenEntry = {},
                    onRequestRestore = {},
                    onRemoveOriginalCopy = {},
                    onDeleteEntriesPermanently = {},
                    loadThumbnailBytes = { null }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vault_open_settings_button").assertIsDisplayed().performClick()
        assertTrue(settingsOpened)
    }

    @Test
    fun vaultSettingsScreenBlocksRenderingAndRedirectsWhenLocked() {
        var unauthorizedCalled = false
        composeTestRule.setContent {
            SlydeFixTheme {
                VaultSettingsScreen(
                    settings = VaultSettings(),
                    securityStatus = VaultSecurityStatus(),
                    isUnlocked = false,
                    onUnauthorized = { unauthorizedCalled = true },
                    onBack = {},
                    onVaultEnabledChange = {},
                    onPreferredAuthMethodChange = {},
                    onConfigureCustomPin = {},
                    onConfigureCustomPassword = {},
                    onRequireAuthEveryTimeChange = {},
                    onAutoLockTimeoutChange = {},
                    onLockOnBackgroundChange = {},
                    onHideFromRecentsChange = {},
                    onStrictBiometricBindingChange = {},
                    onGenerateRecoveryKey = {},
                    onClearTempDecryptedFiles = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        assertTrue(unauthorizedCalled)
        composeTestRule.onNodeWithTag("vault_settings_blocked").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("vault_enabled_switch").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("vault_set_pin_button").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("vault_reset_security_button").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("vault_delete_all_button").fetchSemanticsNodes().size)
    }

    @Test
    fun lockedRepositoryRejectsAllConfigurationAndDestructiveOperations() = runBlocking<Unit> {
        val bridge = FakeKeystoreBridge()
        val repo = VaultRepository(context, fileSystemRepo, bridge)

        // Vault starts locked; every security-sensitive call must fail with SecurityException
        assertFalse(repo.isUnlocked.value)
        assertTrue(repo.configureCustomPin("123456".toCharArray()).exceptionOrNull() is SecurityException)
        assertTrue(repo.configureCustomPassword("secret123".toCharArray()).exceptionOrNull() is SecurityException)
        assertTrue(repo.generateAndBindRecoveryKey().exceptionOrNull() is SecurityException)
        assertTrue(repo.setStrictKeystoreBiometricBinding(true).exceptionOrNull() is SecurityException)
        assertTrue(repo.setVaultEnabledAuthorized(false).exceptionOrNull() is SecurityException)
        assertTrue(repo.setPreferredAuthMethodAuthorized(VaultAuthMethod.CUSTOM_PIN).exceptionOrNull() is SecurityException)
        assertTrue(repo.setRequireAuthEveryTimeAuthorized(false).exceptionOrNull() is SecurityException)
        assertTrue(repo.setAutoLockTimeoutAuthorized(VaultAutoLockTimeout.MINUTES_5).exceptionOrNull() is SecurityException)
        assertTrue(repo.setLockOnBackgroundAuthorized(false).exceptionOrNull() is SecurityException)
        assertTrue(repo.setHideFromRecentsAuthorized(false).exceptionOrNull() is SecurityException)
        assertTrue(repo.resetSecurityConfiguration().exceptionOrNull() is SecurityException)
        assertTrue(repo.permanentlyDeleteAllEntries().exceptionOrNull() is SecurityException)

        // Unlock, store a file + custom PIN, lock, verify wrong PIN fails, then unlock and test reset + delete-all
        repo.initializeOrUnlockWithKeystore().getOrThrow()
        assertTrue(repo.configureCustomPin("987654".toCharArray()).isSuccess)
        val sourceFile = File(context.cacheDir, "vault_auth_test.txt").apply { writeText("top secret") }
        val item = FileItem(
            id = sourceFile.absolutePath,
            name = sourceFile.name,
            uri = Uri.fromFile(sourceFile),
            path = sourceFile.absolutePath,
            sizeBytes = sourceFile.length(),
            lastModifiedMillis = sourceFile.lastModified(),
            mimeType = "text/plain",
            extension = "txt",
            category = FileCategory.DOCUMENT,
            source = FileSource.LOCAL_FILE
        )
        assertTrue(repo.lockFileIntoVault(item) is VaultLockResult.SuccessVerified)
        assertEquals(1, repo.entries.value.size)

        repo.lockVault()
        assertFalse(repo.isUnlocked.value)
        assertTrue(repo.unlockWithCustomPin("000000".toCharArray()).isFailure)
        assertFalse(repo.isUnlocked.value)

        // Unlock with correct PIN -> resetSecurityConfiguration clears custom PIN while preserving encrypted file
        assertTrue(repo.unlockWithCustomPin("987654".toCharArray()).isSuccess)
        assertTrue(repo.resetSecurityConfiguration().isSuccess)
        assertFalse(repo.settings.value.customPinConfigured)
        assertEquals(VaultAuthMethod.DEVICE_DEFAULT, repo.settings.value.preferredAuthMethod)
        assertEquals(1, repo.entries.value.size)

        // Delete all destroys encrypted file and clears index
        val deleted = repo.permanentlyDeleteAllEntries().getOrThrow()
        assertEquals(1, deleted)
        assertTrue(repo.entries.value.isEmpty())
    }
}
