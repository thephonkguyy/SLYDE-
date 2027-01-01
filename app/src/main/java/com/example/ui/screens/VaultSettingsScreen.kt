package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
import com.example.ui.components.SlydeAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.FileFormatUtils
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.LiquidGlassSquashToggle
import com.example.ui.components.VaultStrictBindingWarningDialog
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens
import com.example.vault.VaultAuthMethod
import com.example.vault.VaultAutoLockTimeout
import com.example.vault.VaultBiometricHelper
import com.example.vault.VaultSecurityStatus
import com.example.vault.VaultSettings

@Composable
fun VaultSettingsScreen(
    settings: VaultSettings,
    securityStatus: VaultSecurityStatus,
    onBack: () -> Unit,
    onVaultEnabledChange: (Boolean) -> Unit,
    onPreferredAuthMethodChange: (VaultAuthMethod) -> Unit,
    onConfigureCustomPin: () -> Unit,
    onConfigureCustomPassword: () -> Unit,
    onRequireAuthEveryTimeChange: (Boolean) -> Unit,
    onAutoLockTimeoutChange: (VaultAutoLockTimeout) -> Unit,
    onLockOnBackgroundChange: (Boolean) -> Unit,
    onHideFromRecentsChange: (Boolean) -> Unit,
    onStrictBiometricBindingChange: (Boolean) -> Unit,
    onGenerateRecoveryKey: () -> Unit,
    onClearTempDecryptedFiles: () -> Unit,
    isUnlocked: Boolean = true,
    onUnauthorized: () -> Unit = onBack,
    onResetSecurityConfig: () -> Unit = {},
    onDeleteAllVaultContents: () -> Unit = {}
) {
    BackHandler(onBack = onBack)
    if (!isUnlocked) {
        LaunchedEffect(Unit) { onUnauthorized() }
        AmbientBackdrop {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .testTag("vault_settings_blocked")
            ) {
                IconButton(onClick = onUnauthorized, modifier = Modifier.testTag("vault_settings_back")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            }
        }
        return
    }
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val capabilities = remember(settings) { VaultBiometricHelper.inspectCapabilities(context) }
    var showStrictWarning by remember { mutableStateOf(false) }
    var showResetSecurityConfirm by remember { mutableStateOf(false) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("vault_settings_screen")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("vault_settings_back")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Vault Settings", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Kept on this phone only • Never uploaded",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val vaultSettingsListState = rememberLazyListState()
            LazyColumn(
                state = vaultSettingsListState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).testTag("vault_settings_list")
            ) {
                // Hardware & Storage Status
                item(key = "vs_status") {
                    GlassCard(
                        cornerRadius = 22.dp,
                        elevated = true,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(vaultSettingsListState, "vs_status")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                imageVector = if (securityStatus.keystoreKeyHealthy) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (securityStatus.keystoreKeyHealthy) AccentSuccess else AccentDanger
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Vault Protection", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (securityStatus.keystoreKeyHealthy) "Active and keeping your files safe" else "Needs attention",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (securityStatus.isInsideSecureHardware) AccentSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = capabilities.statusSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Locked files: ${securityStatus.encryptedItemCount} (${FileFormatUtils.formatBytes(securityStatus.encryptedTotalBytes)}) • Temporary copies: ${securityStatus.tempDecryptedFileCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onClearTempDecryptedFiles,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("vault_clear_temp_button")
                        ) {
                            Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Clear temporary files")
                        }
                    }
                }

                // Vault Security Center (Monitoring & Smart Recommendations)
                item(key = "vs_security_center") {
                    GlassCard(
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(vaultSettingsListState, "vs_security_center")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Vault Security Center", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "Intelligent offline monitoring & recommendations",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = glass.glassBorder)
                        Spacer(Modifier.height(10.dp))

                        val recommendations = mutableListOf<String>()
                        if (settings.autoLockTimeout != VaultAutoLockTimeout.IMMEDIATE) {
                            recommendations.add("Recommendation: Set Auto-Lock Timeout to 'Immediate' when leaving the Vault.")
                        }
                        if (!settings.recoveryKeyConfigured) {
                            recommendations.add("Recommendation: Generate a Backup Recovery Key in case your screen lock changes.")
                        }
                        if (!settings.hideFromRecents) {
                            recommendations.add("Recommendation: Enable Recents preview hiding & screenshot protection.")
                        }

                        if (recommendations.isEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AccentSuccess, modifier = Modifier.size(16.dp))
                                Text("All security recommendations are active.", style = MaterialTheme.typography.bodySmall, color = AccentSuccess)
                            }
                        } else {
                            recommendations.forEach { rec ->
                                Row(
                                    modifier = Modifier.padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AccentWarning, modifier = Modifier.size(16.dp))
                                    Text(rec, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }

                // Enable / Disable Vault
                item(key = "vs_enable") {
                    GlassCard(
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(vaultSettingsListState, "vs_enable")
                    ) {
                        VaultToggleRow(
                            title = "Enable Private Vault",
                            subtitle = "Turning this off locks access without deleting your saved files.",
                            checked = settings.vaultEnabled,
                            onCheckedChange = onVaultEnabledChange,
                            testTag = "vault_enabled_switch"
                        )
                    }
                }

                // Preferred Authentication Method
                item(key = "vs_auth") {
                    GlassCard(
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(vaultSettingsListState, "vs_auth")
                    ) {
                        Text("Preferred Unlock Method", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Defaults to your device's existing registered biometrics or screen lock.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        VaultAuthMethod.entries.forEach { method ->
                            val (supported, reason) = VaultBiometricHelper.isMethodSupported(method, settings, capabilities)
                            val selected = settings.preferredAuthMethod == method
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else glass.glassSurfaceSecondary,
                                border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else glass.glassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = supported) { onPreferredAuthMethodChange(method) }
                                    .testTag("vault_auth_method_${method.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = selected,
                                        enabled = supported,
                                        onClick = { if (supported) onPreferredAuthMethodChange(method) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = method.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (supported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = reason ?: method.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (reason != null) AccentWarning else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                        Text("Optional Custom Credentials", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onConfigureCustomPin,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).testTag("vault_set_pin_button")
                            ) {
                                Icon(Icons.Outlined.Pin, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (settings.customPinConfigured) "Change PIN" else "Set PIN")
                            }
                            OutlinedButton(
                                onClick = onConfigureCustomPassword,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).testTag("vault_set_password_button")
                            ) {
                                Icon(Icons.Outlined.Password, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (settings.customPasswordConfigured) "Change Pass" else "Set Password")
                            }
                        }
                    }
                }

                // Session Lock & Screen Protection
                item(key = "vs_session") {
                    GlassCard(
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(vaultSettingsListState, "vs_session")
                    ) {
                        Text("Session & Screen Protection", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        VaultToggleRow(
                            title = "Ask to unlock every time",
                            subtitle = "Always check before opening the Vault.",
                            checked = settings.requireAuthEveryTime,
                            onCheckedChange = onRequireAuthEveryTimeChange
                        )
                        VaultToggleRow(
                            title = "Lock when you leave the app",
                            subtitle = "Locks your Vault and clears temporary preview copies right away.",
                            checked = settings.lockOnBackground,
                            onCheckedChange = onLockOnBackgroundChange
                        )
                        VaultToggleRow(
                            title = "Hide previews & block screenshots",
                            subtitle = "Keeps Vault screens hidden in recent apps and blocks screenshots.",
                            checked = settings.hideFromRecents,
                            onCheckedChange = onHideFromRecentsChange
                        )
                        VaultToggleRow(
                            title = "Strict fingerprint/face lock",
                            subtitle = "Stops unlocking with your old key if your saved fingerprints or face change.",
                            checked = settings.strictKeystoreBiometricBinding,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable) showStrictWarning = true else onStrictBiometricBindingChange(false)
                            },
                            testTag = "vault_strict_binding_switch"
                        )
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = glass.glassBorder)
                        Text("Auto-Lock Timeout", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VaultAutoLockTimeout.entries.forEach { timeout ->
                                FilterChip(
                                    selected = settings.autoLockTimeout == timeout,
                                    onClick = { onAutoLockTimeoutChange(timeout) },
                                    label = { Text(timeout.label) }
                                )
                            }
                        }
                    }
                }

                // Recovery Key
                item(key = "vs_recovery") {
                    GlassCard(
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(vaultSettingsListState, "vs_recovery")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Recovery Key", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (settings.recoveryKeyConfigured) {
                                        "You have a backup key saved. Making a new one replaces the old one."
                                    } else {
                                        "Save a backup key so you can still open your files if your lock settings ever change."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onGenerateRecoveryKey,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("vault_generate_recovery_button")
                        ) {
                            Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (settings.recoveryKeyConfigured) "Regenerate Recovery Key" else "Generate Recovery Key")
                        }
                    }
                }

                // Critical Security Actions (fresh authentication required)
                item(key = "vs_sensitive") {
                    GlassCard(
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(vaultSettingsListState, "vs_sensitive")
                    ) {
                        Text("Sensitive Actions", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "We'll ask you to confirm your lock before doing either of these.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { showResetSecurityConfirm = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("vault_reset_security_button")
                        ) {
                            Text("Reset Security Configuration")
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { showDeleteAllConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentDanger),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("vault_delete_all_button")
                        ) {
                            Text("Permanently Delete All Vault Contents")
                        }
                    }
                }

                // Honest Security Boundary Card
                item(key = "vs_boundary") {
                    GlassCard(
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(vaultSettingsListState, "vs_boundary")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.Shield, contentDescription = null, tint = AccentSuccess)
                            Text("How Your Vault Is Protected", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "SLYDE locks your files right on this phone so other apps can't open them, and nothing is ever uploaded or backed up to the cloud. Just keep in mind that on a rooted or modified phone, app locks can't protect against system-level access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showStrictWarning) {
        VaultStrictBindingWarningDialog(
            hasBackupMethod = settings.recoveryKeyConfigured || settings.customPinConfigured || settings.customPasswordConfigured,
            onDismiss = { showStrictWarning = false },
            onConfirmEnable = {
                showStrictWarning = false
                onStrictBiometricBindingChange(true)
            }
        )
    }

    if (showResetSecurityConfirm) {
        SlydeAlertDialog(
            onDismissRequest = { showResetSecurityConfirm = false },
            cornerRadius = 22.dp,
            title = { Text("Reset Vault Lock?") },
            text = {
                Text(
                    "Clears your custom PIN, password, and backup key, and switches back to your phone's screen lock. Your locked files stay safe.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetSecurityConfirm = false
                        onResetSecurityConfig()
                    },
                    modifier = Modifier.testTag("vault_confirm_reset_security")
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetSecurityConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteAllConfirm) {
        SlydeAlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            cornerRadius = 22.dp,
            title = { Text("Delete All Vault Files?") },
            text = {
                Text(
                    "This permanently deletes every file inside your Private Vault and can't be undone.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        onDeleteAllVaultContents()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentDanger),
                    modifier = Modifier.testTag("vault_confirm_delete_all")
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun VaultToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp)
            .let { if (testTag != null) it.testTag(testTag) else it },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LiquidGlassSquashToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}
