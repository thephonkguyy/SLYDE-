package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import com.example.data.local.SavedFolderEntity
import com.example.data.system.DisplayRefreshRateHelper
import com.example.model.AccentPreset
import com.example.model.AnimationIntensity
import com.example.model.AppSettings
import com.example.model.CardDensity
import com.example.model.FileFormatUtils
import com.example.model.GlassIntensity
import com.example.model.LandingTab
import com.example.model.MotionPerformanceMode
import com.example.model.SortOption
import com.example.model.StoragePermissionsState
import com.example.model.StorageStats
import com.example.model.SwipeFilterCategory
import com.example.model.SwipeSensitivity
import com.example.model.SwipeSortOption
import com.example.model.ThemeMode
import com.example.model.VaultAccessMethod
import com.example.model.ViewLayout
import com.example.ui.components.GlassCard
import com.example.ui.components.LocalSlydeMotion
import com.example.ui.components.ObsidianSegmentedControl
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.TitaniumSilver

private val PLAYBACK_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)

private fun formatSpeedLabel(speed: Float): String {
    return if (speed % 1f == 0f) "${speed.toInt()}.0x" else "${speed}x"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    permissions: StoragePermissionsState,
    stats: StorageStats,
    savedFolders: List<SavedFolderEntity>,
    thumbnailCacheBytes: Long,
    contentPadding: PaddingValues,
    // Appearance
    onThemeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentPreset) -> Unit,
    onGlassIntensityChange: (GlassIntensity) -> Unit,
    onLiquidGlassChange: (Boolean) -> Unit = {},
    onCardDensityChange: (CardDensity) -> Unit,
    onGridColumnsChange: (Int) -> Unit,
    onLayoutChange: (ViewLayout) -> Unit,
    onSortChange: (SortOption) -> Unit,
    // General & Motion
    onHapticChange: (Boolean) -> Unit,
    onAnimationsChange: (Boolean) -> Unit,
    onAnimationIntensityChange: (AnimationIntensity) -> Unit = {},
    onMotionPerformanceModeChange: (MotionPerformanceMode) -> Unit = {},
    onLandingTabChange: (LandingTab) -> Unit,
    onConfirmExitCleanupChange: (Boolean) -> Unit,
    // Cleaner
    onDefaultSwipeCategoryChange: (SwipeFilterCategory) -> Unit,
    onDefaultSwipeSortChange: (SwipeSortOption) -> Unit,
    onSwipeSensitivityChange: (SwipeSensitivity) -> Unit,
    onShowSwipeSizeChange: (Boolean) -> Unit,
    onShowSwipeMetadataChange: (Boolean) -> Unit,
    onSkipReviewedChange: (Boolean) -> Unit,
    onEnableSwipeUndoChange: (Boolean) -> Unit,
    onOpenSwipeCleaner: () -> Unit,
    onResetSwipeSession: () -> Unit,
    onOpenBin: () -> Unit,
    // Deletion
    onConfirmBeforeDeleteChange: (Boolean) -> Unit,
    onPreferTrashChange: (Boolean) -> Unit,
    onWarnLargeDeleteChange: (Boolean) -> Unit,
    onPermanentWarningChange: (Boolean) -> Unit,
    // Video & Media Player
    onPlaybackSpeedChange: (Float) -> Unit,
    onAutoRotateChange: (Boolean) -> Unit,
    onRememberPositionChange: (Boolean) -> Unit,
    onKeepScreenAwakeChange: (Boolean) -> Unit,
    onPreferSubtitlesChange: (Boolean) -> Unit,
    onGestureControlsChange: (Boolean) -> Unit,
    onBackgroundAudioChange: (Boolean) -> Unit = {},
    onVideoBackgroundAudioChange: (Boolean) -> Unit = {},
    onTrackHistoryChange: (Boolean) -> Unit = {},
    onClearPlaybackHistory: () -> Unit = {},
    // Files
    onShowHiddenFilesChange: (Boolean) -> Unit,
    onShowFileExtensionsChange: (Boolean) -> Unit,
    onConfirmBeforeRenameChange: (Boolean) -> Unit,
    // Storage Visibility
    onHideHiddenFilesChange: (Boolean) -> Unit = { onShowHiddenFilesChange(!it) },
    onHideSystemFoldersChange: (Boolean) -> Unit = {},
    onHideAppPrivateDirsChange: (Boolean) -> Unit = {},
    onHideCacheDirsChange: (Boolean) -> Unit = {},
    onShowProtectedLocationsChange: (Boolean) -> Unit = {},
    // Storage
    onRequestPermissions: () -> Unit,
    onOpenAllFilesAccess: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onAddSafFolder: () -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    onRefreshIndex: () -> Unit,
    onClearThumbnailCache: () -> Unit,
    // Private Vault
    vaultUnlocked: Boolean = false,
    onVaultAccessMethodChange: (VaultAccessMethod) -> Unit = {},
    onOpenVault: () -> Unit = {},
    onOpenVaultSettings: () -> Unit = {},
    // Notifications
    notificationsEnabled: Boolean = true,
    unreadNotificationsCount: Int = 0,
    onOpenNotifications: () -> Unit = {},
    onOpenNotificationHistory: () -> Unit = {},
    // Device Monitor
    onOpenDeviceMonitor: () -> Unit = {},
    // App Manager, Clipboard, Converter, Automation
    onOpenAppManager: () -> Unit = {},
    onOpenClipboardManager: () -> Unit = {},
    onOpenFileConverter: () -> Unit = {},
    onOpenAutomationCenter: () -> Unit = {},
    // About SLYDE & Credits
    onOpenAbout: () -> Unit = {},
    // Tutorial
    onShowTutorialAgain: () -> Unit = {}
) {
    val glass = LocalGlassTokens.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val displayInfo = remember(context) { DisplayRefreshRateHelper.queryDisplayInfo(context) }

    var expandAppearance by remember { mutableStateOf(true) }
    var expandMotion by remember { mutableStateOf(false) }
    var expandGeneral by remember { mutableStateOf(false) }
    var expandCleaner by remember { mutableStateOf(false) }
    var expandDeletion by remember { mutableStateOf(false) }
    var expandGallery by remember { mutableStateOf(false) }
    var expandVideo by remember { mutableStateOf(false) }
    var expandFiles by remember { mutableStateOf(false) }
    var expandStorageVisibility by remember { mutableStateOf(false) }
    var expandPrivateVault by remember { mutableStateOf(false) }
    var expandStorage by remember { mutableStateOf(false) }
    var expandPrivacy by remember { mutableStateOf(false) }
    var expandAbout by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("settings_screen"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 116.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Settings",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "SLYDE configuration • 100% local & offline",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                var headerTapMs by remember { mutableStateOf(0L) }
                GlassCard(
                    cornerRadius = 20.dp,
                    elevated = true,
                    contentPadding = PaddingValues(14.dp),
                    onClick = if (settings.vaultAccessMethod == VaultAccessMethod.DOUBLE_TAP_SETTINGS_HEADER) {
                        {
                            val now = System.currentTimeMillis()
                            if (now - headerTapMs in 1L..500L) {
                                headerTapMs = 0L
                                onOpenVault()
                            } else {
                                headerTapMs = now
                            }
                        }
                    } else null
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "SLYDE",
                            style = MaterialTheme.typography.titleMedium.copy(
                                letterSpacing = 1.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // NOTIFICATIONS
        item {
            GlassCard(cornerRadius = 22.dp, contentPadding = PaddingValues(0.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onOpenNotifications)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("settings_notifications_entry"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Notifications",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (notificationsEnabled) {
                                "Smart storage, Trash, Vault & history controls"
                            } else {
                                "Optional alerts paused"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (unreadNotificationsCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = if (unreadNotificationsCount > 99) "99+" else unreadNotificationsCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open notifications",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // APPEARANCE
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.Palette,
                title = "Appearance",
                subtitle = "${settings.themeMode.label} • ${settings.accentPreset.label} • ${settings.glassIntensity.label}",
                expanded = expandAppearance,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandAppearance = !expandAppearance }
            ) {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val modes = ThemeMode.entries
                ObsidianSegmentedControl(
                    options = modes.map { it.label },
                    selectedIndex = modes.indexOf(settings.themeMode).coerceAtLeast(0),
                    onSelect = { onThemeChange(modes[it]) },
                    modifier = Modifier.testTag("theme_segmented_control")
                )

                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = glass.glassBorder)
                Text("Accent Color", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccentPreset.entries.forEach { preset ->
                        val color = when (preset) {
                            AccentPreset.BLUE -> ElectricBlue
                            AccentPreset.VIOLET -> ElectricViolet
                            AccentPreset.GREEN -> EmeraldGreen
                            AccentPreset.TITANIUM -> TitaniumSilver
                        }
                        val selected = settings.accentPreset == preset
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) color.copy(alpha = 0.16f) else glass.glassSurfaceSecondary,
                            border = BorderStroke(if (selected) 1.dp else 0.75.dp, if (selected) color.copy(alpha = 0.65f) else glass.glassBorder),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onAccentChange(preset) }
                                .testTag("accent_chip_${preset.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(if (selected) 2.dp else 0.dp, if (selected) Color.White.copy(alpha = 0.85f) else Color.Transparent, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(
                                    preset.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = glass.glassBorder)
                Text("Glass Intensity", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val intensities = GlassIntensity.entries
                ObsidianSegmentedControl(
                    options = intensities.map { it.label },
                    selectedIndex = intensities.indexOf(settings.glassIntensity).coerceAtLeast(0),
                    onSelect = { onGlassIntensityChange(intensities[it]) }
                )

                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                SettingsToggleRow(
                    title = "Liquid Glass",
                    subtitle = "Enable interactive magnification and liquid refraction effects.",
                    checked = settings.liquidGlassEnabled,
                    onCheckedChange = onLiquidGlassChange,
                    modifier = Modifier.testTag("liquid_glass_toggle")
                )

                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = glass.glassBorder)
                Text("Card Density", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val densities = CardDensity.entries
                ObsidianSegmentedControl(
                    options = densities.map { it.label },
                    selectedIndex = densities.indexOf(settings.cardDensity).coerceAtLeast(0),
                    onSelect = { onCardDensityChange(densities[it]) }
                )
            }
        }

        // MOTION & PERFORMANCE
        item(key = "settings_motion") {
            ExpandableSettingsSection(
                icon = Icons.Outlined.Speed,
                title = "Motion & Performance",
                subtitle = "${settings.animationIntensity.label} • ${settings.motionPerformanceMode.shortLabel} • Display ${displayInfo.activeLabel}",
                expanded = expandMotion,
                animationsEnabled = settings.animationsEnabled,
                modifier = Modifier
                    .slydeListItemMotion(listState, "settings_motion")
                    .testTag("settings_motion_section"),
                onToggle = { expandMotion = !expandMotion }
            ) {
                // Real display capability readout
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = glass.glassSurfaceSecondary,
                    border = BorderStroke(0.75.dp, glass.glassBorder),
                    modifier = Modifier.fillMaxWidth().testTag("motion_display_info_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Display Refresh Rate",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Active ${displayInfo.activeLabel} • Max ${displayInfo.maxLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Supported: ${displayInfo.supportedSummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = DisplayRefreshRateHelper.describeEffectiveBehavior(
                                settings.motionPerformanceMode,
                                displayInfo
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Animation Intensity", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                val intensityOptions = AnimationIntensity.entries
                ObsidianSegmentedControl(
                    options = intensityOptions.map { it.label },
                    selectedIndex = intensityOptions.indexOf(settings.animationIntensity).coerceAtLeast(0),
                    onSelect = { onAnimationIntensityChange(intensityOptions[it]) },
                    modifier = Modifier.testTag("animation_intensity_control")
                )
                Text(
                    text = settings.animationIntensity.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )

                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = glass.glassBorder)
                Text("Performance Mode", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MotionPerformanceMode.entries.forEach { mode ->
                        val selected = settings.motionPerformanceMode == mode
                        val isUnavailableHighRefresh =
                            mode == MotionPerformanceMode.HIGH_REFRESH && !displayInfo.supportsHighRefresh
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassSurfaceSecondary,
                            border = BorderStroke(
                                width = if (selected) 1.dp else 0.75.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else glass.glassBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onMotionPerformanceModeChange(mode) }
                                .testTag("motion_mode_${mode.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (isUnavailableHighRefresh) {
                                            "Your display currently reports max ${displayInfo.maxLabel}"
                                        } else {
                                            mode.description
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // GENERAL
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.Tune,
                title = "General",
                subtitle = "Start on ${settings.defaultLandingTab.label} • Haptics ${if (settings.hapticFeedbackEnabled) "On" else "Off"}",
                expanded = expandGeneral,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandGeneral = !expandGeneral }
            ) {
                Text("Default Landing Page", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val tabs = LandingTab.entries
                ObsidianSegmentedControl(
                    options = tabs.map { it.label },
                    selectedIndex = tabs.indexOf(settings.defaultLandingTab).coerceAtLeast(0),
                    onSelect = { onLandingTabChange(tabs[it]) }
                )
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                SettingsToggleRow("Haptic feedback", "Subtle tactile feedback on swipes and actions", settings.hapticFeedbackEnabled, onHapticChange)
                SettingsToggleRow("Smooth animations", "Spring transitions and animated tab pills", settings.animationsEnabled, onAnimationsChange)
                SettingsToggleRow("Confirm before exiting cleanup", "Prompt when leaving an active swipe session", settings.confirmExitCleanup, onConfirmExitCleanupChange)
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                SettingsActionRow(
                    icon = Icons.Outlined.HelpOutline,
                    title = "Show tutorial again",
                    subtitle = "Take another look at how SLYDE works.",
                    showChevron = true,
                    onClick = onShowTutorialAgain
                )
            }
        }

        // CLEANER
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.AutoAwesome,
                title = "Swipe Cleaner",
                subtitle = "Sensitivity: ${settings.swipeSensitivity.label} • ${settings.defaultSwipeSort.label}",
                expanded = expandCleaner,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandCleaner = !expandCleaner }
            ) {
                Text("Swipe Sensitivity", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                val sens = SwipeSensitivity.entries
                ObsidianSegmentedControl(
                    options = sens.map { it.label },
                    selectedIndex = sens.indexOf(settings.swipeSensitivity).coerceAtLeast(0),
                    onSelect = { onSwipeSensitivityChange(sens[it]) }
                )
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                Text("Default Review Sort", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SwipeSortOption.entries.forEach { sort ->
                        FilterChip(
                            selected = settings.defaultSwipeSort == sort,
                            onClick = { onDefaultSwipeSortChange(sort) },
                            label = { Text(sort.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                Text("Default Category", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SwipeFilterCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = settings.defaultSwipeCategoryName == cat.name,
                            onClick = { onDefaultSwipeCategoryChange(cat) },
                            label = { Text(cat.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                SettingsToggleRow("Skip previously reviewed files", "Hide files you already kept or sent to Trash", settings.skipReviewedFiles, onSkipReviewedChange)
                SettingsToggleRow("Enable Undo button", "Allow reversing the last swipe decision", settings.enableSwipeUndo, onEnableSwipeUndoChange)
                SettingsToggleRow("Show file size on cards", "Display byte size badge during review", settings.showSwipeFileSize, onShowSwipeSizeChange)
                SettingsToggleRow("Show preview metadata", "Display resolution, duration, and date", settings.showSwipeMetadata, onShowSwipeMetadataChange)
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = glass.glassBorder)
                SettingsActionRow(Icons.Outlined.AutoAwesome, "Open Swipe Cleaner", "Continue reviewing local files", true, onOpenSwipeCleaner)
                SettingsActionRow(Icons.Outlined.AutoDelete, "Open Trash", "Review Pending Trash, Keep & Deleted", true, onOpenBin)
                SettingsActionRow(Icons.Outlined.RestartAlt, "Reset review session", "Make previously kept files reviewable again", false, onResetSwipeSession)
            }
        }

        // DELETION
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.DeleteOutline,
                title = "Deletion & Trash",
                subtitle = "Confirmation ${if (settings.confirmBeforeDelete) "On" else "Off"} • Trash default",
                expanded = expandDeletion,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandDeletion = !expandDeletion }
            ) {
                SettingsToggleRow("Require confirmation", "Review file count, size, and breakdown before deleting", settings.confirmBeforeDelete, onConfirmBeforeDeleteChange)
                SettingsToggleRow("Default to Trash", "Prefer reversible deletion where Android permits", settings.preferTrashOverPermanent, onPreferTrashChange)
                SettingsToggleRow("Warn about large files", "Highlight files over 50 MB before removal", settings.warnLargeFileDelete, onWarnLargeDeleteChange)
                SettingsToggleRow("Permanent deletion warnings", "Show irreversible warning before permanent delete", settings.showPermanentDeleteWarning, onPermanentWarningChange)
            }
        }

        // GALLERY
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.PhotoLibrary,
                title = "Media Gallery",
                subtitle = "${settings.gridColumns} columns • ${settings.defaultLayout.label} • ${settings.defaultSort.label}",
                expanded = expandGallery,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandGallery = !expandGallery }
            ) {
                Text("Default Grid Size", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                ObsidianSegmentedControl(
                    options = listOf("2 cols", "3 cols", "4 cols"),
                    selectedIndex = (settings.gridColumns - 2).coerceIn(0, 2),
                    onSelect = { onGridColumnsChange(it + 2) }
                )
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                Text("Default Layout", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ViewLayout.entries.forEach { layout ->
                        FilterChip(
                            selected = settings.defaultLayout == layout,
                            onClick = { onLayoutChange(layout) },
                            label = { Text(layout.label, maxLines = 1) }
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                Text("Default Sorting", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SortOption.entries.forEach { sort ->
                        FilterChip(
                            selected = settings.defaultSort == sort,
                            onClick = { onSortChange(sort) },
                            label = { Text(sort.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        }

        // VIDEO & MEDIA PLAYER
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.VideoLibrary,
                title = "Media Player",
                subtitle = "${formatSpeedLabel(settings.defaultPlaybackSpeed)} • Resume ${if (settings.rememberPlaybackPosition) "On" else "Off"}",
                expanded = expandVideo,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandVideo = !expandVideo }
            ) {
                PlaybackSpeedSelector(
                    selectedSpeed = settings.defaultPlaybackSpeed,
                    animationsEnabled = settings.animationsEnabled,
                    onSpeedSelected = onPlaybackSpeedChange
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = glass.glassBorder)
                SettingsToggleRow("Remember playback position", "Resume videos & audio where you left off", settings.rememberPlaybackPosition, onRememberPositionChange)
                SettingsToggleRow("Track playback & recent history", "Record recently opened files and resume progress", settings.trackPlaybackHistory, onTrackHistoryChange)
                SettingsToggleRow("Background audio playback", "Keep music playing with lock-screen & notification controls", settings.backgroundAudioPlayback, onBackgroundAudioChange)
                SettingsToggleRow("Play video audio in background", "Allow video sound to continue when leaving the player", settings.videoBackgroundAudio, onVideoBackgroundAudioChange)
                SettingsToggleRow("Keep screen awake", "Prevent display timeout during video playback", settings.keepScreenAwakeVideo, onKeepScreenAwakeChange)
                SettingsToggleRow("Auto-rotate video player", "Switch to landscape orientation automatically", settings.autoRotateVideo, onAutoRotateChange)
                SettingsToggleRow("Prefer subtitles", "Enable embedded subtitles when available", settings.preferSubtitles, onPreferSubtitlesChange)
                SettingsToggleRow("Swipe gesture controls", "Vertical drag for brightness (left) and volume (right)", settings.videoGestureControls, onGestureControlsChange)
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = glass.glassBorder)
                SettingsActionRow(
                    icon = Icons.Outlined.DeleteOutline,
                    title = "Clear playback & recent history",
                    subtitle = "Reset saved resume positions and recent media log",
                    showChevron = false,
                    onClick = onClearPlaybackHistory
                )
            }
        }

        // FILES
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.Folder,
                title = "File Explorer",
                subtitle = "Extensions ${if (settings.showFileExtensions) "Shown" else "Hidden"} • Hidden files ${if (settings.showHiddenFiles) "On" else "Off"}",
                expanded = expandFiles,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandFiles = !expandFiles }
            ) {
                SettingsToggleRow("Show hidden files", "Display dotfiles when directory permissions allow", settings.showHiddenFiles, onShowHiddenFilesChange)
                SettingsToggleRow("Show file extensions", "Always display .pdf, .mov, .jpg, .zip extensions", settings.showFileExtensions, onShowFileExtensionsChange)
                SettingsToggleRow("Confirm before renaming", "Prompt with rename preview before committing", settings.confirmBeforeRename, onConfirmBeforeRenameChange)
            }
        }

        // STORAGE VISIBILITY
        item {
            val vis = settings.storageVisibility
            ExpandableSettingsSection(
                icon = Icons.Outlined.Lock,
                title = "Storage Visibility",
                subtitle = if (vis.showProtectedLocations) "Protected paths visible (read-only)" else "System, Android/data, cache & hidden protected",
                expanded = expandStorageVisibility,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandStorageVisibility = !expandStorageVisibility }
            ) {
                SettingsToggleRow(
                    "Hide hidden files",
                    "Exclude dotfiles and dot-folders from browsing and Swipe Cleaner",
                    vis.hideHiddenFiles,
                    onHideHiddenFilesChange
                )
                SettingsToggleRow(
                    "Hide system-related folders",
                    "Hide Android system and OS-managed directories",
                    vis.hideSystemFolders,
                    onHideSystemFoldersChange
                )
                SettingsToggleRow(
                    "Hide application-private directories",
                    "Hide Android/data, Android/obb, and app-private paths",
                    vis.hideAppPrivateDirs,
                    onHideAppPrivateDirsChange
                )
                SettingsToggleRow(
                    "Hide temporary folders",
                    "Hide thumbnail and temporary app folders",
                    vis.hideCacheDirs,
                    onHideCacheDirsChange
                )
                SettingsToggleRow(
                    "Show protected locations",
                    "View restricted folders as read-only where allowed",
                    vis.showProtectedLocations,
                    onShowProtectedLocationsChange
                )
            }
        }

        // PRIVATE VAULT
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.Lock,
                title = "Private Vault",
                subtitle = if (vaultUnlocked) "Unlocked • Tap to open" else "Hidden from Home • ${settings.vaultAccessMethod.label}",
                expanded = expandPrivateVault,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandPrivateVault = !expandPrivateVault }
            ) {
                Text(
                    text = "Private access method",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Private Vault is hidden from your Home screen. Pick how you want to open it — unlocking always requires your password, PIN, or fingerprint.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VaultAccessMethod.entries.forEach { method ->
                        FilterChip(
                            selected = settings.vaultAccessMethod == method,
                            onClick = { onVaultAccessMethodChange(method) },
                            label = { Text(method.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            ),
                            modifier = Modifier.testTag("vault_access_${method.name.lowercase()}")
                        )
                    }
                }
                Text(
                    text = settings.vaultAccessMethod.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = glass.glassBorder)
                SettingsActionRow(
                    icon = Icons.Outlined.Lock,
                    title = "Open Private Vault",
                    subtitle = if (vaultUnlocked) "View your private files and Vault settings" else "Unlock to view private files and Vault settings",
                    showChevron = true,
                    onClick = onOpenVault
                )
            }
        }

        // STORAGE
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.Storage,
                title = "Storage & Temporary Files",
                subtitle = "${FileFormatUtils.formatBytes(stats.usedBytes)} / ${FileFormatUtils.formatBytes(stats.totalBytes)} • Temp ${FileFormatUtils.formatBytes(thumbnailCacheBytes)}",
                expanded = expandStorage,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandStorage = !expandStorage }
            ) {
                PermissionStatusRow(
                    title = "Photos, videos & music access",
                    granted = permissions.hasFullMediaAccess,
                    actionLabel = if (permissions.hasFullMediaAccess) "Manage" else "Allow",
                    onClick = if (permissions.hasFullMediaAccess) onOpenAppSettings else onRequestPermissions
                )
                if (permissions.isAndroid11OrNewer) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = glass.glassBorder)
                    PermissionStatusRow(
                        title = "All Files Access",
                        granted = permissions.hasAllFilesAccess,
                        actionLabel = if (permissions.hasAllFilesAccess) "Manage" else "Turn on",
                        onClick = onOpenAllFilesAccess
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = glass.glassBorder)
                SettingsActionRow(Icons.Outlined.Refresh, "Refresh your files", "Find new files and update storage info", false, onRefreshIndex)
                SettingsActionRow(
                    Icons.Outlined.CleaningServices,
                    "Clear temporary files",
                    "Currently using ${FileFormatUtils.formatBytes(thumbnailCacheBytes)} of preview space",
                    false,
                    onClearThumbnailCache
                )
                SettingsActionRow(
                    Icons.Outlined.Memory,
                    "Device Monitor",
                    "Inspect live RAM, CPU, SLYDE app memory & hardware",
                    true,
                    onOpenDeviceMonitor
                )
                SettingsActionRow(Icons.Outlined.CreateNewFolder, "Add folder", "Allow access to a specific folder", false, onAddSafFolder)
                if (savedFolders.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = glass.glassBorder)
                    Text("Saved Folders", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    savedFolders.forEach { folder ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(folder.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { onRemoveSafFolder(folder.uriString) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${folder.displayName}", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // DEVICE MONITOR
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_device_monitor_card"),
                cornerRadius = 20.dp,
                elevated = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Device Monitor",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Live RAM, CPU, app memory & hardware specs",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = onOpenDeviceMonitor,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_device_monitor_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Device Monitor")
                    }
                }
            }
        }

        // APP MANAGER
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_app_manager_card"),
                cornerRadius = 20.dp,
                elevated = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App Manager",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Inspect installed apps, launch, export APKs & manage settings",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = onOpenAppManager,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_app_manager_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open App Manager")
                    }
                }
            }
        }

        // CLIPBOARD MANAGER
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_clipboard_manager_card"),
                cornerRadius = 20.dp,
                elevated = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Clipboard Manager",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Capture text & URLs, history, pinning & search",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = onOpenClipboardManager,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_clipboard_manager_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Clipboard Manager")
                    }
                }
            }
        }

        // FILE CONVERTER
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_file_converter_card"),
                cornerRadius = 20.dp,
                elevated = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "File Converter",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Offline image, audio and document transcoding toolkit",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = onOpenFileConverter,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_file_converter_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open File Converter")
                    }
                }
            }
        }

        // AUTOMATION CENTER
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_automation_center_card"),
                cornerRadius = 20.dp,
                elevated = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Automation Center",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Local automation engine for repetitive file management tasks",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = onOpenAutomationCenter,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_automation_center_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Automation Center")
                    }
                }
            }
        }

        // PRIVACY
        item {
            ExpandableSettingsSection(
                icon = Icons.Outlined.Shield,
                title = "Privacy",
                subtitle = "100% offline • No accounts or uploads",
                expanded = expandPrivacy,
                animationsEnabled = settings.animationsEnabled,
                onToggle = { expandPrivacy = !expandPrivacy }
            ) {
                SettingsInfoRow(Icons.Outlined.Shield, "Strict offline operation", "Declares zero INTERNET permission. Files never leave your device.")
                SettingsInfoRow(Icons.Outlined.Lock, "Zero accounts or cloud sync", "All swipe decisions, favorites, playback resume points, and settings remain local.")
                SettingsActionRow(Icons.Outlined.Info, "Manage system permissions", "Open Android app settings", true, onOpenAppSettings)
            }
        }

        // ABOUT
        item(key = "settings_about") {
            ExpandableSettingsSection(
                icon = Icons.Outlined.Info,
                title = "About",
                subtitle = "SLYDE • Your media. Your space. • Created by Pranav",
                expanded = expandAbout,
                animationsEnabled = settings.animationsEnabled,
                modifier = Modifier
                    .slydeListItemMotion(listState, "settings_about")
                    .testTag("settings_about_section"),
                onToggle = { expandAbout = !expandAbout }
            ) {
                Text(
                    "SLYDE",
                    style = MaterialTheme.typography.titleMedium.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Your media. Your space.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Local-first media & storage workspace featuring Gallery, Video & Audio Player, File Explorer, Swipe Cleaner, Private Vault, and Device Monitor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Created by Pranav • Instagram: $DEVELOPER_INSTAGRAM_HANDLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = glass.glassBorder)
                SettingsActionRow(
                    icon = Icons.Outlined.Info,
                    title = "About SLYDE & Credits",
                    subtitle = "Version info, open-source licenses & developer contact",
                    showChevron = true,
                    testTag = "open_about_slyde_button",
                    onClick = onOpenAbout
                )
            }
        }
    }
    }
}

