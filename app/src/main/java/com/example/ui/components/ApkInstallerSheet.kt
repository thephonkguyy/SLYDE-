package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.installer.ApkMetadata
import com.example.data.installer.PackageInstallState
import com.example.data.installer.PackageKind
import com.example.data.installer.VersionConflictStatus
import com.example.model.FileFormatUtils
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.CatApkColor
import com.example.ui.theme.LocalGlassTokens

@Composable
fun ApkInstallerSheet(
    state: PackageInstallState,
    liquidGlassEnabled: Boolean,
    onInstallClick: () -> Unit,
    onNativeInstallClick: () -> Unit,
    onInspectApkClick: (() -> Unit)? = null,
    onRequestPermissionClick: () -> Unit,
    onRetryClick: () -> Unit,
    onDismiss: () -> Unit
) {
    if (state is PackageInstallState.Idle) return

    val glass = LocalGlassTokens.current
    val surfaceColor = if (liquidGlassEnabled) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val edgeBrush = if (liquidGlassEnabled) {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.28f),
                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.08f)
            )
        )
    } else {
        Brush.linearGradient(listOf(glass.glassBorder, glass.glassBorder))
    }

    SlydePremiumDialog(
        onDismissRequest = {
            if (state !is PackageInstallState.Installing && state !is PackageInstallState.Preparing) {
                onDismiss()
            }
        },
        cornerRadius = 28.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("apk_installer_sheet")
                .background(surfaceColor, RoundedCornerShape(28.dp))
                .border(1.dp, edgeBrush, RoundedCornerShape(28.dp))
                .padding(20.dp)
                .animateContentSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(CatApkColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.InstallMobile,
                            contentDescription = "Package installer",
                            tint = CatApkColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = when (state) {
                            is PackageInstallState.Ready ->
                                if (state.metadata.kind == PackageKind.XAPK) "XAPK Installer" else "APK Installer"
                            is PackageInstallState.NeedsInstallPermission -> "Permission Required"
                            is PackageInstallState.Inspecting -> "Inspecting Package"
                            is PackageInstallState.Preparing -> "Preparing Package"
                            is PackageInstallState.AwaitingSystemConfirmation -> "Confirm Install"
                            is PackageInstallState.Installing -> "Installing"
                            is PackageInstallState.Success -> "Install Complete"
                            is PackageInstallState.Cancelled -> "Install Cancelled"
                            is PackageInstallState.Error -> state.title
                            PackageInstallState.Idle -> ""
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    enabled = state !is PackageInstallState.Installing,
                    modifier = Modifier.testTag("apk_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close installer",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when (state) {
                is PackageInstallState.Inspecting -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.6.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Reading package metadata…",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = state.fileName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                is PackageInstallState.Ready -> {
                    PackageMetadataCard(state.metadata, liquidGlassEnabled)
                    StatusCallout(
                        icon = Icons.Outlined.Security,
                        tint = MaterialTheme.colorScheme.primary,
                        text = if (state.metadata.kind == PackageKind.XAPK) {
                            "Android will show the native confirmation prompt before installing any app or split component."
                        } else {
                            "SYLDE hands this package to Android's native installer. Nothing is installed silently."
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.metadata.kind == PackageKind.APK) {
                            OutlinedButton(
                                onClick = onNativeInstallClick,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apk_native_install_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("System UI", maxLines = 1)
                            }
                        }
                        Button(
                            onClick = onInstallClick,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("apk_install_button")
                        ) {
                            Icon(
                                Icons.Outlined.InstallMobile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when (state.metadata.versionConflict) {
                                    VersionConflictStatus.UPGRADE -> "Update"
                                    VersionConflictStatus.SAME_VERSION -> "Reinstall"
                                    else -> "Install"
                                },
                                maxLines = 1
                            )
                        }
                    }
                    if (state.metadata.kind == PackageKind.APK && onInspectApkClick != null) {
                        OutlinedButton(
                            onClick = onInspectApkClick,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apk_inspect_editor_button")
                        ) {
                            Icon(
                                Icons.Outlined.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Inspect / Edit APK Contents", maxLines = 1)
                        }
                    }
                }

                is PackageInstallState.NeedsInstallPermission -> {
                    PackageMetadataCard(state.metadata, liquidGlassEnabled)
                    StatusCallout(
                        icon = Icons.Outlined.Security,
                        tint = AccentWarning,
                        text = "Android requires you to allow 'Install unknown apps' for SLYDE in system settings before launching this installer."
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(0.8f)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = onRequestPermissionClick,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("apk_permission_button")
                        ) {
                            Text("Allow Permission", maxLines = 1)
                        }
                    }
                }

                is PackageInstallState.Preparing -> {
                    ProgressBlock(
                        title = state.appName,
                        message = state.message,
                        progressFraction = state.progressFraction
                    )
                }

                is PackageInstallState.AwaitingSystemConfirmation -> {
                    StatusCallout(
                        icon = Icons.Outlined.Info,
                        tint = MaterialTheme.colorScheme.primary,
                        text = "Complete the installation prompt from Android to install ${state.appName}."
                    )
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp)),
                        strokeCap = StrokeCap.Round
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onDismiss, shape = RoundedCornerShape(14.dp)) {
                            Text("Close")
                        }
                    }
                }

                is PackageInstallState.Installing -> {
                    ProgressBlock(
                        title = state.appName,
                        message = state.message,
                        progressFraction = state.progressFraction
                    )
                }

                is PackageInstallState.Success -> {
                    StatusCallout(
                        icon = Icons.Outlined.CheckCircle,
                        tint = AccentSuccess,
                        text = "${state.appName} — ${state.summary}"
                    )
                    if (!state.obbNote.isNullOrBlank()) {
                        StatusCallout(
                            icon = Icons.Outlined.Storage,
                            tint = AccentWarning,
                            text = state.obbNote
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(onClick = onDismiss, shape = RoundedCornerShape(16.dp)) {
                            Text("Done")
                        }
                    }
                }

                is PackageInstallState.Cancelled -> {
                    StatusCallout(
                        icon = Icons.Outlined.WarningAmber,
                        tint = AccentWarning,
                        text = "${state.appName}: ${state.message}"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(onClick = onDismiss, shape = RoundedCornerShape(16.dp)) {
                            Text("Close")
                        }
                    }
                }

                is PackageInstallState.Error -> {
                    state.metadata?.let { PackageMetadataCard(it, liquidGlassEnabled) }
                    StatusCallout(
                        icon = Icons.Outlined.ErrorOutline,
                        tint = AccentDanger,
                        text = state.message
                    )
                    if (!state.detail.isNullOrBlank()) {
                        Text(
                            text = state.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Close")
                        }
                        if (state.canRetry && state.item != null) {
                            Button(
                                onClick = onRetryClick,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apk_retry_button")
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }

                PackageInstallState.Idle -> Unit
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackageMetadataCard(metadata: ApkMetadata, liquidGlassEnabled: Boolean) {
    val glass = LocalGlassTokens.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (liquidGlassEnabled) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        },
        border = BorderStroke(
            1.dp,
            if (liquidGlassEnabled) Color.White.copy(alpha = 0.16f) else glass.glassBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CatApkColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (metadata.icon != null) {
                        Image(
                            bitmap = metadata.icon,
                            contentDescription = metadata.appName,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Android,
                            contentDescription = metadata.appName,
                            tint = CatApkColor,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = metadata.appName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = metadata.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "v${metadata.versionName} (${metadata.versionCode}) • ${FileFormatUtils.formatBytes(metadata.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetaBadge(
                    label = metadata.kind.label,
                    tint = CatApkColor
                )
                val conflictTint = when (metadata.versionConflict) {
                    VersionConflictStatus.UPGRADE -> AccentSuccess
                    VersionConflictStatus.NEW_INSTALL -> MaterialTheme.colorScheme.primary
                    VersionConflictStatus.SAME_VERSION -> AccentWarning
                    VersionConflictStatus.DOWNGRADE_CONFLICT -> AccentDanger
                    VersionConflictStatus.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                MetaBadge(label = metadata.versionConflict.label, tint = conflictTint)
                if (metadata.isSplitPackage) {
                    MetaBadge(
                        label = "${metadata.splitEntries.size} split APKs",
                        tint = MaterialTheme.colorScheme.primary,
                        icon = Icons.Outlined.Layers
                    )
                }
                if (metadata.hasObbFiles) {
                    MetaBadge(
                        label = "${metadata.obbEntries.size} OBB asset${if (metadata.obbEntries.size == 1) "" else "s"}",
                        tint = AccentWarning,
                        icon = Icons.Outlined.Storage
                    )
                }
                if (metadata.minSdk != null) {
                    MetaBadge(label = "Min API ${metadata.minSdk}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (metadata.isInstalled && !metadata.installedVersionName.isNullOrBlank()) {
                Text(
                    text = "Installed version: v${metadata.installedVersionName} (${metadata.installedVersionCode ?: 0})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!metadata.abiWarning.isNullOrBlank()) {
                StatusCallout(
                    icon = Icons.Outlined.WarningAmber,
                    tint = AccentWarning,
                    text = metadata.abiWarning
                )
            }
            if (!metadata.validationWarning.isNullOrBlank()) {
                StatusCallout(
                    icon = Icons.Outlined.Info,
                    tint = AccentWarning,
                    text = metadata.validationWarning
                )
            }
        }
    }
}

@Composable
private fun MetaBadge(
    label: String,
    tint: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.34f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun StatusCallout(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    text: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = tint.copy(alpha = 0.10f),
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ProgressBlock(
    title: String,
    message: String,
    progressFraction: Float
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LinearProgressIndicator(
            progress = { progressFraction.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            strokeCap = StrokeCap.Round
        )
    }
}
