package com.example.vault

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/**
 * Stores non-sensitive Vault configuration, salted PBKDF2 verifiers, and Keystore/passcode-wrapped VRK blobs
 * in private MODE_PRIVATE SharedPreferences (excluded from Android Auto Backup & device-transfer).
 * Plaintext PINs, passwords, recovery keys, or vaulted filenames are NEVER stored here.
 */
class VaultPreferences(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _settingsFlow = MutableStateFlow(readSettings())
    val settingsFlow: StateFlow<VaultSettings> = _settingsFlow.asStateFlow()

    private fun readSettings(): VaultSettings {
        val method = prefs.getString(KEY_AUTH_METHOD, VaultAuthMethod.DEVICE_DEFAULT.name)
            ?.let { runCatching { VaultAuthMethod.valueOf(it) }.getOrNull() }
            ?: VaultAuthMethod.DEVICE_DEFAULT
        val timeout = prefs.getString(KEY_AUTO_LOCK_TIMEOUT, VaultAutoLockTimeout.IMMEDIATE.name)
            ?.let { runCatching { VaultAutoLockTimeout.valueOf(it) }.getOrNull() }
            ?: VaultAutoLockTimeout.IMMEDIATE
        return VaultSettings(
            vaultEnabled = prefs.getBoolean(KEY_VAULT_ENABLED, true),
            preferredAuthMethod = method,
            requireAuthEveryTime = prefs.getBoolean(KEY_REQUIRE_AUTH_EVERY_TIME, true),
            autoLockTimeout = timeout,
            lockOnBackground = prefs.getBoolean(KEY_LOCK_ON_BG, true),
            hideFromRecents = prefs.getBoolean(KEY_HIDE_FROM_RECENTS, true),
            secureScreenEnabled = prefs.getBoolean(KEY_SECURE_SCREEN, true),
            strictKeystoreBiometricBinding = prefs.getBoolean(KEY_STRICT_KEYSTORE_BIO, false),
            customPinConfigured = prefs.contains(KEY_PIN_SLOT),
            customPasswordConfigured = prefs.contains(KEY_PASSWORD_SLOT),
            recoveryKeyConfigured = prefs.contains(KEY_RECOVERY_SLOT),
            cloudSyncEnabled = false
        )
    }

    private fun refresh() {
        _settingsFlow.value = readSettings()
    }

    fun setVaultEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VAULT_ENABLED, enabled).apply()
        refresh()
    }

    fun setPreferredAuthMethod(method: VaultAuthMethod) {
        prefs.edit().putString(KEY_AUTH_METHOD, method.name).apply()
        refresh()
    }

    fun setRequireAuthEveryTime(required: Boolean) {
        prefs.edit().putBoolean(KEY_REQUIRE_AUTH_EVERY_TIME, required).apply()
        refresh()
    }

    fun setAutoLockTimeout(timeout: VaultAutoLockTimeout) {
        prefs.edit().putString(KEY_AUTO_LOCK_TIMEOUT, timeout.name).apply()
        refresh()
    }

    fun setLockOnBackground(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCK_ON_BG, enabled).apply()
        refresh()
    }

    fun setHideFromRecents(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_FROM_RECENTS, enabled).apply()
        refresh()
    }

    fun setSecureScreenEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SECURE_SCREEN, enabled).apply()
        refresh()
    }

    fun setStrictKeystoreBiometricBinding(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STRICT_KEYSTORE_BIO, enabled).apply()
        refresh()
    }

    fun saveKeystoreWrappedVrk(blob: WrappedKeyBlob) {
        val json = JSONObject().apply {
            put("iv", blob.ivBase64)
            put("ct", blob.cipherTextBase64)
            put("alias", blob.keyAlias)
        }.toString()
        prefs.edit().putString(KEY_KEYSTORE_VRK_SLOT, json).apply()
    }

    fun getKeystoreWrappedVrk(): WrappedKeyBlob? {
        val raw = prefs.getString(KEY_KEYSTORE_VRK_SLOT, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            WrappedKeyBlob(
                ivBase64 = obj.getString("iv"),
                cipherTextBase64 = obj.getString("ct"),
                keyAlias = obj.getString("alias")
            )
        }.getOrNull()
    }

    fun saveCustomPinSlot(slot: DerivedPasscodeSlot) {
        prefs.edit().putString(KEY_PIN_SLOT, serializeSlot(slot)).apply()
        refresh()
    }

    fun getCustomPinSlot(): DerivedPasscodeSlot? = deserializeSlot(prefs.getString(KEY_PIN_SLOT, null))

    fun clearCustomPinSlot() {
        prefs.edit().remove(KEY_PIN_SLOT).apply()
        refresh()
    }

    fun saveCustomPasswordSlot(slot: DerivedPasscodeSlot) {
        prefs.edit().putString(KEY_PASSWORD_SLOT, serializeSlot(slot)).apply()
        refresh()
    }

    fun getCustomPasswordSlot(): DerivedPasscodeSlot? = deserializeSlot(prefs.getString(KEY_PASSWORD_SLOT, null))

    fun clearCustomPasswordSlot() {
        prefs.edit().remove(KEY_PASSWORD_SLOT).apply()
        refresh()
    }

    fun saveRecoverySlot(slot: DerivedPasscodeSlot) {
        prefs.edit().putString(KEY_RECOVERY_SLOT, serializeSlot(slot)).apply()
        refresh()
    }

    fun getRecoverySlot(): DerivedPasscodeSlot? = deserializeSlot(prefs.getString(KEY_RECOVERY_SLOT, null))

    fun clearRecoverySlot() {
        prefs.edit().remove(KEY_RECOVERY_SLOT).apply()
        refresh()
    }

    private fun serializeSlot(slot: DerivedPasscodeSlot): String {
        return JSONObject().apply {
            put("as", slot.authSaltBase64)
            put("av", slot.authVerifierBase64)
            put("ws", slot.wrapSaltBase64)
            put("wi", slot.wrapIvBase64)
            put("wv", slot.wrappedVrkBase64)
            put("it", slot.iterations)
        }.toString()
    }

    private fun deserializeSlot(raw: String?): DerivedPasscodeSlot? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            DerivedPasscodeSlot(
                authSaltBase64 = obj.getString("as"),
                authVerifierBase64 = obj.getString("av"),
                wrapSaltBase64 = obj.getString("ws"),
                wrapIvBase64 = obj.getString("wi"),
                wrappedVrkBase64 = obj.getString("wv"),
                iterations = obj.getInt("it")
            )
        }.getOrNull()
    }

    companion object {
        const val PREFS_NAME = "sylde_vault_auth_prefs"
        private const val KEY_VAULT_ENABLED = "vault_enabled"
        private const val KEY_AUTH_METHOD = "preferred_auth_method"
        private const val KEY_REQUIRE_AUTH_EVERY_TIME = "require_auth_every_time"
        private const val KEY_AUTO_LOCK_TIMEOUT = "auto_lock_timeout"
        private const val KEY_LOCK_ON_BG = "lock_on_background"
        private const val KEY_HIDE_FROM_RECENTS = "hide_from_recents"
        private const val KEY_SECURE_SCREEN = "secure_screen_enabled"
        private const val KEY_STRICT_KEYSTORE_BIO = "strict_keystore_bio_binding"
        private const val KEY_KEYSTORE_VRK_SLOT = "keystore_vrk_slot"
        private const val KEY_PIN_SLOT = "custom_pin_slot"
        private const val KEY_PASSWORD_SLOT = "custom_password_slot"
        private const val KEY_RECOVERY_SLOT = "recovery_key_slot"
    }
}
