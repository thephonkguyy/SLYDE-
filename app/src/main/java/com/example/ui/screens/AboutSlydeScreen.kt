package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.example.data.installer.AppUpdateState
import com.example.data.installer.GithubReleaseInfo
import java.io.File
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.slydeListItemMotion
import com.example.ui.components.slydePressScale
import com.example.ui.theme.LocalGlassTokens

const val DEVELOPER_INSTAGRAM_HANDLE = "@prrnnvhhh"
const val DEVELOPER_INSTAGRAM_URL =
    "https://www.instagram.com/prrnnvhhh?dmpr=MWxyNGt3aGk0d3hycw=="

/**
 * Safely opens the developer's Instagram profile using standard Android external-link handling.
 * Prefers the Instagram app when installed, then falls back to any available browser.
 */
fun openDeveloperInstagram(context: Context): Boolean {
    val profileUri = Uri.parse(DEVELOPER_INSTAGRAM_URL)
    val baseIntent = Intent(Intent.ACTION_VIEW, profileUri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    // Try standard VIEW intent (Android handles App Links / Instagram automatically).
    val openedDirect = runCatching {
        context.startActivity(baseIntent)
        true
    }.getOrElse { false }

    if (openedDirect) return true

    // Fallback via chooser if direct start was blocked or unresolved.
    return try {
        val chooser = Intent.createChooser(baseIntent, "Open Instagram profile").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }
}

private data class InstalledAppMeta(
    val versionName: String,
    val versionCode: Long,
    val buildType: String,
    val targetSdk: Int
)

private fun readInstalledAppMeta(context: Context): InstalledAppMeta {
    val pkgInfo = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
    }.getOrNull()

    val versionName = pkgInfo?.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
    val versionCode = if (pkgInfo != null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
    } else {
        BuildConfig.VERSION_CODE.toLong()
    }
    return InstalledAppMeta(
        versionName = versionName,
        versionCode = versionCode,
        buildType = BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() },
        targetSdk = context.applicationInfo?.targetSdkVersion ?: Build.VERSION.SDK_INT
    )
}

