package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalGlassTokens
import com.example.vault.VaultEntryMetadata
import com.example.vault.VaultRestoreDestinationKind
import java.io.File

@Composable
fun VaultPasscodeUnlockDialog(
    title: String,
    subtitle: String,
    isPinMode: Boolean,
    errorMessage: String?,
    hasRecoveryKey: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (CharArray) -> Unit,
    onOpenRecovery: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                imageVector = if (isPinMode) Icons.Outlined.Pin else Icons.Outlined.Password,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { raw ->
                        input = if (isPinMode) raw.filter { it.isDigit() }.take(12) else raw.take(64)
                    },
                    label = { Text(if (isPinMode) "Vault PIN" else "Vault Password") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isPinMode) KeyboardType.NumberPassword else KeyboardType.Password
                    ),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (visible) "Hide passcode" else "Show passcode"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("vault_passcode_input")
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentDanger
                    )
                }
                if (hasRecoveryKey) {
                    TextButton(
                        onClick = onOpenRecovery,
                        modifier = Modifier.testTag("vault_open_recovery_from_unlock")
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Use Recovery Key instead")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chars = input.toCharArray()
                    input = ""
                    onSubmit(chars)
                },
                enabled = if (isPinMode) input.length >= 4 else input.length >= 6,
                modifier = Modifier.testTag("vault_passcode_submit_button")
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                input = ""
                onDismiss()
            }) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun VaultConfigurePasscodeDialog(
    isPinMode: Boolean,
    onDismiss: () -> Unit,
    onSave: (CharArray) -> Unit
) {
    var first by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showText by remember { mutableStateOf(false) }
    val minLen = if (isPinMode) 4 else 6
    val mismatch = confirm.isNotEmpty() && first != confirm
    val tooShort = first.isNotEmpty() && first.length < minLen
    val valid = first.length >= minLen && first == confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                imageVector = if (isPinMode) Icons.Outlined.Pin else Icons.Outlined.Password,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(if (isPinMode) "Set Custom Vault PIN" else "Set Custom Vault Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isPinMode) {
                        "Pick a 4 to 12 digit PIN. SLYDE never saves the PIN itself — only a protected check for unlocking."
                    } else {
                        "Pick a password with at least 6 characters. SLYDE never saves the password itself — only a protected check for unlocking."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = first,
                    onValueChange = { raw ->
                        first = if (isPinMode) raw.filter { it.isDigit() }.take(12) else raw.take(64)
                    },
                    label = { Text(if (isPinMode) "New PIN (4+ digits)" else "New Password (6+ chars)") },
                    singleLine = true,
                    visualTransformation = if (showText) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isPinMode) KeyboardType.NumberPassword else KeyboardType.Password
                    ),
                    trailingIcon = {
                        IconButton(onClick = { showText = !showText }) {
                            Icon(
                                imageVector = if (showText) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showText) "Hide" else "Show"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("vault_setup_passcode_first")
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { raw ->
                        confirm = if (isPinMode) raw.filter { it.isDigit() }.take(12) else raw.take(64)
                    },
                    label = { Text(if (isPinMode) "Confirm PIN" else "Confirm Password") },
                    singleLine = true,
                    visualTransformation = if (showText) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isPinMode) KeyboardType.NumberPassword else KeyboardType.Password
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("vault_setup_passcode_confirm")
                )
                if (tooShort) {
                    Text(
                        text = if (isPinMode) "PIN must be at least 4 digits." else "Password must be at least 6 characters.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentWarning
                    )
                } else if (mismatch) {
                    Text(
                        text = "Entries do not match.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentDanger
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chars = first.toCharArray()
                    first = ""
                    confirm = ""
                    onSave(chars)
                },
                enabled = valid,
                modifier = Modifier.testTag("vault_setup_passcode_save")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                first = ""
                confirm = ""
                onDismiss()
            }) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun VaultRecoveryKeyGeneratedDialog(
    recoveryCode: String,
    onDone: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDone,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(Icons.Outlined.Key, contentDescription = null, tint = AccentWarning)
        },
        title = { Text("Save Your Recovery Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Save this backup key somewhere safe. We can't show it again after you close this. If your phone's lock or fingerprints change, this key lets you get back into your Vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = recoveryCode,
                        fontFamily = JetBrainsMono,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(14.dp).testTag("vault_generated_recovery_code")
                    )
                }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(recoveryCode))
                        copied = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (copied) "Copied to clipboard" else "Copy Recovery Key")
                }
            }
        },
        confirmButton = {
            Button(onClick = onDone, modifier = Modifier.testTag("vault_recovery_saved_done")) {
                Text("I Saved It Safely")
            }
        }
    )
}

@Composable
fun VaultRecoverUnlockDialog(
    errorMessage: String?,
    onDismiss: () -> Unit,
    onRecover: (String) -> Unit
) {
    var code by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        icon = { Icon(Icons.Outlined.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Recover Private Vault") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter your backup key to unlock your Vault and get back into your files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase().take(48) },
                    label = { Text("XXXX-XXXX-XXXX-...") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("vault_recovery_input")
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(text = errorMessage, style = MaterialTheme.typography.labelSmall, color = AccentDanger)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val c = code
                    code = ""
                    onRecover(c)
                },
                enabled = code.count { it.isLetterOrDigit() } >= 16,
                modifier = Modifier.testTag("vault_recovery_submit")
            ) {
                Text("Recover & Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                code = ""
                onDismiss()
            }) { Text("Cancel") }
        }
    )
}