@Composable
private fun PlaybackSpeedSelector(
    selectedSpeed: Float,
    animationsEnabled: Boolean,
    onSpeedSelected: (Float) -> Unit
) {
    val listState = rememberLazyListState()
    val selectedIndex = remember(selectedSpeed) {
        PLAYBACK_SPEED_OPTIONS.indexOfFirst { it == selectedSpeed }.coerceAtLeast(0)
    }

    LaunchedEffect(selectedIndex, animationsEnabled) {
        val target = (selectedIndex - 1).coerceAtLeast(0)
        if (animationsEnabled) {
            listState.animateScrollToItem(target)
        } else {
            listState.scrollToItem(target)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Default Playback Speed",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Text(
                    text = formatSpeedLabel(selectedSpeed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_playback_speed_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            itemsIndexed(PLAYBACK_SPEED_OPTIONS) { _, speed ->
                val isSelected = speed == selectedSpeed
                FilterChip(
                    selected = isSelected,
                    onClick = { onSpeedSelected(speed) },
                    label = {
                        Text(
                            text = formatSpeedLabel(speed),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = LocalGlassTokens.current.glassSurfaceSecondary,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = LocalGlassTokens.current.glassBorder,
                        selectedBorderColor = MaterialTheme.colorScheme.primary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("speed_chip_${speed}")
                )
            }
        }
    }
}

@Composable
private fun ExpandableSettingsSection(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    animationsEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val glass = LocalGlassTokens.current
    val motion = LocalSlydeMotion.current
    val useAnimations = animationsEnabled && motion.effectiveAnimationsEnabled
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (useAnimations) motion.buttonSpring() else androidx.compose.animation.core.tween(0),
        label = "sectionChevron"
    )
    GlassCard(modifier = modifier, cornerRadius = 22.dp, contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(chevronRotation)
            )
        }
        if (useAnimations) {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = motion.cardSpring()
                ) + fadeIn(androidx.compose.animation.core.tween(motion.scaledDuration(160))),
                exit = shrinkVertically(
                    animationSpec = motion.cardSpring()
                ) + fadeOut(androidx.compose.animation.core.tween(motion.scaledDuration(120)))
            ) {
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    HorizontalDivider(color = glass.glassBorder, modifier = Modifier.padding(bottom = 12.dp))
                    content()
                }
            }
        } else if (expanded) {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                HorizontalDivider(color = glass.glassBorder, modifier = Modifier.padding(bottom = 12.dp))
                content()
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    showChevron: Boolean = false,
    onClick: () -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (showChevron) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = AccentSuccess, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = if (granted) "Granted" else "Not granted",
            tint = if (granted) AccentSuccess else AccentWarning,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = if (granted) "Granted" else "Not granted",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) AccentSuccess else AccentWarning
            )
        }
        TextButton(onClick = onClick) { Text(actionLabel) }
    }
}
