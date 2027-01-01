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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.installer.ApkDestinationKind
import com.example.data.installer.ApkDestinationStatus
import com.example.data.installer.ApkSaveDestination
import com.example.data.installer.ApkSaveProgress
import com.example.model.FileFormatUtils
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkSaveDestinationSheet(
    title: String,
    subtitle: String,
    selectedDestination: ApkSaveDestination,
    selectedStatus: ApkDestinationStatus,
    quickDestinations: List<ApkSaveDestination>,
    rememberDestination: Boolean,
    hasModifiedChoice: Boolean = false,
    saveModifiedVersion: Boolean = true,
    onToggleSaveModified: (Boolean) -> Unit = {},
    showSaveAsOption: Boolean = false,
    onSelectDestination: (ApkSaveDestination) -> Unit,
    onPickCustomFolder: () -> Unit,
    onRememberChanged: (Boolean) -> Unit,
    onConfirmSave: () -> Unit,
    onSaveAsSingle: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val glass = LocalGlassTokens.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp)
                .testTag("apk_save_destination_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (hasModifiedChoice) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AccentWarning.copy(alpha = 0.12f),
                    border = BorderStroke(0.8.dp, AccentWarning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = if (saveModifiedVersion) "Save modified version" else "Save original version",
                                style = MaterialTheme.typography.labelLarge,
                                color = AccentWarning
                            )
                            Text(
                                text = if (saveModifiedVersion) {
                                    "Keeps the original file untouched by saving a modified copy."
                                } else {
                                    "Saves the untouched entry straight from the source APK."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LiquidGlassSquashToggle(
                            checked = saveModifiedVersion,
                            onCheckedChange = onToggleSaveModified
                        )
                    }
                }
            }

            // Current destination readout
            Text(
                text = "Destination Folder",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = glass.glassSurfaceElevated,
                border = BorderStroke(
                    1.dp,
                    if (selectedStatus.isAvailable) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_selected_destination_card")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (selectedDestination.sourceLabel.contains("USB", ignoreCase = true)) {
                            Icons.Outlined.Usb
                        } else {
                            Icons.Outlined.Folder
                        },
                        contentDescription = null,
                        tint = if (selectedStatus.isAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedDestination.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedStatus.reason ?: "${selectedDestination.sourceLabel} • Ready to save",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selectedStatus.isAvailable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = if (selectedStatus.isAvailable) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = if (selectedStatus.isAvailable) AccentSuccess else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Quick destination presets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                quickDestinations.forEach { preset ->
                    val isSelected = preset.uriString == selectedDestination.uriString && preset.kind == selectedDestination.kind
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassSurfaceSecondary,
                        border = BorderStroke(
                            if (isSelected) 1.dp else 0.75.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else glass.glassBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectDestination(preset) }
                            .testTag("apk_quick_dest_${preset.sourceLabel.lowercase().replace(' ', '_')}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = when (preset.kind) {
                                    ApkDestinationKind.MEDIASTORE_DOWNLOADS -> Icons.Outlined.Download
                                    ApkDestinationKind.MEDIASTORE_DOCUMENTS -> Icons.Outlined.Save
                                    else -> Icons.Outlined.Folder
                                },
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.displayName,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = preset.sourceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onPickCustomFolder,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_choose_destination_folder_button")
            ) {
                Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Choose Destination Folder (Internal / SD / USB)")
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRememberChanged(!rememberDestination) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Remember This Folder", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Reuse the last destination automatically next time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LiquidGlassSquashToggle(
                    checked = rememberDestination,
                    onCheckedChange = onRememberChanged,
                    modifier = Modifier.testTag("apk_remember_folder_toggle")
                )
            }

            HorizontalDivider(color = glass.glassBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showSaveAsOption) {
                    OutlinedButton(
                        onClick = onSaveAsSingle,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("apk_sheet_save_as_button")
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save As…", maxLines = 1)
                    }
                }
                Button(
                    onClick = onConfirmSave,
                    enabled = selectedStatus.isAvailable,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("apk_sheet_confirm_download_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Here", maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun ApkSaveConflictDialog(
    conflictingNames: List<String>,
    destinationName: String,
    onKeepBoth: () -> Unit,
    onReplaceExisting: () -> Unit,
    onDismiss: () -> Unit
) {
    val preview = conflictingNames.take(4).joinToString(", ") +
        if (conflictingNames.size > 4) " (+${conflictingNames.size - 4} more)" else ""
    SlydeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (conflictingNames.size == 1) "File Already Exists"
                else "${conflictingNames.size} Files Already Exist"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Already present in $destinationName:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Choose Keep Both to preserve existing files with a numbered copy, or Replace to overwrite them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onKeepBoth,
                modifier = Modifier.testTag("apk_conflict_keep_both_button")
            ) {
                Text("Keep Both")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onReplaceExisting,
                    modifier = Modifier.testTag("apk_conflict_replace_button")
                ) {
                    Text("Replace", color = AccentWarning)
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun ApkSaveProgressDialog(
    progress: ApkSaveProgress,
    destinationName: String,
    onCancel: () -> Unit
) {
    SlydeAlertDialog(
        onDismissRequest = { /* Keep visible until completed or explicitly canceled */ },
        title = { Text("Saving to $destinationName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "File ${progress.currentIndex} of ${progress.totalCount}: ${progress.currentFileName}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { progress.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                val sizeInfo = if (progress.totalBytes > 0L) {
                    "${FileFormatUtils.formatBytes(progress.bytesWritten)} / ${FileFormatUtils.formatBytes(progress.totalBytes)}"
                } else {
                    FileFormatUtils.formatBytes(progress.bytesWritten)
                }
                Text(
                    text = sizeInfo,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("apk_save_cancel_button")
            ) {
                Text("Cancel Save")
            }
        }
    )
}