@Composable
fun VaultStrictBindingWarningDialog(
    hasBackupMethod: Boolean,
    onDismiss: () -> Unit,
    onConfirmEnable: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AccentWarning) },
        title = { Text("Tie Vault strictly to biometrics?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "This ties your Vault lock closely to your currently saved fingerprints or face.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = if (hasBackupMethod) {
                        "If you add, remove, or reset a fingerprint or face later, you'll need your backup key or custom PIN/password to unlock."
                    } else {
                        "Heads up: you haven't set up a backup key or custom PIN/password yet. If your fingerprints or face change, you won't be able to reopen your Vault files."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasBackupMethod) AccentWarning else AccentDanger,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmEnable,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hasBackupMethod) MaterialTheme.colorScheme.primary else AccentDanger
                ),
                modifier = Modifier.testTag("vault_confirm_strict_binding")
            ) {
                Text("Turn on")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultRestoreDestinationSheet(
    entries: List<VaultEntryMetadata>,
    localQuickRoots: List<Pair<String, File>>,
    onDismiss: () -> Unit,
    onRestore: (kind: VaultRestoreDestinationKind, localDir: File?, moveOut: Boolean) -> Unit,
    onPickSafFolder: (moveOut: Boolean) -> Unit
) {
    val glass = LocalGlassTokens.current
    var moveOut by remember { mutableStateOf(false) }
    var selectedKind by remember { mutableStateOf(VaultRestoreDestinationKind.ORIGINAL_FOLDER) }
    var selectedLocalDir by remember { mutableStateOf(localQuickRoots.firstOrNull()?.second) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(
                        text = if (entries.size == 1) "Restore ${entries.first().originalName}" else "Restore ${entries.size} Vault Files",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Checked before saving so nothing gets overwritten.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Copy vs Move Out selector
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = glass.glassSurface,
                border = BorderStroke(1.dp, glass.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { moveOut = false }
                            .padding(vertical = 6.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = !moveOut, onClick = { moveOut = false })
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save a copy", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Saves an unlocked copy while keeping the locked version safe inside your Vault.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { moveOut = true }
                            .padding(vertical = 6.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = moveOut, onClick = { moveOut = true })
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Move out of Vault", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Unlocks your file and removes it from the Vault once it's safely saved.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Text("Where should it go?", style = MaterialTheme.typography.titleSmall)

            DestinationOptionRow(
                icon = Icons.Outlined.Restore,
                title = "Original folder",
                subtitle = entries.firstOrNull()?.originalPath?.substringBeforeLast('/')
                    ?: "Back where it came from (or Downloads/SLYDE_Restored)",
                selected = selectedKind == VaultRestoreDestinationKind.ORIGINAL_FOLDER,
                onClick = { selectedKind = VaultRestoreDestinationKind.ORIGINAL_FOLDER }
            )

            DestinationOptionRow(
                icon = Icons.Outlined.FolderOpen,
                title = "Pick a folder",
                subtitle = "Save to any folder, including Downloads or an SD card",
                selected = selectedKind == VaultRestoreDestinationKind.SAF_FOLDER,
                onClick = { selectedKind = VaultRestoreDestinationKind.SAF_FOLDER }
            )

            if (localQuickRoots.isNotEmpty()) {
                DestinationOptionRow(
                    icon = Icons.Outlined.Folder,
                    title = "Quick Local Folder",
                    subtitle = selectedLocalDir?.absolutePath ?: "Choose a device directory",
                    selected = selectedKind == VaultRestoreDestinationKind.LOCAL_FOLDER,
                    onClick = { selectedKind = VaultRestoreDestinationKind.LOCAL_FOLDER }
                )
                if (selectedKind == VaultRestoreDestinationKind.LOCAL_FOLDER) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        localQuickRoots.forEach { (label, dir) ->
                            Surface(
                                onClick = { selectedLocalDir = dir },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selectedLocalDir == dir) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassSurfaceSecondary,
                                border = BorderStroke(
                                    1.dp,
                                    if (selectedLocalDir == dir) MaterialTheme.colorScheme.primary else glass.glassBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = {
                    if (selectedKind == VaultRestoreDestinationKind.SAF_FOLDER) {
                        onPickSafFolder(moveOut)
                    } else {
                        onRestore(selectedKind, selectedLocalDir, moveOut)
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("vault_confirm_restore_button")
            ) {
                Text(
                    when {
                        selectedKind == VaultRestoreDestinationKind.SAF_FOLDER -> "Choose Destination Folder"
                        moveOut -> "Move Out & Verify"
                        else -> "Restore Verified Copy"
                    }
                )
            }
        }
    }
}

@Composable
private fun DestinationOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val glass = LocalGlassTokens.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else glass.glassSurface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else glass.glassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}
