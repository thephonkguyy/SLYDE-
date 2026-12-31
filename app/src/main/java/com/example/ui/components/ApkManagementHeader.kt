package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.installer.ApkEntryMeta
import com.example.data.installer.ApkMetadata
import com.example.data.installer.PackageInstallState
import com.example.data.installer.PackageKind
import com.example.data.installer.VersionConflictStatus
import com.example.model.FileFormatUtils
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens

data class ApkFolderListing(
    val folders: List<ApkVirtualFolder>,
    val files: List<ApkEntryMeta>
)

data class ApkVirtualFolder(
    val name: String,
    val fullPrefix: String,
    val childFileCount: Int,
    val totalSizeBytes: Long
)

/**
 * Pure helper utilities for hierarchical folder browsing and breadcrumb derivation
 * inside APK / XAPK archives.
 */
object ApkArchiveBrowseUtils {

    fun normalizeDirPrefix(path: String): String {
        val cleaned = path.replace('\\', '/').trimStart('/').trimEnd('/')
        return if (cleaned.isEmpty()) "" else "$cleaned/"
    }

    fun breadcrumbs(currentDir: String): List<Pair<String, String>> {
        val norm = normalizeDirPrefix(currentDir)
        if (norm.isEmpty()) return listOf("Root" to "")
        val segments = norm.trimEnd('/').split('/').filter { it.isNotBlank() }
        val result = mutableListOf("Root" to "")
        val acc = StringBuilder()
        for (seg in segments) {
            acc.append(seg).append('/')
            result.add(seg to acc.toString())
        }
        return result
    }

    fun listChildren(
        entries: List<ApkEntryMeta>,
        currentDir: String
    ): ApkFolderListing {
        val prefix = normalizeDirPrefix(currentDir)
        val folderCounts = linkedMapOf<String, Pair<Int, Long>>()
        val files = mutableListOf<ApkEntryMeta>()

        for (entry in entries) {
            val normalizedName = entry.name.replace('\\', '/').trimStart('/')
            if (prefix.isNotEmpty() && !normalizedName.startsWith(prefix)) continue
            val remainder = normalizedName.removePrefix(prefix)
            if (remainder.isEmpty()) continue

            val slashIdx = remainder.indexOf('/')
            if (slashIdx >= 0) {
                val folderName = remainder.substring(0, slashIdx)
                if (folderName.isNotEmpty()) {
                    val prev = folderCounts[folderName] ?: (0 to 0L)
                    val addFile = if (entry.isDirectory) 0 else 1
                    folderCounts[folderName] = (prev.first + addFile) to (prev.second + entry.sizeBytes.coerceAtLeast(0L))
                }
            } else if (!entry.isDirectory) {
                files.add(entry)
            }
        }

        val folders = folderCounts.entries.map { (name, stats) ->
            ApkVirtualFolder(
                name = name,
                fullPrefix = "$prefix$name/",
                childFileCount = stats.first,
                totalSizeBytes = stats.second
            )
        }.sortedBy { it.name.lowercase() }

        return ApkFolderListing(
            folders = folders,
            files = files.sortedBy { it.name.substringAfterLast('/').lowercase() }
        )
    }

    fun filterSelectedExtractable(
        selectedNames: Set<String>,
        allEntries: List<ApkEntryMeta>
    ): Set<String> {
        val fileNames = allEntries.asSequence()
            .filter { !it.isDirectory }
            .map { it.name }
            .toSet()
        return selectedNames.intersect(fileNames)
    }
}

