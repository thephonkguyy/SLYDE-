package com.example.ui.screens

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.notifications.LockScreenVisibility
import com.example.notifications.NotificationCategory
import com.example.notifications.NotificationChannelStatus
import com.example.notifications.NotificationPolicies
import com.example.notifications.NotificationPreferences
import com.example.notifications.ReminderFrequency
import com.example.notifications.VaultNotificationPrivacy
import com.example.ui.components.GlassCard
import com.example.ui.components.LiquidGlassSquashToggle
import com.example.ui.components.ObsidianSegmentedControl
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens
import java.util.Calendar

private val DAY_OPTIONS = listOf(
    Calendar.SUNDAY to "Sun",
    Calendar.MONDAY to "Mon",
    Calendar.TUESDAY to "Tue",
    Calendar.WEDNESDAY to "Wed",
    Calendar.THURSDAY to "Thu",
    Calendar.FRIDAY to "Fri",
    Calendar.SATURDAY to "Sat"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationCenterScreen(
    prefs: NotificationPreferences,
    channelStatuses: List<NotificationChannelStatus>,
    appNotificationsEnabled: Boolean,
    hasRuntimePermission: Boolean,
    unreadCount: Int,
    onBack: () -> Unit,
    onMasterToggle: (Boolean) -> Unit,
    onUpdatePrefs: ((NotificationPreferences) -> NotificationPreferences) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSystemAppSettings: () -> Unit,
    onOpenChannelSettings: (String) -> Unit,
    onOpenHistory: (NotificationCategory?) -> Unit
) {
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val statusByCategory = remember(channelStatuses) { channelStatuses.associateBy { it.category } }

    var expandedCategory by remember { mutableStateOf<NotificationCategory?>(null) }
    var expandQuietHours by remember { mutableStateOf(false) }
    var expandAppearance by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("notification_center_screen")
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("notification_center_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Notifications",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (prefs.allNotificationsEnabled) "Smart alerts active" else "Optional alerts paused",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onOpenSystemAppSettings,
                modifier = Modifier.testTag("notification_system_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "System notification settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val notifListState = rememberLazyListState()
        LazyColumn(
            state = notifListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Permission / System Disabled Banner
            if (!appNotificationsEnabled || !hasRuntimePermission) {
                item(key = "notif_permission_banner") {
                    GlassCard(
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.slydeListItemMotion(notifListState, "notif_permission_banner")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notification_permission_banner"),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = AccentWarning
                                )
                                Text(
                                    text = "Notifications are disabled in Android",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "Allow notifications so SLYDE can alert you about low storage, failed Trash deletions, completed transfers, and Vault security locks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!hasRuntimePermission) {
                                    Button(
                                        onClick = onRequestPermission,
                                        modifier = Modifier.testTag("notification_request_permission_button")
                                    ) {
                                        Text("Allow")
                                    }
                                }
                                OutlinedButton(
                                    onClick = onOpenSystemAppSettings,
                                    modifier = Modifier.testTag("notification_open_settings_button")
                                ) {
                                    Text("System Settings")
                                }
                            }
                        }
                    }
                }
            }

            // Master Control Card
            item(key = "notif_master_card") {
                GlassCard(
                    cornerRadius = 22.dp,
                    elevated = true,
                    contentPadding = PaddingValues(16.dp),
                    modifier = Modifier.slydeListItemMotion(notifListState, "notif_master_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (prefs.allNotificationsEnabled) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (prefs.allNotificationsEnabled) {
                                    Icons.Outlined.Notifications
                                } else {
                                    Icons.Outlined.NotificationsOff
                                },
                                contentDescription = null,
                                tint = if (prefs.allNotificationsEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "All Notifications",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (prefs.allNotificationsEnabled) {
                                    "Category rules and quiet hours apply"
                                } else {
                                    "Cancels optional alerts while saving preferences"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LiquidGlassSquashToggle(
                            checked = prefs.allNotificationsEnabled,
                            onCheckedChange = onMasterToggle,
                            modifier = Modifier.testTag("master_notifications_switch")
                        )
                    }
                }
            }

            // Notification History Shortcut Card
            item(key = "notif_history_card") {
                GlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.slydeListItemMotion(notifListState, "notif_history_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable { onOpenHistory(null) }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("open_notification_history_button"),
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
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Notification History",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "View, filter, and manage past alerts locally",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (unreadCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open notification history",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Section label
            item {
                Text(
                    text = "Categories",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }

            // All 8 Category Cards
            items(NotificationCategory.entries, key = { it.name }) { category ->
                val status = statusByCategory[category]
                val expanded = expandedCategory == category
                Box(modifier = Modifier.slydeListItemMotion(notifListState, category.name)) {
                    CategoryCard(
                        category = category,
                        prefs = prefs,
                        status = status,
                        expanded = expanded,
                        onToggleExpand = {
                            expandedCategory = if (expanded) null else category
                        },
                        onToggleEnabled = { enabled ->
                            onUpdatePrefs { toggleCategory(it, category, enabled) }
                        },
                        onOpenChannelSettings = { onOpenChannelSettings(category.channelId) },
                        onOpenCategoryHistory = { onOpenHistory(category) },
                        onUpdatePrefs = onUpdatePrefs
                    )
                }
            }

            // Quiet Hours Section
            item(key = "notif_quiet_hours") {
                Box(modifier = Modifier.slydeListItemMotion(notifListState, "notif_quiet_hours")) {
                    ExpandableNotifCard(
                        icon = Icons.Outlined.Schedule,
                        title = "Quiet Hours",
                        subtitle = if (prefs.quietHoursEnabled) {
                            "${NotificationPolicies.formatMinutesOfDay(prefs.quietHoursStartMinutes)} – " +
                                NotificationPolicies.formatMinutesOfDay(prefs.quietHoursEndMinutes)
                        } else {
                            "Off • Non-critical alerts suppressed during schedule"
                        },
                        expanded = expandQuietHours,
                        onToggleExpand = { expandQuietHours = !expandQuietHours },
                        tag = "quiet_hours_card"
                    ) {
                    NotifSwitchRow(
                        title = "Enable Quiet Hours",
                        subtitle = "Critical alerts remain allowed; no delayed bursts",
                        checked = prefs.quietHoursEnabled,
                        onCheckedChange = { enabled ->
                            onUpdatePrefs { it.copy(quietHoursEnabled = enabled) }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val h = prefs.quietHoursStartMinutes / 60
                                val m = prefs.quietHoursStartMinutes % 60
                                TimePickerDialog(
                                    context,
                                    { _, hour, minute ->
                                        onUpdatePrefs { it.copy(quietHoursStartMinutes = hour * 60 + minute) }
                                    },
                                    h,
                                    m,
                                    false
                                ).show()
                            },
                            modifier = Modifier.weight(1f).testTag("quiet_hours_start_button")
                        ) {
                            Text("Start: ${NotificationPolicies.formatMinutesOfDay(prefs.quietHoursStartMinutes)}")
                        }
                        OutlinedButton(
                            onClick = {
                                val h = prefs.quietHoursEndMinutes / 60
                                val m = prefs.quietHoursEndMinutes % 60
                                TimePickerDialog(
                                    context,
                                    { _, hour, minute ->
                                        onUpdatePrefs { it.copy(quietHoursEndMinutes = hour * 60 + minute) }
                                    },
                                    h,
                                    m,
                                    false
                                ).show()
                            },
                            modifier = Modifier.weight(1f).testTag("quiet_hours_end_button")
                        ) {
                            Text("End: ${NotificationPolicies.formatMinutesOfDay(prefs.quietHoursEndMinutes)}")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Active days",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DAY_OPTIONS.forEach { (dayConst, label) ->
                            val selected = dayConst in prefs.quietHoursDays
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdatePrefs { cur ->
                                        val next = if (selected) {
                                            cur.quietHoursDays - dayConst
                                        } else {
                                            cur.quietHoursDays + dayConst
                                        }
                                        cur.copy(quietHoursDays = next)
                                    }
                                },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                )
                            )
                        }
                    }
                    }
                }
            }

            // Appearance & Behavior Section
            item(key = "notif_appearance") {
                Box(modifier = Modifier.slydeListItemMotion(notifListState, "notif_appearance")) {
                    ExpandableNotifCard(
                        icon = Icons.Outlined.Tune,
                        title = "Appearance & Behavior",
                        subtitle = "${prefs.lockScreenVisibility.label} • Cooldown ${prefs.cooldownMinutes}m",
                        expanded = expandAppearance,
                        onToggleExpand = { expandAppearance = !expandAppearance },
                        tag = "notification_appearance_card"
                    ) {
                    Text(
                        text = "Lock screen visibility",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    val visOptions = LockScreenVisibility.entries
                    ObsidianSegmentedControl(
                        options = visOptions.map {
                            when (it) {
                                LockScreenVisibility.PUBLIC -> "Show"
                                LockScreenVisibility.PRIVATE -> "Private"
                                LockScreenVisibility.SECRET -> "Hidden"
                            }
                        },
                        selectedIndex = visOptions.indexOf(prefs.lockScreenVisibility).coerceAtLeast(0),
                        onSelect = { idx ->
                            onUpdatePrefs { it.copy(lockScreenVisibility = visOptions[idx]) }
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    NotifSwitchRow(
                        title = "Sound",
                        subtitle = "Play notification tone where channel allows",
                        checked = prefs.soundEnabled,
                        onCheckedChange = { enabled -> onUpdatePrefs { it.copy(soundEnabled = enabled) } }
                    )
                    NotifSwitchRow(
                        title = "Vibration",
                        subtitle = "Vibrate for non-silent alerts",
                        checked = prefs.vibrationEnabled,
                        onCheckedChange = { enabled -> onUpdatePrefs { it.copy(vibrationEnabled = enabled) } }
                    )
                    NotifSwitchRow(
                        title = "Group notifications",
                        subtitle = "Bundle related alerts by category",
                        checked = prefs.groupingEnabled,
                        onCheckedChange = { enabled -> onUpdatePrefs { it.copy(groupingEnabled = enabled) } }
                    )
                    NotifSwitchRow(
                        title = "Message previews",
                        subtitle = "Hide detailed body text when turned off",
                        checked = prefs.showPreviews,
                        onCheckedChange = { enabled -> onUpdatePrefs { it.copy(showPreviews = enabled) } }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Duplicate alert cooldown: ${prefs.cooldownMinutes} min",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = prefs.cooldownMinutes.toFloat(),
                        onValueChange = { v -> onUpdatePrefs { it.copy(cooldownMinutes = v.toInt().coerceIn(5, 720)) } },
                        valueRange = 5f..360f,
                        steps = 11
                    )
                    HorizontalDivider(color = glass.glassBorder, modifier = Modifier.padding(vertical = 6.dp))
                    TextButton(onClick = onOpenSystemAppSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Android Notification Settings")
                    }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryCard(
    category: NotificationCategory,
    prefs: NotificationPreferences,
    status: NotificationChannelStatus?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenChannelSettings: () -> Unit,
    onOpenCategoryHistory: () -> Unit,
    onUpdatePrefs: ((NotificationPreferences) -> NotificationPreferences) -> Unit
) {
    val glass = LocalGlassTokens.current
    val switchChecked = prefs.isCategorySwitchChecked(category)
    val channelBlocked = status?.channelBlocked == true
    val appBlocked = status?.appNotificationsEnabled == false
    val statusText = when {
        appBlocked -> "Blocked by Android"
        channelBlocked -> "Channel muted"
        !prefs.allNotificationsEnabled -> "Paused by master"
        !switchChecked -> "Off"
        else -> "Active"
    }
    val statusColor = when {
        appBlocked || channelBlocked -> AccentDanger
        !prefs.allNotificationsEnabled || !switchChecked -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> AccentSuccess
    }

    GlassCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().testTag("notif_category_${category.name.lowercase()}")) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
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
                        imageVector = categoryIcon(category),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = category.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = statusColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = category.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LiquidGlassSquashToggle(
                    checked = switchChecked,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("notif_switch_${category.name.lowercase()}")
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider(color = glass.glassBorder, modifier = Modifier.padding(bottom = 4.dp))
                    when (category) {
                        NotificationCategory.STORAGE_ALERTS -> {
                            Text(
                                text = "Low storage threshold: ${prefs.lowStorageThresholdPercent}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Slider(
                                value = prefs.lowStorageThresholdPercent.toFloat(),
                                onValueChange = { v ->
                                    onUpdatePrefs { it.copy(lowStorageThresholdPercent = v.toInt()) }
                                },
                                valueRange = 8f..35f
                            )
                            Text(
                                text = "Critical threshold: ${prefs.criticalStorageThresholdPercent}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Slider(
                                value = prefs.criticalStorageThresholdPercent.toFloat(),
                                onValueChange = { v ->
                                    onUpdatePrefs { it.copy(criticalStorageThresholdPercent = v.toInt()) }
                                },
                                valueRange = 2f..15f
                            )
                            NotifSwitchRow(
                                title = "Storage recovered alerts",
                                subtitle = "Notify when free space meaningfully improves",
                                checked = prefs.storageRecoveredEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(storageRecoveredEnabled = c) } }
                            )
                            NotifSwitchRow(
                                title = "Large files discovered",
                                subtitle = "Alert when very large files are found",
                                checked = prefs.largeFilesDiscoveredEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(largeFilesDiscoveredEnabled = c) } }
                            )
                        }
                        NotificationCategory.CLEANUP_SUGGESTIONS -> {
                            Text(
                                text = "Reminder frequency",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ReminderFrequency.entries.forEach { freq ->
                                    FilterChip(
                                        selected = prefs.cleanupReminderFrequency == freq,
                                        onClick = { onUpdatePrefs { it.copy(cleanupReminderFrequency = freq) } },
                                        label = { Text(freq.label) }
                                    )
                                }
                            }
                            NotifSwitchRow(
                                title = "Large videos",
                                subtitle = "Suggest reviewing oversized videos",
                                checked = prefs.largeVideoSuggestions,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(largeVideoSuggestions = c) } }
                            )
                            NotifSwitchRow(
                                title = "Downloads folder",
                                subtitle = "Remind when Downloads grows large",
                                checked = prefs.downloadsReminders,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(downloadsReminders = c) } }
                            )
                            NotifSwitchRow(
                                title = "Screenshots",
                                subtitle = "Suggest reviewing accumulated screenshots",
                                checked = prefs.screenshotSuggestions,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(screenshotSuggestions = c) } }
                            )
                            NotifSwitchRow(
                                title = "Old files (6+ months)",
                                subtitle = "Highlight older files worth checking",
                                checked = prefs.oldFileReminders,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(oldFileReminders = c) } }
                            )
                            NotifSwitchRow(
                                title = "Unfinished Swipe Cleaner session",
                                subtitle = "Remind when items remain in your review queue",
                                checked = prefs.unfinishedSwipeReminder,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(unfinishedSwipeReminder = c) } }
                            )
                        }
                        NotificationCategory.TRASH -> {
                            NotifSwitchRow(
                                title = "Pending deletion reminders",
                                subtitle = "Notify when items wait in Trash",
                                checked = prefs.pendingDeletionReminders,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(pendingDeletionReminders = c) } }
                            )
                            NotifSwitchRow(
                                title = "Failed deletion alerts",
                                subtitle = "Alert when deletions fail or need permission",
                                checked = prefs.failedDeletionAlerts,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(failedDeletionAlerts = c) } }
                            )
                            NotifSwitchRow(
                                title = "Cleanup completion summary",
                                subtitle = "Show actual bytes recovered after verified cleanup",
                                checked = prefs.cleanupCompletionMessages,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(cleanupCompletionMessages = c) } }
                            )
                            NotifSwitchRow(
                                title = "Retry action buttons",
                                subtitle = "Include Retry failed action on incomplete cleanups",
                                checked = prefs.retryNotifications,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(retryNotifications = c) } }
                            )
                        }
                        NotificationCategory.FILE_OPERATIONS -> {
                            NotifSwitchRow(
                                title = "Progress updates",
                                subtitle = "Show progress for multi-file or large transfers",
                                checked = prefs.importProgressEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(importProgressEnabled = c) } }
                            )
                            NotifSwitchRow(
                                title = "Save completions",
                                subtitle = "Notify when shared files finish saving",
                                checked = prefs.saveCompletionEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(saveCompletionEnabled = c) } }
                            )
                            NotifSwitchRow(
                                title = "Copy & move completions",
                                subtitle = "Notify when batch file transfers finish",
                                checked = prefs.copyMoveCompletionEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(copyMoveCompletionEnabled = c) } }
                            )
                            NotifSwitchRow(
                                title = "Failed operation alerts",
                                subtitle = "Warn when a transfer or save fails",
                                checked = prefs.failedOperationAlerts,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(failedOperationAlerts = c) } }
                            )
                        }
                        NotificationCategory.PRIVATE_VAULT -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, glass.glassBorder),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ) {
                                Text(
                                    text = "Privacy guarantee: Vault alerts never include filenames, thumbnails, PINs, passwords, or private contents.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Text(
                                text = "Privacy mode",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VaultNotificationPrivacy.entries.forEach { mode ->
                                    FilterChip(
                                        selected = prefs.vaultPrivacyMode == mode,
                                        onClick = { onUpdatePrefs { it.copy(vaultPrivacyMode = mode) } },
                                        label = { Text(mode.label) }
                                    )
                                }
                            }
                            NotifSwitchRow(
                                title = "Auto-lock alerts",
                                subtitle = "Record discreetly when Vault locks automatically",
                                checked = prefs.vaultAutoLockAlerts,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(vaultAutoLockAlerts = c) } }
                            )
                            NotifSwitchRow(
                                title = "Security configuration changes",
                                subtitle = "Alert when Vault protection settings change",
                                checked = prefs.vaultSecurityChangeAlerts,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(vaultSecurityChangeAlerts = c) } }
                            )
                            NotifSwitchRow(
                                title = "Authentication method updates",
                                subtitle = "Alert when PIN, password, or unlock method changes",
                                checked = prefs.vaultAuthMethodUpdateAlerts,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(vaultAuthMethodUpdateAlerts = c) } }
                            )
                            NotifSwitchRow(
                                title = "Recovery configuration updates",
                                subtitle = "Alert when recovery key configuration changes",
                                checked = prefs.vaultRecoveryChangeAlerts,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(vaultRecoveryChangeAlerts = c) } }
                            )
                        }
                        NotificationCategory.MEDIA_PLAYBACK -> {
                            NotifSwitchRow(
                                title = "Show playback notification",
                                subtitle = "Active foreground playback session controls",
                                checked = prefs.mediaNotificationVisible,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(mediaNotificationVisible = c) } }
                            )
                            NotifSwitchRow(
                                title = "Transport controls",
                                subtitle = "Include play, pause, previous, and next buttons",
                                checked = prefs.mediaControlsEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(mediaControlsEnabled = c) } }
                            )
                            NotifSwitchRow(
                                title = "Lock screen media controls",
                                subtitle = "Allow media playback controls while locked",
                                checked = prefs.mediaLockScreenControls,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(mediaLockScreenControls = c) } }
                            )
                        }
                        NotificationCategory.BACKGROUND_TASKS -> {
                            NotifSwitchRow(
                                title = "Scan progress",
                                subtitle = "Show ongoing progress for storage analysis",
                                checked = prefs.scanProgressEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(scanProgressEnabled = c) } }
                            )
                            NotifSwitchRow(
                                title = "Analysis completion",
                                subtitle = "Notify when Smart Scan completes",
                                checked = prefs.analysisCompletionEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(analysisCompletionEnabled = c) } }
                            )
                            NotifSwitchRow(
                                title = "Task failures",
                                subtitle = "Alert if background analysis fails",
                                checked = prefs.failedBackgroundOpsEnabled,
                                onCheckedChange = { c -> onUpdatePrefs { it.copy(failedBackgroundOpsEnabled = c) } }
                            )
                        }
                        NotificationCategory.SYSTEM_UPDATES -> {
                            Text(
                                text = "Important SLYDE notices and system configuration updates appear here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onOpenCategoryHistory) {
                            Text("View history")
                        }
                        TextButton(onClick = onOpenChannelSettings) {
                            Text("Channel settings")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableNotifCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    tag: String,
    content: @Composable () -> Unit
) {
    val glass = LocalGlassTokens.current
    GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(0.dp)) {
        Column(modifier = Modifier.fillMaxWidth().testTag(tag)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onToggleExpand)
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
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                    HorizontalDivider(color = glass.glassBorder, modifier = Modifier.padding(bottom = 10.dp))
                    content()
                }
            }
        }
    }
}

