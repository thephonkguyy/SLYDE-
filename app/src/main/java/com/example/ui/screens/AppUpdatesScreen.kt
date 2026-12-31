package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.installer.AppUpdateState
import com.example.data.installer.GithubReleaseInfo
import com.example.data.installer.GithubReleaseParser
import com.example.data.installer.GithubUpdateConfig
import com.example.data.installer.InstalledAppIdentity
import com.example.data.installer.UpdateCheckMetadata
import com.example.model.FileFormatUtils
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatCheckTimestamp(millis: Long): String {
    if (millis <= 0L) return "Never checked"
    val fmt = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault())
    return fmt.format(Date(millis))
}

@Composable
fun AppUpdatesScreen(
    installedIdentity: InstalledAppIdentity,
    updateState: AppUpdateState,
    metadata: UpdateCheckMetadata,
    onBack: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (GithubReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onInstallUpdate: (GithubReleaseInfo, File) -> Unit,
    onRequestInstallPermission: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val listState = rememberLazyListState()
    val glass = LocalGlassTokens.current

    fun openUrl(url: String) {
        if (!GithubUpdateConfig.isHttpsUrl(url)) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            onShowMessage("No browser available to open GitHub release.")
        }
    }

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("app_updates_screen")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("app_updates_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App Updates",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "GitHub Releases • ${GithubUpdateConfig.OWNER}/${GithubUpdateConfig.REPO}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("app_updates_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "update_status_card") {
                        UpdateStatusSummaryCard(
                            installed = installedIdentity,
                            state = updateState,
                            metadata = metadata,
                            onCheckForUpdates = onCheckForUpdates,
                            onDownloadUpdate = onDownloadUpdate,
                            onCancelDownload = onCancelDownload,
                            onRetryDownload = onRetryDownload,
                            onInstallUpdate = onInstallUpdate,
                            onRequestInstallPermission = onRequestInstallPermission,
                            onOpenReleaseUrl = ::openUrl
                        )
                    }

                    val activeRelease = when (updateState) {
                        is AppUpdateState.UpdateAvailable -> updateState.release
                        is AppUpdateState.Downloading -> updateState.release
                        is AppUpdateState.Verifying -> updateState.release
                        is AppUpdateState.ReadyToInstall -> updateState.release
                        is AppUpdateState.PermissionRequired -> updateState.release
                        is AppUpdateState.Installing -> updateState.release
                        is AppUpdateState.AwaitingUserConfirmation -> updateState.release
                        is AppUpdateState.InstallCancelled -> updateState.release
                        is AppUpdateState.InstallSucceeded -> updateState.release
                        is AppUpdateState.Error -> updateState.retryRelease
                        else -> null
                    }

                    val notesText = activeRelease?.releaseNotes
                        ?: (updateState as? AppUpdateState.UpToDate)?.releaseNotes
                        ?: metadata.lastKnownReleaseNotes
                    val notesVersion = activeRelease?.versionName
                        ?: (updateState as? AppUpdateState.UpToDate)?.latestVersion
                        ?: metadata.lastKnownVersionName
                    val notesDate = activeRelease?.publishedAt
                        ?: (updateState as? AppUpdateState.UpToDate)?.publishedAt
                        ?: metadata.lastKnownPublishedAt
                    val notesUrl = activeRelease?.htmlUrl
                        ?: (updateState as? AppUpdateState.UpToDate)?.htmlUrl
                        ?: GithubUpdateConfig.RELEASES_PAGE_URL

                    if (!notesText.isNullOrBlank()) {
                        item(key = "update_release_notes_card") {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_release_notes_card"),
                                cornerRadius = 22.dp
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (notesVersion != null) "Release Notes • v$notesVersion" else "Release Notes",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (!notesDate.isNullOrBlank()) {
                                            Text(
                                                text = GithubReleaseParser.formatPublishedDate(notesDate),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = glass.glassBorder)
                                    Text(
                                        text = notesText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = { openUrl(notesUrl) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("open_github_release_button")
                                    ) {
                                        Text("View on GitHub")
                                        Spacer(Modifier.width(6.dp))
                                        Icon(
                                            Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "update_security_card") {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Verified Offline-First Updates",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = "Updates are downloaded exclusively over HTTPS from ${GithubUpdateConfig.OWNER}/${GithubUpdateConfig.REPO} and verified for SHA-256 checksum, package name, higher versionCode, release build status, and matching signing certificate before Android asks for confirmation.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "All local file browsing, playback, cleanup, and Vault tools stay 100% functional without internet.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateStatusSummaryCard(
    installed: InstalledAppIdentity,
    state: AppUpdateState,
    metadata: UpdateCheckMetadata,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (GithubReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onInstallUpdate: (GithubReleaseInfo, File) -> Unit,
    onRequestInstallPermission: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit
) {
    val glass = LocalGlassTokens.current
    val primary = MaterialTheme.colorScheme.primary

    val (statusLabel, statusTint, statusIcon) = when (state) {
        AppUpdateState.Idle -> Triple("Ready to check", MaterialTheme.colorScheme.onSurfaceVariant, Icons.Outlined.SystemUpdate)
        AppUpdateState.Checking -> Triple("Checking GitHub Releases…", primary, Icons.Outlined.Refresh)
        is AppUpdateState.NoReleasePublished -> Triple("No published release yet", MaterialTheme.colorScheme.onSurfaceVariant, Icons.Outlined.SystemUpdate)
        is AppUpdateState.UpToDate -> Triple("You're up to date", AccentSuccess, Icons.Outlined.CheckCircle)
        is AppUpdateState.UpdateAvailable -> Triple("Update available", primary, Icons.Outlined.Download)
        is AppUpdateState.Downloading -> Triple("Downloading update…", primary, Icons.Outlined.Download)
        is AppUpdateState.Verifying -> Triple("Verifying update…", primary, Icons.Outlined.VerifiedUser)
        is AppUpdateState.ReadyToInstall -> Triple("Verified & ready to install", AccentSuccess, Icons.Outlined.VerifiedUser)
        is AppUpdateState.PermissionRequired -> Triple("Permission required", AccentWarning, Icons.Outlined.InstallMobile)
        is AppUpdateState.Installing -> Triple("Preparing Android installer…", primary, Icons.Outlined.InstallMobile)
        is AppUpdateState.AwaitingUserConfirmation -> Triple("Waiting for confirmation…", primary, Icons.Outlined.InstallMobile)
        is AppUpdateState.InstallSucceeded -> Triple("Update installed", AccentSuccess, Icons.Outlined.CheckCircle)
        is AppUpdateState.InstallCancelled -> Triple("Installation cancelled", AccentWarning, Icons.Outlined.ErrorOutline)
        is AppUpdateState.Error -> Triple(
            if (state.isOffline) "Offline" else "Update error",
            if (state.isOffline) AccentWarning else AccentDanger,
            if (state.isOffline) Icons.Outlined.CloudOff else Icons.Outlined.ErrorOutline
        )
    }

    val latestVersionDisplay = remember(state, metadata) {
        when (state) {
            is AppUpdateState.UpdateAvailable -> "v${state.release.versionName} (${state.release.versionCode})"
            is AppUpdateState.Downloading -> "v${state.release.versionName} (${state.release.versionCode})"
            is AppUpdateState.Verifying -> "v${state.release.versionName} (${state.release.versionCode})"
            is AppUpdateState.ReadyToInstall -> "v${state.release.versionName} (${state.verifiedVersionCode})"
            is AppUpdateState.PermissionRequired -> "v${state.release.versionName} (${state.release.versionCode})"
            is AppUpdateState.Installing -> "v${state.release.versionName} (${state.release.versionCode})"
            is AppUpdateState.AwaitingUserConfirmation -> "v${state.release.versionName} (${state.release.versionCode})"
            is AppUpdateState.InstallCancelled -> "v${state.release.versionName} (${state.release.versionCode})"
            is AppUpdateState.InstallSucceeded -> "v${state.release.versionName} (${state.release.versionCode})"
            is AppUpdateState.UpToDate -> state.latestVersion?.let { v ->
                if ((state.latestVersionCode ?: 0L) > 0L) "v$v (${state.latestVersionCode})" else "v$v"
            } ?: "v${state.currentVersion}"
            is AppUpdateState.NoReleasePublished -> "None published"
            else -> metadata.lastKnownVersionName?.let { v ->
                if (metadata.lastKnownVersionCode > 0L) "v$v (${metadata.lastKnownVersionCode})" else "v$v"
            } ?: "Not checked yet"
        }
    }

    val releaseDateDisplay = when (state) {
        is AppUpdateState.UpdateAvailable -> GithubReleaseParser.formatPublishedDate(state.release.publishedAt)
        is AppUpdateState.Downloading -> GithubReleaseParser.formatPublishedDate(state.release.publishedAt)
        is AppUpdateState.ReadyToInstall -> GithubReleaseParser.formatPublishedDate(state.release.publishedAt)
        is AppUpdateState.PermissionRequired -> GithubReleaseParser.formatPublishedDate(state.release.publishedAt)
        is AppUpdateState.InstallCancelled -> GithubReleaseParser.formatPublishedDate(state.release.publishedAt)
        is AppUpdateState.UpToDate -> GithubReleaseParser.formatPublishedDate(state.publishedAt)
        else -> GithubReleaseParser.formatPublishedDate(metadata.lastKnownPublishedAt)
    }

    val sizeBytes = when (state) {
        is AppUpdateState.UpdateAvailable -> state.release.fileSize
        is AppUpdateState.Downloading -> state.totalBytes.takeIf { it > 0L } ?: state.release.fileSize
        is AppUpdateState.ReadyToInstall -> state.apkFile.length().takeIf { it > 0L } ?: state.release.fileSize
        is AppUpdateState.PermissionRequired -> state.apkFile.length().takeIf { it > 0L } ?: state.release.fileSize
        is AppUpdateState.InstallCancelled -> state.apkFile.length().takeIf { it > 0L } ?: state.release.fileSize
        else -> metadata.lastKnownFileSize
    }

    val lastCheckedMillis = when (state) {
        is AppUpdateState.NoReleasePublished -> state.lastCheckedMillis
        is AppUpdateState.UpToDate -> state.lastCheckedMillis
        is AppUpdateState.UpdateAvailable -> state.lastCheckedMillis
        is AppUpdateState.Error -> state.lastCheckedMillis.takeIf { it > 0L } ?: metadata.lastCheckedMillis
        else -> metadata.lastCheckedMillis
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("update_status_card"),
        cornerRadius = 24.dp,
        elevated = true,
        accentGlow = statusTint.copy(alpha = 0.35f)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = statusTint.copy(alpha = 0.14f),
                    border = BorderStroke(0.75.dp, statusTint.copy(alpha = 0.4f))
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusTint,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = statusTint,
                        modifier = Modifier.testTag("update_status_label")
                    )
                    Text(
                        text = when (state) {
                            is AppUpdateState.Error -> state.message
                            is AppUpdateState.Verifying -> state.stepLabel
                            is AppUpdateState.PermissionRequired -> state.message
                            is AppUpdateState.InstallSucceeded -> state.message
                            is AppUpdateState.InstallCancelled -> state.message
                            is AppUpdateState.NoReleasePublished -> "No stable release has been published to GitHub yet."
                            is AppUpdateState.AwaitingUserConfirmation -> "Confirm the update in Android's installer dialog."
                            is AppUpdateState.ReadyToInstall -> "Checksum and signing certificate verified."
                            else -> "Official builds from GitHub Releases"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = glass.glassBorder)

            UpdateMetaRow("Installed Version", "v${installed.versionName} (${installed.versionCode})")
            UpdateMetaRow("Latest Version", latestVersionDisplay)
            UpdateMetaRow("Release Date", releaseDateDisplay)
            UpdateMetaRow(
                "Download Size",
                if (sizeBytes > 0L) FileFormatUtils.formatBytes(sizeBytes) else "—"
            )
            UpdateMetaRow("Last Checked", formatCheckTimestamp(lastCheckedMillis))
            UpdateMetaRow("Package", installed.packageName)

            if (state is AppUpdateState.Downloading) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { state.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_download_progress")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val pct = (state.progressFraction * 100f).toInt().coerceIn(0, 100)
                        Text(
                            text = "$pct% • ${FileFormatUtils.formatBytes(state.downloadedBytes)}" +
                                if (state.totalBytes > 0L) " / ${FileFormatUtils.formatBytes(state.totalBytes)}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = state.speedText,
                            style = MaterialTheme.typography.labelSmall,
                            color = primary
                        )
                    }
                }
            }

            if (state is AppUpdateState.Checking || state is AppUpdateState.Verifying || state is AppUpdateState.Installing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = when (state) {
                            AppUpdateState.Checking -> "Contacting GitHub…"
                            is AppUpdateState.Verifying -> "Verifying integrity…"
                            else -> "Starting installer…"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (state is AppUpdateState.ReadyToInstall && state.verifiedSha256.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AccentSuccess.copy(alpha = 0.12f),
                    border = BorderStroke(0.75.dp, AccentSuccess.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Verified SHA-256 & Signing Certificate",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentSuccess
                        )
                        Text(
                            text = "${state.verifiedSha256.take(16)}…${state.verifiedSha256.takeLast(12)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            // Primary contextual actions
            when (state) {
                is AppUpdateState.UpdateAvailable -> {
                    if (state.release.hasDownloadableApk) {
                        Button(
                            onClick = { onDownloadUpdate(state.release) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("download_update_button")
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download Update")
                        }
                    } else {
                        Button(
                            onClick = { onOpenReleaseUrl(state.release.htmlUrl) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (state.release.isSplitArchive) "Open Split Release on GitHub"
                                else "Open Release on GitHub"
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                is AppUpdateState.Downloading -> {
                    OutlinedButton(
                        onClick = onCancelDownload,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cancel_download_button")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Cancel Download")
                    }
                }
                is AppUpdateState.ReadyToInstall -> {
                    Button(
                        onClick = { onInstallUpdate(state.release, state.apkFile) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentSuccess),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("install_update_button")
                    ) {
                        Icon(Icons.Outlined.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Install Update")
                    }
                }
                is AppUpdateState.InstallCancelled -> {
                    Button(
                        onClick = { onInstallUpdate(state.release, state.apkFile) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("install_update_button")
                    ) {
                        Icon(Icons.Outlined.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Install Update")
                    }
                }
                is AppUpdateState.PermissionRequired -> {
                    Button(
                        onClick = onRequestInstallPermission,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("allow_unknown_apps_button")
                    ) {
                        Icon(Icons.Outlined.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Allow Installing Updates")
                    }
                }
                is AppUpdateState.Error -> {
                    if (state.retryRelease != null) {
                        Button(
                            onClick = onRetryDownload,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("retry_download_button")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Retry Download")
                        }
                    }
                }
                else -> Unit
            }

            if (state !is AppUpdateState.Downloading && state !is AppUpdateState.Checking && state !is AppUpdateState.Verifying) {
                OutlinedButton(
                    onClick = onCheckForUpdates,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("check_for_updates_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Check for Updates")
                }
            }
        }
    }
}

@Composable
private fun UpdateMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