@Composable
fun AboutSlydeScreen(
    onBack: () -> Unit,
    updateState: AppUpdateState = AppUpdateState.Idle,
    onCheckForUpdates: () -> Unit = {},
    onDownloadUpdate: (GithubReleaseInfo) -> Unit = {},
    onInspectDownloadedApk: (File) -> Unit = {},
    onOpenInstagram: (() -> Unit)? = null,
    onOpenAppUpdates: (() -> Unit)? = null,
    onShowMessage: (String) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val listState = rememberLazyListState()
    val appMeta = remember(context) { readInstalledAppMeta(context) }
    val primary = MaterialTheme.colorScheme.primary

    val handleInstagramClick: () -> Unit = {
        if (onOpenInstagram != null) {
            onOpenInstagram()
        } else if (!openDeveloperInstagram(context)) {
            onShowMessage("No browser or Instagram app available to open the link.")
        }
    }

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("about_slyde_screen")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .align(Alignment.TopCenter)
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("about_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = "About SLYDE",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().testTag("about_list"),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Brand Hero Card
                        item(key = "about_hero") {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .slydeListItemMotion(listState, "about_hero"),
                                cornerRadius = 26.dp,
                                elevated = true,
                                accentGlow = primary,
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(Color.Black)
                                            .border(
                                                1.dp,
                                                Brush.linearGradient(
                                                    listOf(
                                                        primary.copy(alpha = 0.65f),
                                                        glass.glassBorderStrong
                                                    )
                                                ),
                                                RoundedCornerShape(24.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.slyde_fix_icon_1797687524052),
                                            contentDescription = "SLYDE logo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(24.dp))
                                        )
                                    }

                                    Text(
                                        text = "SLYDE",
                                        style = MaterialTheme.typography.headlineLarge.copy(
                                            letterSpacing = 4.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onBackground,
                                        textAlign = TextAlign.Center
                                    )

                                    Text(
                                        text = "Your media. Your space.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = primary,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center
                                    )

                                    Surface(
                                        shape = CircleShape,
                                        color = primary.copy(alpha = 0.14f),
                                        border = BorderStroke(0.75.dp, primary.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "Version ${appMeta.versionName} (${appMeta.versionCode}) • ${appMeta.buildType}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Overview & Build Info
                        item(key = "about_overview") {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .slydeListItemMotion(listState, "about_overview"),
                                cornerRadius = 22.dp
                            ) {
                                AboutSectionTitle(
                                    icon = Icons.Outlined.Info,
                                    title = "Overview"
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "SLYDE is a fast, local-first media and file workspace combining a full-screen gallery, video & audio player, folder explorer, Swipe Cleaner, Private Vault, and Device Monitor in one calm interface.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                HorizontalDivider(
                                    color = glass.glassBorder,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                                AboutMetaRow("App Version", appMeta.versionName)
                                AboutMetaRow("Build Number", appMeta.versionCode.toString())
                                AboutMetaRow("Build Type", appMeta.buildType)
                                AboutMetaRow("Target Android API", "API ${appMeta.targetSdk}")
                            }
                        }

                        // App Updates (Settings -> About -> App Updates)
                        if (onOpenAppUpdates != null) {
                            item(key = "about_app_updates") {
                                GlassCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("about_app_updates_card"),
                                    cornerRadius = 22.dp,
                                    onClick = onOpenAppUpdates
                                ) {
                                    AboutSectionTitle(
                                        icon = Icons.Outlined.Download,
                                        title = "App Updates"
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = when (updateState) {
                                            is AppUpdateState.UpdateAvailable -> "Update available: v${updateState.release.versionName}"
                                            is AppUpdateState.UpToDate -> "You're up to date (v${updateState.currentVersion})"
                                            is AppUpdateState.Checking -> "Checking GitHub Releases…"
                                            is AppUpdateState.ReadyToInstall -> "Verified update ready to install"
                                            else -> "Check GitHub Releases (thephonkguyy/SLYDE-) for verified updates."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = onOpenAppUpdates,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("about_open_app_updates_button")
                                    ) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Open App Updates")
                                    }
                                }
                            }
                        }

                        // Privacy & Local-First
                        item(key = "about_privacy") {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .slydeListItemMotion(listState, "about_privacy"),
                                cornerRadius = 22.dp
                            ) {
                                AboutSectionTitle(
                                    icon = Icons.Outlined.Shield,
                                    title = "Privacy & Local-First Design"
                                )
                                Spacer(Modifier.height(10.dp))
                                AboutHighlightRow(
                                    icon = Icons.Outlined.Lock,
                                    title = "No accounts. No uploads.",
                                    body = "Your files, preferences, swipe history, and Private Vault remain strictly on your device."
                                )
                                Spacer(Modifier.height(8.dp))
                                AboutHighlightRow(
                                    icon = Icons.Outlined.Shield,
                                    title = "Offline by default",
                                    body = "Media browsing, playback, cleanup, and system inspection work completely locally without cloud dependencies."
                                )
                            }
                        }

                        // Developer & Credits
                        item(key = "about_credits") {
                            val igInteraction = remember { MutableInteractionSource() }
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .slydeListItemMotion(listState, "about_credits")
                                    .testTag("about_developer_credits_card"),
                                cornerRadius = 24.dp,
                                elevated = true,
                                accentGlow = primary.copy(alpha = 0.7f)
                            ) {
                                AboutSectionTitle(
                                    icon = Icons.Outlined.Person,
                                    title = "Developer & Credits"
                                )
                                Spacer(Modifier.height(14.dp))

                                Text(
                                    text = "Created by",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Pranav",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(top = 2.dp)
                                )

                                HorizontalDivider(
                                    color = glass.glassBorder,
                                    modifier = Modifier.padding(vertical = 14.dp)
                                )

                                Text(
                                    text = "Developer Contact",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))

                                Button(
                                    onClick = handleInstagramClick,
                                    interactionSource = igInteraction,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .slydePressScale(igInteraction, isCard = false)
                                        .testTag("about_instagram_button")
                                ) {
                                    Text(
                                        text = "Instagram: $DEVELOPER_INSTAGRAM_HANDLE",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "Open Instagram profile",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Designed and developed with care.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        // Open-Source Acknowledgements
                        item(key = "about_licenses") {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .slydeListItemMotion(listState, "about_licenses"),
                                cornerRadius = 22.dp
                            ) {
                                AboutSectionTitle(
                                    icon = Icons.Outlined.Code,
                                    title = "Open-Source Acknowledgements"
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Built natively on Android with open-source components licensed under Apache 2.0:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                                val libraries = remember {
                                    listOf(
                                        "Kotlin & Kotlin Coroutines",
                                        "Jetpack Compose & Material 3",
                                        "AndroidX Navigation, Lifecycle & Biometric",
                                        "AndroidX Media3 (ExoPlayer & Session)",
                                        "AndroidX Room & DataStore Preferences",
                                        "Coil Image & Video Loader"
                                    )
                                }
                                libraries.forEach { lib ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = lib,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Apache 2.0",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSectionTitle(
    icon: ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AboutMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AboutHighlightRow(
    icon: ImageVector,
    title: String,
    body: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 2.dp).size(18.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