@Composable
private fun NotifSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LiquidGlassSquashToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun toggleCategory(
    prefs: NotificationPreferences,
    category: NotificationCategory,
    enabled: Boolean
): NotificationPreferences = when (category) {
    NotificationCategory.STORAGE_ALERTS -> prefs.copy(storageAlertsEnabled = enabled)
    NotificationCategory.CLEANUP_SUGGESTIONS -> prefs.copy(cleanupSuggestionsEnabled = enabled)
    NotificationCategory.TRASH -> prefs.copy(trashNotificationsEnabled = enabled)
    NotificationCategory.FILE_OPERATIONS -> prefs.copy(fileOperationsEnabled = enabled)
    NotificationCategory.PRIVATE_VAULT -> prefs.copy(vaultSecurityEnabled = enabled)
    NotificationCategory.MEDIA_PLAYBACK -> prefs.copy(mediaPlaybackEnabled = enabled)
    NotificationCategory.BACKGROUND_TASKS -> prefs.copy(backgroundTasksEnabled = enabled)
    NotificationCategory.SYSTEM_UPDATES -> prefs.copy(systemUpdatesEnabled = enabled)
}

internal fun categoryIcon(category: NotificationCategory): ImageVector = when (category) {
    NotificationCategory.STORAGE_ALERTS -> Icons.Outlined.Storage
    NotificationCategory.CLEANUP_SUGGESTIONS -> Icons.Outlined.CleaningServices
    NotificationCategory.TRASH -> Icons.Outlined.DeleteOutline
    NotificationCategory.FILE_OPERATIONS -> Icons.Outlined.FolderOpen
    NotificationCategory.PRIVATE_VAULT -> Icons.Outlined.Lock
    NotificationCategory.MEDIA_PLAYBACK -> Icons.Outlined.MusicNote
    NotificationCategory.BACKGROUND_TASKS -> Icons.Outlined.Sync
    NotificationCategory.SYSTEM_UPDATES -> Icons.Outlined.SystemUpdate
}