@Composable
fun ApkManagementHeader(
    fileName: String,
    fileSizeBytes: Long,
    installState: PackageInstallState,
    isEditMode: Boolean,
    hasPendingEdits: Boolean,
    pendingEditCount: Int,
    onInstallClick: () -> Unit,
    onNativeInstallClick: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onOpenInstalledApp: (String?) -> Unit,
    onToggleEditMode: () -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onRetryInspect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    var showExtraDetails by remember { mutableStateOf(false) }

    val metadata: ApkMetadata? = when (installState) {
        is PackageInstallState.Ready -> installState.metadata
        is PackageInstallState.NeedsInstallPermission -> installState.metadata
        is PackageInstallState.Error -> installState.metadata
        else -> null
    }
    val successPkg = (installState as? PackageInstallState.Success)?.packageName
    val resolvedPackageName = metadata?.packageName?.takeIf { it.isNotBlank() && it != "Unknown" } ?: successPkg
    val isInstalled = (metadata?.isInstalled == true) || successPkg != null
    val isBusyInstalling = installState is PackageInstallState.Preparing ||
        installState is PackageInstallState.Installing ||
        installState is PackageInstallState.AwaitingSystemConfirmation
    val needsPermission = installState is PackageInstallState.NeedsInstallPermission

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = glass.glassSurfaceElevated,
        border = BorderStroke(1.dp, glass.glassBorderStrong),
        modifier = modifier
            .fillMaxWidth()
            .testTag("apk_management_header")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Identity Row: Icon + App Name + Package + Status Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    val iconBmp = metadata?.icon
                    if (iconBmp != null) {
                        Image(
                            bitmap = iconBmp,
                            contentDescription = metadata.appName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(54.dp)
                        )
                    } else if (installState is PackageInstallState.Inspecting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Android,
                            contentDescription = "Android package",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = metadata?.appName ?: fileName.substringBeforeLast('.'),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = resolvedPackageName ?: when (installState) {
                            is PackageInstallState.Inspecting -> "Reading package metadata…"
                            else -> fileName
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val sizeText = FileFormatUtils.formatBytes(metadata?.fileSizeBytes ?: fileSizeBytes)
                        val kindLabel = metadata?.kind?.label ?: if (fileName.endsWith(".xapk", true)) "XAPK" else "APK"
                        Text(
                            text = "$kindLabel • $sizeText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isInstalled) {
                            StatusPill(text = "Installed", color = AccentSuccess)
                        } else if (metadata != null) {
                            val badgeColor = when (metadata.versionConflict) {
                                VersionConflictStatus.UPGRADE -> MaterialTheme.colorScheme.primary
                                VersionConflictStatus.DOWNGRADE_CONFLICT -> AccentWarning
                                VersionConflictStatus.SAME_VERSION -> AccentSuccess
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            StatusPill(text = metadata.versionConflict.label, color = badgeColor)
                        }
                    }
                }
            }

            // Compact technical metadata row + expandable full info
            if (metadata != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetaChip(
                        label = "v${metadata.versionName}",
                        sub = if (metadata.versionCode > 0) "(${metadata.versionCode})" else "",
                        modifier = Modifier.weight(1f)
                    )
                    MetaChip(
                        label = "Min API ${metadata.minSdk ?: "?"}",
                        sub = metadata.targetSdk?.let { "• Tgt $it" } ?: "",
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        onClick = { showExtraDetails = !showExtraDetails },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("apk_details_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (showExtraDetails) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (showExtraDetails) "Hide details" else "Show details",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showExtraDetails) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        DetailRow("File", metadata.sourceFileName)
                        DetailRow(
                            "Version",
                            if (metadata.versionCode > 0) "${metadata.versionName} (code ${metadata.versionCode})"
                            else metadata.versionName
                        )
                        if (metadata.isInstalled) {
                            DetailRow(
                                "Installed",
                                "${metadata.installedVersionName ?: "Unknown"} (code ${metadata.installedVersionCode ?: "?"})"
                            )
                        }
                        DetailRow(
                            "SDK Range",
                            "Min API ${metadata.minSdk ?: "Unknown"} • Target API ${metadata.targetSdk ?: "Unknown"}"
                        )
                        DetailRow(
                            "Certificate",
                            metadata.signingSubject ?: if (metadata.signingSha256 != null) "X.509 certificate present" else "Unavailable"
                        )
                        if (metadata.signingSha256 != null) {
                            Text(
                                text = "SHA-256: ${metadata.signingSha256.take(47)}…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // XAPK Splits & OBBs breakdown
                        if (metadata.kind == PackageKind.XAPK) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.Layers, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "Split APKs (${metadata.splitEntries.size}) • OBB Data (${metadata.obbEntries.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            metadata.splitEntries.take(6).forEach { split ->
                                val tag = when {
                                    split.isBase -> "Base"
                                    split.abiTag != null -> split.abiTag
                                    else -> "Split"
                                }
                                Text(
                                    text = "• ${split.splitName} [$tag] — ${FileFormatUtils.formatBytes(split.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (metadata.splitEntries.size > 6) {
                                Text(
                                    text = "+${metadata.splitEntries.size - 6} more split(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            metadata.obbEntries.take(4).forEach { obb ->
                                Text(
                                    text = "• OBB: ${obb.entryName.substringAfterLast('/')} — ${FileFormatUtils.formatBytes(obb.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Installed App shortcuts
                        if (isInstalled && resolvedPackageName != null) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 3.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenAppInfo(resolvedPackageName) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("apk_app_info_button")
                                ) {
                                    Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("App Info", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onUninstallApp(resolvedPackageName) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentDanger),
                                    border = BorderStroke(1.dp, AccentDanger.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("apk_uninstall_button")
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Uninstall", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Validation / ABI warnings
                val warningText = listOfNotNull(metadata.validationWarning, metadata.abiWarning).joinToString(" • ")
                if (warningText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AccentWarning.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, AccentWarning.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AccentWarning, modifier = Modifier.size(16.dp))
                            Text(
                                text = warningText,
                                style = MaterialTheme.typography.labelSmall,
                                color = AccentWarning
                            )
                        }
                    }
                }
            }

            // Prominent Three-Action Control Area: INSTALL | OPEN | EDIT
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val installLabel = when {
                    isBusyInstalling -> "Installing"
                    needsPermission -> "Allow"
                    metadata?.versionConflict == VersionConflictStatus.UPGRADE -> "Update"
                    metadata?.isInstalled == true -> "Reinstall"
                    else -> "Install"
                }
                Button(
                    onClick = {
                        when {
                            needsPermission -> onRequestInstallPermission()
                            metadata != null -> onInstallClick()
                            else -> onRetryInspect()
                        }
                    },
                    enabled = !isBusyInstalling && installState !is PackageInstallState.Inspecting,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("apk_action_install")
                ) {
                    Icon(
                        imageVector = when {
                            needsPermission -> Icons.Outlined.Security
                            metadata?.versionConflict == VersionConflictStatus.UPGRADE -> Icons.Outlined.SystemUpdateAlt
                            else -> Icons.Rounded.Download
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(installLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                if (isInstalled) {
                    FilledTonalButton(
                        onClick = { onOpenInstalledApp(resolvedPackageName) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("apk_action_open")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open", maxLines = 1)
                    }
                } else {
                    OutlinedButton(
                        onClick = { onOpenInstalledApp(resolvedPackageName) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("apk_action_open")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open", maxLines = 1)
                    }
                }

                if (isEditMode) {
                    FilledTonalButton(
                        onClick = onToggleEditMode,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentWarning.copy(alpha = 0.22f),
                            contentColor = AccentWarning
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("apk_action_edit")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (hasPendingEdits) "Edit ($pendingEditCount)" else "Editing",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onToggleEditMode,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("apk_action_edit")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Edit", maxLines = 1)
                    }
                }
            }

            // Live PackageInstaller status / progress / confirmation / error banners
            InstallStatusBanner(
                state = installState,
                onRequestInstallPermission = onRequestInstallPermission,
                onNativeInstallClick = onNativeInstallClick,
                onOpenInstalledApp = onOpenInstalledApp,
                onOpenAppInfo = onOpenAppInfo,
                onUninstallApp = onUninstallApp,
                onRetryInstall = onInstallClick,
                onRetryInspect = onRetryInspect
            )
        }
    }
}

@Composable
private fun InstallStatusBanner(
    state: PackageInstallState,
    onRequestInstallPermission: () -> Unit,
    onNativeInstallClick: () -> Unit,
    onOpenInstalledApp: (String?) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onRetryInstall: () -> Unit,
    onRetryInspect: () -> Unit
) {
    when (state) {
        is PackageInstallState.NeedsInstallPermission -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AccentWarning.copy(alpha = 0.14f),
                border = BorderStroke(0.6.dp, AccentWarning.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_permission_banner")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Allow SLYDE to install unknown apps in Android Settings to continue.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onRequestInstallPermission) {
                            Text("Open Settings")
                        }
                        if (state.metadata.kind == PackageKind.APK) {
                            TextButton(onClick = onNativeInstallClick) {
                                Text("System Installer")
                            }
                        }
                    }
                }
            }
        }
        is PackageInstallState.Preparing -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_install_progress"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LinearProgressIndicator(
                    progress = { state.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        is PackageInstallState.Installing -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_install_progress"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LinearProgressIndicator(
                    progress = { state.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        is PackageInstallState.AwaitingSystemConfirmation -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Confirm installation of ${state.appName} in Android's system dialog.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        is PackageInstallState.Success -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AccentSuccess.copy(alpha = 0.14f),
                border = BorderStroke(0.6.dp, AccentSuccess.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_install_success_banner")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AccentSuccess, modifier = Modifier.size(18.dp))
                        Text(
                            text = state.summary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentSuccess
                        )
                    }
                    state.obbNote?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onOpenInstalledApp(state.packageName) }) {
                            Text("Open App")
                        }
                        if (state.packageName.isNotBlank()) {
                            TextButton(onClick = { onOpenAppInfo(state.packageName) }) {
                                Text("App Info")
                            }
                            TextButton(onClick = { onUninstallApp(state.packageName) }) {
                                Text("Uninstall", color = AccentDanger)
                            }
                        }
                    }
                }
            }
        }
        is PackageInstallState.Cancelled -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(state.message, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onRetryInstall) { Text("Retry") }
                }
            }
        }
        is PackageInstallState.Error -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AccentDanger.copy(alpha = 0.14f),
                border = BorderStroke(0.6.dp, AccentDanger.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_install_error_banner")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = AccentDanger, modifier = Modifier.size(18.dp))
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentDanger
                        )
                    }
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.canRetry) {
                            TextButton(onClick = { if (state.metadata != null) onRetryInstall() else onRetryInspect() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry")
                            }
                        }
                        if (state.metadata?.kind == PackageKind.APK) {
                            TextButton(onClick = onNativeInstallClick) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Native Installer")
                            }
                        }
                    }
                }
            }
        }
        PackageInstallState.Idle,
        is PackageInstallState.Inspecting,
        is PackageInstallState.Ready -> Unit
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.16f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun MetaChip(
    label: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(82.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
