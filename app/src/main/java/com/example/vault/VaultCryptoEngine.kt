package com.example.vault

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.security.keystore.UserNotAuthenticatedException
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class WrappedKeyBlob(
    val ivBase64: String,
    val cipherTextBase64: String,
    val keyAlias: String
)

data class DerivedPasscodeSlot(
    val authSaltBase64: String,
    val authVerifierBase64: String,
    val wrapSaltBase64: String,
    val wrapIvBase64: String,
    val wrappedVrkBase64: String,
    val iterations: Int
)

data class EncryptionVerificationSummary(
    val originalBytes: Long,
    val encryptedBytes: Long,
    val sha256Hex: String
)

class KeyInvalidatedException(message: String, cause: Throwable? = null) : Exception(message, cause)
class KeyAuthRequiredException(message: String, cause: Throwable? = null) : Exception(message, cause)

interface VaultKeystoreBridge {
    fun ensureMasterKey(alias: String, strictBiometricBinding: Boolean): Result<KeyHardwareReport>
    fun wrapRootKey(alias: String, vrk: ByteArray, strictBiometricBinding: Boolean): Result<WrappedKeyBlob>
    fun unwrapRootKey(blob: WrappedKeyBlob): Result<ByteArray>
    fun inspectKeyStatus(alias: String): KeyHardwareReport
    fun deleteKey(alias: String)
}

/**
 * Production Android Keystore bridge backed by hardware TEE / StrongBox when available.
 */
