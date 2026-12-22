package com.example.vault

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

data class DeviceAuthCapabilities(
    val hasStrongBiometric: Boolean,
    val hasWeakBiometric: Boolean,
    val hasDeviceCredential: Boolean,
    val statusSummary: String
) {
    val hasAnySystemLock: Boolean
        get() = hasStrongBiometric || hasWeakBiometric || hasDeviceCredential
}

object VaultBiometricHelper {

    fun inspectCapabilities(context: Context): DeviceAuthCapabilities {
        val biometricManager = BiometricManager.from(context)
        val strongRes = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        val weakRes = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        val keyguard = context.getSystemService(KeyguardManager::class.java)

        val strongOk = strongRes == BiometricManager.BIOMETRIC_SUCCESS
        val weakOk = weakRes == BiometricManager.BIOMETRIC_SUCCESS
        val deviceCredOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            biometricManager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            keyguard?.isDeviceSecure == true
        }

        val summary = buildString {
            when {
                strongOk && deviceCredOk -> append("Strong biometrics & device screen lock ready")
                strongOk -> append("Strong biometrics ready")
                weakOk && deviceCredOk -> append("Biometrics & device screen lock ready")
                deviceCredOk -> append("Device screen lock (PIN/pattern/password) ready")
                strongRes == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    append("Biometric hardware present, no fingerprint/face enrolled")
                strongRes == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    append("No biometric sensor detected; set a screen lock or Custom Vault PIN")
                else -> append("No system screen lock enrolled; configure Custom Vault PIN or Password")
            }
        }

        return DeviceAuthCapabilities(
            hasStrongBiometric = strongOk,
            hasWeakBiometric = weakOk,
            hasDeviceCredential = deviceCredOk,
            statusSummary = summary
        )
    }

    fun isMethodSupported(
        method: VaultAuthMethod,
        settings: VaultSettings,
        capabilities: DeviceAuthCapabilities
    ): Pair<Boolean, String?> {
        return when (method) {
            VaultAuthMethod.DEVICE_DEFAULT -> {
                if (capabilities.hasAnySystemLock) true to null
                else false to "No fingerprint, face authentication, or device screen lock is enrolled on this device."
            }
            VaultAuthMethod.DEVICE_BIOMETRICS_ONLY -> {
                if (capabilities.hasStrongBiometric) true to null
                else false to "Strong fingerprint or face authentication is not enrolled or unsupported on this device."
            }
            VaultAuthMethod.DEVICE_SCREEN_LOCK -> {
                if (capabilities.hasDeviceCredential) true to null
                else false to "Set up an Android screen lock (PIN, pattern, or password) in system settings first."
            }
            VaultAuthMethod.CUSTOM_PIN -> {
                if (settings.customPinConfigured) true to null
                else false to "Configure a Custom Vault PIN first."
            }
            VaultAuthMethod.CUSTOM_PASSWORD -> {
                if (settings.customPasswordConfigured) true to null
                else false to "Configure a Custom Vault Password first."
            }
        }
    }

    fun authenticateWithSystem(
        activity: FragmentActivity,
        method: VaultAuthMethod,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onUseCustomPasscode: (() -> Unit)? = null,
        onLaunchConfirmCredentialIntent: ((Intent) -> Unit)? = null,
        onError: (String) -> Unit
    ) {
        val caps = inspectCapabilities(activity)
        if (!caps.hasAnySystemLock) {
            onError("No device screen lock or biometrics configured. Set a Custom Vault PIN/Password or enable Android screen lock.")
            return
        }

        // Handle Device Screen Lock on API < 30 via official KeyguardManager intent
        if (method == VaultAuthMethod.DEVICE_SCREEN_LOCK && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val km = activity.getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val intent = km?.createConfirmDeviceCredentialIntent(title, subtitle)
            if (intent != null && onLaunchConfirmCredentialIntent != null) {
                onLaunchConfirmCredentialIntent(intent)
            } else {
                onError("Device screen lock prompt unavailable on this Android version.")
            }
            return
        }

        // Handle Device Default on API < 30 when only PIN/pattern/password exists (no biometrics enrolled)
        if (method == VaultAuthMethod.DEVICE_DEFAULT &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            !caps.hasStrongBiometric && !caps.hasWeakBiometric && caps.hasDeviceCredential
        ) {
            val km = activity.getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val intent = km?.createConfirmDeviceCredentialIntent(title, subtitle)
            if (intent != null && onLaunchConfirmCredentialIntent != null) {
                onLaunchConfirmCredentialIntent(intent)
            } else {
                onError("Device screen lock prompt unavailable.")
            }
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                            if (onUseCustomPasscode != null) {
                                onUseCustomPasscode()
                            } else {
                                onError("Authentication cancelled.")
                            }
                        }
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> onError("Authentication cancelled.")
                        else -> onError(errString.toString().ifBlank { "Authentication failed." })
                    }
                }
            }
        )

        val promptBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setConfirmationRequired(false)

        when (method) {
            VaultAuthMethod.DEVICE_BIOMETRICS_ONLY -> {
                if (!caps.hasStrongBiometric) {
                    onError("Strong biometrics unavailable on this device.")
                    return
                }
                promptBuilder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                promptBuilder.setNegativeButtonText(
                    if (onUseCustomPasscode != null) "Use Vault Passcode" else "Cancel"
                )
            }
            VaultAuthMethod.DEVICE_SCREEN_LOCK -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    promptBuilder.setAllowedAuthenticators(BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                }
            }
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val authenticators = when {
                        caps.hasStrongBiometric && caps.hasDeviceCredential ->
                            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        caps.hasStrongBiometric -> BiometricManager.Authenticators.BIOMETRIC_STRONG
                        caps.hasWeakBiometric && caps.hasDeviceCredential ->
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        caps.hasDeviceCredential -> BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        else -> BiometricManager.Authenticators.BIOMETRIC_WEAK
                    }
                    promptBuilder.setAllowedAuthenticators(authenticators)
                    if ((authenticators and BiometricManager.Authenticators.DEVICE_CREDENTIAL) == 0) {
                        promptBuilder.setNegativeButtonText(
                            if (onUseCustomPasscode != null) "Use Vault Passcode" else "Cancel"
                        )
                    }
                } else {
                    @Suppress("DEPRECATION")
                    promptBuilder.setDeviceCredentialAllowed(true)
                }
            }
        }

        runCatching {
            prompt.authenticate(promptBuilder.build())
        }.onFailure { err ->
            onError(err.message ?: "Unable to display Android authentication prompt.")
        }
    }
}