class AndroidKeystoreBridge : VaultKeystoreBridge {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private val WRAP_AAD = "SYLDE_VRK_KEYSTORE_V1".toByteArray(Charsets.UTF_8)
    }

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    override fun ensureMasterKey(alias: String, strictBiometricBinding: Boolean): Result<KeyHardwareReport> = runCatching {
        val ks = loadKeyStore()
        if (!ks.containsAlias(alias)) {
            generateKey(alias, strictBiometricBinding)
        }
        inspectKeyStatus(alias)
    }

    private fun generateKey(alias: String, strictBiometricBinding: Boolean) {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val tryStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        if (tryStrongBox) {
            try {
                keyGenerator.init(buildKeyGenSpec(alias, strictBiometricBinding, useStrongBox = true))
                keyGenerator.generateKey()
                return
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && e !is StrongBoxUnavailableException &&
                    e.cause !is StrongBoxUnavailableException
                ) {
                    // Some OEMs throw ProviderException for StrongBox; fall back to TEE only if key wasn't generated
                }
            }
        }
        keyGenerator.init(buildKeyGenSpec(alias, strictBiometricBinding, useStrongBox = false))
        keyGenerator.generateKey()
    }

    private fun buildKeyGenSpec(
        alias: String,
        strictBiometricBinding: Boolean,
        useStrongBox: Boolean
    ): KeyGenParameterSpec {
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && useStrongBox) {
            builder.setIsStrongBoxBacked(true)
        }

        if (strictBiometricBinding) {
            builder.setUserAuthenticationRequired(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                builder.setInvalidatedByBiometricEnrollment(true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(15, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(15)
            }
        }
        return builder.build()
    }

    override fun wrapRootKey(
        alias: String,
        vrk: ByteArray,
        strictBiometricBinding: Boolean
    ): Result<WrappedKeyBlob> {
        return try {
            ensureMasterKey(alias, strictBiometricBinding).getOrThrow()
            val ks = loadKeyStore()
            val secretKey = ks.getKey(alias, null) as? SecretKey
                ?: return Result.failure(IllegalStateException("Master key unavailable in AndroidKeyStore"))
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            cipher.updateAAD(WRAP_AAD)
            val encrypted = cipher.doFinal(vrk)
            val iv = cipher.iv
            Result.success(
                WrappedKeyBlob(
                    ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
                    cipherTextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
                    keyAlias = alias
                )
            )
        } catch (e: KeyPermanentlyInvalidatedException) {
            Result.failure(KeyInvalidatedException("Biometric credentials changed. Keystore key was invalidated.", e))
        } catch (e: UserNotAuthenticatedException) {
            Result.failure(KeyAuthRequiredException("Biometric authentication required to access Keystore key.", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun unwrapRootKey(blob: WrappedKeyBlob): Result<ByteArray> {
        return try {
            val ks = loadKeyStore()
            val secretKey = ks.getKey(blob.keyAlias, null) as? SecretKey
                ?: return Result.failure(IllegalStateException("Vault key missing from AndroidKeyStore"))
            val iv = Base64.decode(blob.ivBase64, Base64.NO_WRAP)
            val ct = Base64.decode(blob.cipherTextBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(WRAP_AAD)
            val plain = cipher.doFinal(ct)
            Result.success(plain)
        } catch (e: KeyPermanentlyInvalidatedException) {
            Result.failure(KeyInvalidatedException("Enrolled biometrics changed; Android Keystore invalidated this key.", e))
        } catch (e: UserNotAuthenticatedException) {
            Result.failure(KeyAuthRequiredException("Device authentication is required before unlocking.", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun inspectKeyStatus(alias: String): KeyHardwareReport {
        return try {
            val ks = loadKeyStore()
            if (!ks.containsAlias(alias)) {
                return KeyHardwareReport(
                    initialized = false,
                    levelLabel = "Not Initialized",
                    isStrongBoxBacked = false,
                    isInsideSecureHardware = false,
                    healthy = true
                )
            }
            val secretKey = ks.getKey(alias, null) as? SecretKey
                ?: return KeyHardwareReport(
                    initialized = false,
                    levelLabel = "Missing Key",
                    isStrongBoxBacked = false,
                    isInsideSecureHardware = false,
                    healthy = false,
                    errorReason = "Keystore entry missing"
                )
            val factory = SecretKeyFactory.getInstance(secretKey.algorithm, ANDROID_KEYSTORE)
            val info = factory.getKeySpec(secretKey, KeyInfo::class.java) as KeyInfo
            val strongBox = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
            } else false
            @Suppress("DEPRECATION")
            val insideHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                    info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
            } else {
                info.isInsideSecureHardware
            }
            val label = when {
                strongBox -> "StrongBox Hardware"
                insideHardware -> "Hardware TEE Keystore"
                else -> "Software Keystore"
            }
            // Probe cipher init to detect biometric invalidation early if un-authenticated doesn't fail permanently
            var healthy = true
            var invalidMsg: String? = null
            try {
                val c = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                c.init(Cipher.ENCRYPT_MODE, secretKey)
            } catch (e: KeyPermanentlyInvalidatedException) {
                healthy = false
                invalidMsg = "Biometric enrollment changed; key invalidated."
            } catch (_: UserNotAuthenticatedException) {
                healthy = true
            } catch (e: Exception) {
                healthy = false
                invalidMsg = e.message
            }
            KeyHardwareReport(
                initialized = true,
                levelLabel = label,
                isStrongBoxBacked = strongBox,
                isInsideSecureHardware = insideHardware,
                healthy = healthy,
                errorReason = invalidMsg
            )
        } catch (e: Exception) {
            KeyHardwareReport(
                initialized = false,
                levelLabel = "Keystore Error",
                isStrongBoxBacked = false,
                isInsideSecureHardware = false,
                healthy = false,
                errorReason = e.message
            )
        }
    }

    override fun deleteKey(alias: String) {
        runCatching {
            val ks = loadKeyStore()
            if (ks.containsAlias(alias)) ks.deleteEntry(alias)
        }
    }
}

/**
 * Real AES-256-GCM streaming file encryption + PBKDF2WithHmacSHA256 credential derivation.
 *
 * Binary file layout (SYLDEV1):
 * - 8 bytes  : Magic ("SYLDEV1\0")
 * - 1 byte   : Format version (1)
 * - 4 bytes  : Chunk size in bytes (256 KB)
 * - 8 bytes  : Base nonce (combined with 4-byte chunk index -> 12-byte unique GCM IV per chunk)
 * - 12 bytes : DEK wrap IV
 * - 4 bytes  : Wrapped DEK length (48 bytes: 32-byte key + 16-byte GCM tag)
 * - N bytes  : Wrapped DEK ciphertext
 * - Repeated chunks:
 *     - 4 bytes : Encrypted chunk length (ciphertext + 16-byte GCM tag)
 *     - 1 byte  : isFinal (1 if last chunk, 0 otherwise)
 *     - M bytes : Encrypted chunk payload
 */
object VaultCryptoEngine {

    private val MAGIC = byteArrayOf('S'.code.toByte(), 'Y'.code.toByte(), 'L'.code.toByte(), 'D'.code.toByte(), 'E'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte(), 0)
    private const val FORMAT_VERSION: Byte = 1
    const val CHUNK_SIZE_BYTES = 256 * 1024 // 256 KB constant memory footprint for multi-GB videos
    private const val KEY_BYTES = 32
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val BASE_NONCE_BYTES = 8
    private const val AES_GCM = "AES/GCM/NoPadding"
    private const val PBKDF2_ITERATIONS = 120_000
    private val DEK_WRAP_AAD = "SYLDE_FILE_DEK_V1".toByteArray(Charsets.UTF_8)
    private val META_AAD = "SYLDE_META_INDEX_V1".toByteArray(Charsets.UTF_8)
    private val AUTH_DOMAIN = "SYLDE_AUTH_VERIFY_V1".toByteArray(Charsets.UTF_8)
    private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private val secureRandom = SecureRandom()

    fun generateRandomBytes(length: Int): ByteArray = ByteArray(length).also { secureRandom.nextBytes(it) }

    fun generateRecoveryKeyCode(): String {
        val raw = generateRandomBytes(32)
        val chars = CharArray(32) { idx ->
            RECOVERY_ALPHABET[(raw[idx].toInt() and 0xFF) % RECOVERY_ALPHABET.length]
        }
        Arrays.fill(raw, 0)
        return chars.concatToString().chunked(4).joinToString("-")
    }

    fun normalizeRecoveryCode(input: String): CharArray {
        return input.uppercase().filter { it.isLetterOrDigit() }.toCharArray()
    }

    fun createPasscodeSlot(secret: CharArray, vrk: ByteArray): DerivedPasscodeSlot {
        val authSalt = generateRandomBytes(16)
        val wrapSalt = generateRandomBytes(16)
        val authDk = pbkdf2(secret, authSalt, PBKDF2_ITERATIONS)
        val wrapDk = pbkdf2(secret, wrapSalt, PBKDF2_ITERATIONS)
        try {
            val verifier = computeAuthVerifier(authDk)
            val wrapIv = generateRandomBytes(GCM_IV_BYTES)
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrapDk, "AES"), GCMParameterSpec(GCM_TAG_BITS, wrapIv))
            cipher.updateAAD(AUTH_DOMAIN)
            val wrappedVrk = cipher.doFinal(vrk)
            return DerivedPasscodeSlot(
                authSaltBase64 = Base64.encodeToString(authSalt, Base64.NO_WRAP),
                authVerifierBase64 = Base64.encodeToString(verifier, Base64.NO_WRAP),
                wrapSaltBase64 = Base64.encodeToString(wrapSalt, Base64.NO_WRAP),
                wrapIvBase64 = Base64.encodeToString(wrapIv, Base64.NO_WRAP),
                wrappedVrkBase64 = Base64.encodeToString(wrappedVrk, Base64.NO_WRAP),
                iterations = PBKDF2_ITERATIONS
            )
        } finally {
            Arrays.fill(authDk, 0)
            Arrays.fill(wrapDk, 0)
        }
    }

    fun verifyPasscode(secret: CharArray, slot: DerivedPasscodeSlot): Boolean {
        val authSalt = Base64.decode(slot.authSaltBase64, Base64.NO_WRAP)
        val expectedVerifier = Base64.decode(slot.authVerifierBase64, Base64.NO_WRAP)
        val authDk = pbkdf2(secret, authSalt, slot.iterations)
        return try {
            val actualVerifier = computeAuthVerifier(authDk)
            MessageDigest.isEqual(actualVerifier, expectedVerifier)
        } finally {
            Arrays.fill(authDk, 0)
        }
    }

    fun unwrapVrkWithPasscode(secret: CharArray, slot: DerivedPasscodeSlot): Result<ByteArray> {
        if (!verifyPasscode(secret, slot)) {
            return Result.failure(SecurityException("Incorrect vault passcode or recovery key."))
        }
        val wrapSalt = Base64.decode(slot.wrapSaltBase64, Base64.NO_WRAP)
        val wrapIv = Base64.decode(slot.wrapIvBase64, Base64.NO_WRAP)
        val wrapped = Base64.decode(slot.wrappedVrkBase64, Base64.NO_WRAP)
        val wrapDk = pbkdf2(secret, wrapSalt, slot.iterations)
        return try {
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(wrapDk, "AES"), GCMParameterSpec(GCM_TAG_BITS, wrapIv))
            cipher.updateAAD(AUTH_DOMAIN)
            Result.success(cipher.doFinal(wrapped))
        } catch (e: AEADBadTagException) {
            Result.failure(SecurityException("Passcode key unwrap failed authentication check.", e))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            Arrays.fill(wrapDk, 0)
        }
    }

    private fun computeAuthVerifier(authDk: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(AUTH_DOMAIN)
        md.update(authDk)
        return md.digest()
    }

    private fun pbkdf2(secret: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(secret, salt, iterations, KEY_BYTES * 8)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun encryptMetadataBytes(plainJsonBytes: ByteArray, vrk: ByteArray): ByteArray {
        val iv = generateRandomBytes(GCM_IV_BYTES)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(vrk, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(META_AAD)
        val ct = cipher.doFinal(plainJsonBytes)
        val baos = ByteArrayOutputStream(MAGIC.size + 1 + GCM_IV_BYTES + ct.size)
        baos.write(MAGIC)
        baos.write(FORMAT_VERSION.toInt())
        baos.write(iv)
        baos.write(ct)
        return baos.toByteArray()
    }

    fun decryptMetadataBytes(encryptedBytes: ByteArray, vrk: ByteArray): Result<ByteArray> {
        return try {
            val minLen = MAGIC.size + 1 + GCM_IV_BYTES + 16
            if (encryptedBytes.size < minLen) {
                return Result.failure(IllegalStateException("Corrupted vault index"))
            }
            val headerMagic = encryptedBytes.copyOfRange(0, MAGIC.size)
            if (!MessageDigest.isEqual(headerMagic, MAGIC)) {
                return Result.failure(IllegalStateException("Invalid vault index signature"))
            }
            val version = encryptedBytes[MAGIC.size]
            if (version != FORMAT_VERSION) {
                return Result.failure(IllegalStateException("Unsupported vault index version $version"))
            }
            val ivStart = MAGIC.size + 1
            val iv = encryptedBytes.copyOfRange(ivStart, ivStart + GCM_IV_BYTES)
            val ct = encryptedBytes.copyOfRange(ivStart + GCM_IV_BYTES, encryptedBytes.size)
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(vrk, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(META_AAD)
            Result.success(cipher.doFinal(ct))
        } catch (e: AEADBadTagException) {
            Result.failure(SecurityException("Vault index failed authentication check (wrong key or tampered file).", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Streaming chunked AES-256-GCM encryption:
     * 1. Generates fresh 256-bit DEK per file.
     * 2. Wraps DEK with Vault Root Key (VRK).
     * 3. Streams 256 KB chunks encrypting each with a unique IV & authenticated chunk header AAD.
     * 4. Computes plaintext SHA-256 on the fly.
     * 5. Immediately stream-decrypt-verifies [destEncryptedFile] in memory without writing plaintext to disk.
     */
    fun encryptAndVerifyStream(
        sourceStream: InputStream,
        destEncryptedFile: File,
        vrk: ByteArray
    ): Result<EncryptionVerificationSummary> {
        val dek = generateRandomBytes(KEY_BYTES)
        val baseNonce = generateRandomBytes(BASE_NONCE_BYTES)
        val wrapIv = generateRandomBytes(GCM_IV_BYTES)
        val digest = MessageDigest.getInstance("SHA-256")
        var totalPlainBytes = 0L

        return try {
            val wrapCipher = Cipher.getInstance(AES_GCM)
            wrapCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(vrk, "AES"), GCMParameterSpec(GCM_TAG_BITS, wrapIv))
            wrapCipher.updateAAD(DEK_WRAP_AAD)
            val wrappedDek = wrapCipher.doFinal(dek)

            val dekKeySpec = SecretKeySpec(dek, "AES")
            val chunkCipher = Cipher.getInstance(AES_GCM)
            val readBuffer = ByteArray(CHUNK_SIZE_BYTES)

            DataOutputStream(FileOutputStream(destEncryptedFile).buffered(64 * 1024)).use { out ->
                out.write(MAGIC)
                out.writeByte(FORMAT_VERSION.toInt())
                out.writeInt(CHUNK_SIZE_BYTES)
                out.write(baseNonce)
                out.write(wrapIv)
                out.writeInt(wrappedDek.size)
                out.write(wrappedDek)

                var chunkIndex = 0
                var pendingLen = readFullyChunk(sourceStream, readBuffer)
                if (pendingLen == 0) {
                    // Empty file still gets 1 authenticated final chunk so truncation is detectable
                    val chunkIv = buildChunkIv(baseNonce, 0)
                    val aad = buildChunkAad(0, isFinal = true)
                    chunkCipher.init(Cipher.ENCRYPT_MODE, dekKeySpec, GCMParameterSpec(GCM_TAG_BITS, chunkIv))
                    chunkCipher.updateAAD(aad)
                    val encryptedChunk = chunkCipher.doFinal(ByteArray(0))
                    out.writeInt(encryptedChunk.size)
                    out.writeByte(1)
                    out.write(encryptedChunk)
                } else {
                    while (pendingLen > 0) {
                        digest.update(readBuffer, 0, pendingLen)
                        totalPlainBytes += pendingLen

                        val currentChunkBytes = readBuffer.copyOf(pendingLen)
                        val nextLen = readFullyChunk(sourceStream, readBuffer)
                        val isFinal = nextLen == 0

                        val chunkIv = buildChunkIv(baseNonce, chunkIndex)
                        val aad = buildChunkAad(chunkIndex, isFinal)
                        chunkCipher.init(Cipher.ENCRYPT_MODE, dekKeySpec, GCMParameterSpec(GCM_TAG_BITS, chunkIv))
                        chunkCipher.updateAAD(aad)
                        val encryptedChunk = chunkCipher.doFinal(currentChunkBytes)
                        Arrays.fill(currentChunkBytes, 0)

                        out.writeInt(encryptedChunk.size)
                        out.writeByte(if (isFinal) 1 else 0)
                        out.write(encryptedChunk)

                        chunkIndex++
                        pendingLen = nextLen
                    }
                }
                out.flush()
            }

            val expectedSha = digest.digest()
            val expectedHex = expectedSha.joinToString("") { "%02x".format(it) }

            // Mandatory decryption integrity verification (streamed in memory, zero plaintext written to disk)
            val verifyResult = verifyEncryptedFileIntegrity(
                encryptedFile = destEncryptedFile,
                vrk = vrk,
                expectedBytes = totalPlainBytes,
                expectedSha256Hex = expectedHex
            )
            if (verifyResult.isFailure) {
                destEncryptedFile.delete()
                return Result.failure(
                    verifyResult.exceptionOrNull()
                        ?: IllegalStateException("Decryption verification failed")
                )
            }

            Result.success(
                EncryptionVerificationSummary(
                    originalBytes = totalPlainBytes,
                    encryptedBytes = destEncryptedFile.length(),
                    sha256Hex = expectedHex
                )
            )
        } catch (e: Exception) {
            destEncryptedFile.delete()
            Result.failure(e)
        } finally {
            Arrays.fill(dek, 0)
        }
    }

    fun verifyEncryptedFileIntegrity(
        encryptedFile: File,
        vrk: ByteArray,
        expectedBytes: Long? = null,
        expectedSha256Hex: String? = null
    ): Result<String> {
        val nullSink = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }
        return decryptFileToStream(encryptedFile, nullSink, vrk).mapCatching { (bytes, shaHex) ->
            if (expectedBytes != null && bytes != expectedBytes) {
                throw IllegalStateException("Byte count mismatch during verification ($bytes != $expectedBytes)")
            }
            if (expectedSha256Hex != null && !shaHex.equals(expectedSha256Hex, ignoreCase = true)) {
                throw IllegalStateException("SHA-256 checksum mismatch after decryption verification")
            }
            shaHex
        }
    }

    /**
     * Streaming chunked AES-256-GCM decryption.
     * Verifies DEK GCM tag AND every single chunk GCM tag + final-chunk marker.
     * Returns Pair(totalDecryptedBytes, sha256Hex).
     */
    fun decryptFileToStream(
        encryptedFile: File,
        outputStream: OutputStream,
        vrk: ByteArray
    ): Result<Pair<Long, String>> {
        if (!encryptedFile.exists() || !encryptedFile.isFile) {
            return Result.failure(IllegalStateException("Encrypted vault file is missing"))
        }
        val dek = ByteArray(KEY_BYTES)
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L

            DataInputStream(FileInputStream(encryptedFile).buffered(64 * 1024)).use { input ->
                val magicBuf = ByteArray(MAGIC.size)
                input.readFully(magicBuf)
                if (!MessageDigest.isEqual(magicBuf, MAGIC)) {
                    return Result.failure(IllegalStateException("Not a valid SLYDE encrypted vault file"))
                }
                val version = input.readByte()
                if (version != FORMAT_VERSION) {
                    return Result.failure(IllegalStateException("Unsupported encrypted file version $version"))
                }
                val chunkSize = input.readInt()
                if (chunkSize <= 0 || chunkSize > 8 * 1024 * 1024) {
                    return Result.failure(IllegalStateException("Invalid chunk size in encrypted header"))
                }
                val baseNonce = ByteArray(BASE_NONCE_BYTES)
                input.readFully(baseNonce)
                val wrapIv = ByteArray(GCM_IV_BYTES)
                input.readFully(wrapIv)
                val wrappedDekLen = input.readInt()
                if (wrappedDekLen !in 32..128) {
                    return Result.failure(IllegalStateException("Invalid wrapped key length"))
                }
                val wrappedDek = ByteArray(wrappedDekLen)
                input.readFully(wrappedDek)

                val unwrapCipher = Cipher.getInstance(AES_GCM)
                unwrapCipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(vrk, "AES"), GCMParameterSpec(GCM_TAG_BITS, wrapIv))
                unwrapCipher.updateAAD(DEK_WRAP_AAD)
                val unwrapped = unwrapCipher.doFinal(wrappedDek)
                if (unwrapped.size != KEY_BYTES) {
                    Arrays.fill(unwrapped, 0)
                    return Result.failure(IllegalStateException("Invalid DEK size"))
                }
                unwrapped.copyInto(dek)
                Arrays.fill(unwrapped, 0)

                val dekKeySpec = SecretKeySpec(dek, "AES")
                val chunkCipher = Cipher.getInstance(AES_GCM)

                var chunkIndex = 0
                var sawFinal = false
                while (!sawFinal) {
                    val cipherLen = input.readInt()
                    if (cipherLen < 16 || cipherLen > chunkSize + 64) {
                        return Result.failure(IllegalStateException("Corrupted encrypted chunk length"))
                    }
                    val isFinalByte = input.readByte()
                    val isFinal = isFinalByte.toInt() == 1
                    val cipherBuf = ByteArray(cipherLen)
                    input.readFully(cipherBuf)

                    val chunkIv = buildChunkIv(baseNonce, chunkIndex)
                    val aad = buildChunkAad(chunkIndex, isFinal)
                    chunkCipher.init(Cipher.DECRYPT_MODE, dekKeySpec, GCMParameterSpec(GCM_TAG_BITS, chunkIv))
                    chunkCipher.updateAAD(aad)
                    val plainChunk = chunkCipher.doFinal(cipherBuf)

                    if (plainChunk.isNotEmpty()) {
                        digest.update(plainChunk)
                        outputStream.write(plainChunk)
                        totalBytes += plainChunk.size
                        Arrays.fill(plainChunk, 0)
                    }
                    chunkIndex++
                    sawFinal = isFinal
                }
                if (input.read() != -1) {
                    return Result.failure(SecurityException("Unexpected trailing bytes after final encrypted chunk"))
                }
                outputStream.flush()
            }

            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            Result.success(totalBytes to shaHex)
        } catch (e: AEADBadTagException) {
            Result.failure(SecurityException("Encrypted vault file failed integrity verification (tampered or wrong key).", e))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            Arrays.fill(dek, 0)
        }
    }

    fun decryptFileToBytes(encryptedFile: File, vrk: ByteArray, maxBytes: Int = 24 * 1024 * 1024): Result<ByteArray> {
        if (encryptedFile.length() > maxBytes + 64 * 1024) {
            return Result.failure(IllegalStateException("File exceeds in-memory preview threshold"))
        }
        val baos = ByteArrayOutputStream()
        return decryptFileToStream(encryptedFile, baos, vrk).map { baos.toByteArray() }
    }

    fun computeSha256Hex(inputStream: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            val read = inputStream.read(buf)
            if (read <= 0) break
            md.update(buf, 0, read)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readFullyChunk(stream: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = stream.read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun buildChunkIv(baseNonce: ByteArray, chunkIndex: Int): ByteArray {
        val bb = ByteBuffer.allocate(GCM_IV_BYTES)
        bb.put(baseNonce, 0, BASE_NONCE_BYTES)
        bb.putInt(chunkIndex)
        return bb.array()
    }

    private fun buildChunkAad(chunkIndex: Int, isFinal: Boolean): ByteArray {
        val bb = ByteBuffer.allocate(MAGIC.size + 1 + 4 + 1)
        bb.put(MAGIC)
        bb.put(FORMAT_VERSION)
        bb.putInt(chunkIndex)
        bb.put(if (isFinal) 1.toByte() else 0.toByte())
        return bb.array()
    }
}
