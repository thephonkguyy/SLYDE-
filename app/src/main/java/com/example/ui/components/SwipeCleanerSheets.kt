package com.example.ui.components

import android.net.Uri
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.storage.SafFolderScanner
import com.example.model.CleanerScanMode
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.SelectedCleanerFolder
import com.example.model.SwipeDateRangeFilter
import com.example.model.SwipeFileTypeFilter
import com.example.model.SwipeFilterConfig
import com.example.model.SwipeSizeRangeFilter
import com.example.model.SwipeSortOption
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SwipeFilterBottomSheet(
    currentConfig: SwipeFilterConfig,
    selectedFolderCount: Int,
    onDismiss: () -> Unit,
    onApply: (SwipeFilterConfig) -> Unit,
    onClearFilters: () -> Unit,
    onOpenSelectFolders: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val glass = LocalGlassTokens.current

    var draft by remember(currentConfig) { mutableStateOf(currentConfig) }
    var minSizeText by remember(currentConfig) {
        mutableStateOf(currentConfig.customMinSizeMb?.let { if (it % 1f == 0f) it.toInt().toString() else it.toString() } ?: "")
    }
    var maxSizeText by remember(currentConfig) {
        mutableStateOf(currentConfig.customMaxSizeMb?.let { if (it % 1f == 0f) it.toInt().toString() else it.toString() } ?: "")
    }
    var showDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .testTag("swipe_filter_bottom_sheet")
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Swipe Cleaner Filters", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Filter real indexed files without erasing reviewed history",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = {
                        draft = SwipeFilterConfig(
                            scanMode = if (draft.scanMode == CleanerScanMode.CUSTOM_FILTERS) CleanerScanMode.ALL_ACCESSIBLE_MEDIA else draft.scanMode,
                            sortOption = draft.sortOption,
                            excludePreviouslyReviewed = draft.excludePreviouslyReviewed
                        )
                        minSizeText = ""
                        maxSizeText = ""
                        onClearFilters()
                    },
                    modifier = Modifier.testTag("filter_sheet_clear_button")
                ) {
                    Text("Clear")
                }
            }

            HorizontalDivider(color = glass.glassBorder, modifier = Modifier.padding(vertical = 8.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // SCAN MODE
                FilterSectionHeader("Scan Mode")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CleanerScanMode.entries.forEach { mode ->
                        val selected = draft.scanMode == mode
                        val desc = when (mode) {
                            CleanerScanMode.ALL_ACCESSIBLE_MEDIA -> "Look through your photos, videos, audio, and documents"
                            CleanerScanMode.SELECTED_FOLDERS -> "Look only inside folders you picked ($selectedFolderCount active)"
                            CleanerScanMode.CUSTOM_FILTERS -> "Combine folders, file types, sizes, and date ranges"
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassSurfaceSecondary,
                            border = BorderStroke(
                                width = if (selected) 1.dp else 0.75.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else glass.glassBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    draft = draft.copy(
                                        scanMode = mode,
                                        onlySelectedFolders = if (mode == CleanerScanMode.SELECTED_FOLDERS) true else if (mode == CleanerScanMode.ALL_ACCESSIBLE_MEDIA) false else draft.onlySelectedFolders
                                    )
                                }
                                .testTag("scan_mode_${mode.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mode.label, style = MaterialTheme.typography.titleSmall)
                                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    if (draft.scanMode == CleanerScanMode.SELECTED_FOLDERS || draft.onlySelectedFolders) {
                        OutlinedButton(
                            onClick = onOpenSelectFolders,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Manage Selected Folders ($selectedFolderCount)")
                        }
                    }
                }

                // FILE TYPES (Multi-select)
                FilterSectionHeader("File Types (Multi-select)")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SwipeFileTypeFilter.entries.forEach { type ->
                        val selected = type in draft.fileTypes
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val updated = if (selected) draft.fileTypes - type else draft.fileTypes + type
                                draft = draft.copy(
                                    fileTypes = updated,
                                    scanMode = if (updated.isNotEmpty() && draft.scanMode == CleanerScanMode.ALL_ACCESSIBLE_MEDIA) CleanerScanMode.CUSTOM_FILTERS else draft.scanMode
                                )
                            },
                            label = { Text(type.label) },
                            modifier = Modifier.testTag("filter_type_${type.name.lowercase()}")
                        )
                    }
                }

                // SIZE FILTERS
                FilterSectionHeader("File Size")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SwipeSizeRangeFilter.entries.forEach { range ->
                        FilterChip(
                            selected = draft.sizeRange == range,
                            onClick = {
                                draft = draft.copy(
                                    sizeRange = range,
                                    scanMode = if (range != SwipeSizeRangeFilter.ANY && draft.scanMode == CleanerScanMode.ALL_ACCESSIBLE_MEDIA) CleanerScanMode.CUSTOM_FILTERS else draft.scanMode
                                )
                            },
                            label = { Text(range.label) },
                            modifier = Modifier.testTag("filter_size_${range.name.lowercase()}")
                        )
                    }
                }
                if (draft.sizeRange == SwipeSizeRangeFilter.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = minSizeText,
                            onValueChange = { value ->
                                minSizeText = value
                                draft = draft.copy(customMinSizeMb = value.toFloatOrNull())
                            },
                            label = { Text("Min MB") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("filter_custom_min_mb")
                        )
                        OutlinedTextField(
                            value = maxSizeText,
                            onValueChange = { value ->
                                maxSizeText = value
                                draft = draft.copy(customMaxSizeMb = value.toFloatOrNull())
                            },
                            label = { Text("Max MB") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("filter_custom_max_mb")
                        )
                    }
                }

                // DATE FILTERS
                FilterSectionHeader("Date Modified")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SwipeDateRangeFilter.entries.forEach { dateOpt ->
                        FilterChip(
                            selected = draft.dateRange == dateOpt,
                            onClick = {
                                draft = draft.copy(
                                    dateRange = dateOpt,
                                    scanMode = if (dateOpt != SwipeDateRangeFilter.ANY && draft.scanMode == CleanerScanMode.ALL_ACCESSIBLE_MEDIA) CleanerScanMode.CUSTOM_FILTERS else draft.scanMode
                                )
                                if (dateOpt == SwipeDateRangeFilter.CUSTOM) {
                                    showDatePicker = true
                                }
                            },
                            label = { Text(dateOpt.label) },
                            modifier = Modifier.testTag("filter_date_${dateOpt.name.lowercase()}")
                        )
                    }
                }
                if (draft.dateRange == SwipeDateRangeFilter.CUSTOM) {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val startLbl = draft.customStartMillis?.let { FileFormatUtils.formatDate(it) } ?: "Any start"
                        val endLbl = draft.customEndMillis?.let { FileFormatUtils.formatDate(it) } ?: "Today"
                        Text("Custom dates: $startLbl – $endLbl")
                    }
                }

                // SORTING
                FilterSectionHeader("Sort Order")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SwipeSortOption.entries.forEach { sort ->
                        FilterChip(
                            selected = draft.sortOption == sort,
                            onClick = { draft = draft.copy(sortOption = sort) },
                            label = { Text(sort.label) },
                            modifier = Modifier.testTag("filter_sort_${sort.name.lowercase()}")
                        )
                    }
                }

                // ADDITIONAL FILTERS
                FilterSectionHeader("Additional Filters")
                FilterSwitchRow("Only large files (≥ 10 MB)", draft.onlyLargeFiles) {
                    draft = draft.copy(onlyLargeFiles = it)
                }
                FilterSwitchRow("Only downloaded files", draft.onlyDownloadedFiles) {
                    draft = draft.copy(onlyDownloadedFiles = it)
                }
                FilterSwitchRow("Only screenshots", draft.onlyScreenshots) {
                    draft = draft.copy(onlyScreenshots = it)
                }
                FilterSwitchRow("Only videos", draft.onlyVideos) {
                    draft = draft.copy(onlyVideos = it)
                }
                FilterSwitchRow("Only selected folders", draft.onlySelectedFolders) {
                    draft = draft.copy(onlySelectedFolders = it)
                }
                FilterSwitchRow("Exclude favourites", draft.excludeFavorites) {
                    draft = draft.copy(excludeFavorites = it)
                }
                FilterSwitchRow("Exclude previously reviewed files", draft.excludePreviouslyReviewed) {
                    draft = draft.copy(excludePreviouslyReviewed = it)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Bottom Apply Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, glass.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onApply(draft)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.4f).testTag("filter_sheet_apply_button")
                    ) {
                        Text("Apply Filters", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = draft.customStartMillis,
            initialSelectedEndDateMillis = draft.customEndMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val start = pickerState.selectedStartDateMillis
                    val end = pickerState.selectedEndDateMillis?.let { it + 86_399_999L }
                    draft = draft.copy(
                        dateRange = SwipeDateRangeFilter.CUSTOM,
                        customStartMillis = start,
                        customEndMillis = end
                    )
                    showDatePicker = false
                }) { Text("Set Range") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DateRangePicker(
                state = pickerState,
                modifier = Modifier.height(420.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SelectFoldersBottomSheet(
    folders: List<SelectedCleanerFolder>,
    browsedFolder: Pair<SelectedCleanerFolder, List<FileItem>>?,
    onDismiss: () -> Unit,
    onPickFolder: (Uri?) -> Unit,
    onToggleFolderSelected: (String) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRefreshFolder: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onBrowseFolder: (SelectedCleanerFolder) -> Unit,
    onDismissBrowse: () -> Unit,
    onUseSelectedFoldersMode: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val glass = LocalGlassTokens.current
    val enabledFolders = folders.filter { it.isSelectedForScan }
    val totalFiles = enabledFolders.sumOf { it.accessibleFileCount }
    val totalBytes = enabledFolders.sumOf { it.totalIndexedBytes }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .testTag("select_folders_bottom_sheet")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Select Folders to Swipe", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${enabledFolders.size} active • $totalFiles files • ${FileFormatUtils.formatBytes(totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefreshAll) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh all folders")
                }
            }

            HorizontalDivider(color = glass.glassBorder, modifier = Modifier.padding(vertical = 8.dp))

            val foldersListState = rememberLazyListState()
            LazyColumn(
                state = foldersListState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Button(
                        onClick = { onPickFolder(null) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("select_folder_saf_button")
                    ) {
                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pick a Folder", fontWeight = FontWeight.SemiBold)
                    }
                }

                item {
                    Text(
                        text = "Quick Folder Shortcuts",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SafFolderScanner.STANDARD_FOLDER_PRESETS.forEach { (label, relPath) ->
                            FilterChip(
                                selected = false,
                                onClick = { onPickFolder(SafFolderScanner.buildInitialUriForFolder(relPath)) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                if (folders.isEmpty()) {
                    item {
                        GlassCard(cornerRadius = 18.dp, contentPadding = PaddingValues(18.dp)) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                                Text("No folders selected yet", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Choose specific folders such as DCIM, Downloads, Screenshots, or Movies. SLYDE never includes neighboring or protected folders.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(folders, key = { it.uriString }) { folder ->
                        GlassCard(
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(12.dp),
                            modifier = Modifier
                                .slydeListItemMotion(foldersListState, folder.uriString)
                                .testTag("cleaner_folder_card_${folder.displayName}")
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = folder.isSelectedForScan,
                                        onCheckedChange = { onToggleFolderSelected(folder.uriString) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = folder.displayPath,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (folder.isScanning) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    } else {
                                        IconButton(onClick = { onRefreshFolder(folder.uriString) }) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh ${folder.displayName}", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onRemoveFolder(folder.uriString) }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${folder.displayName}", tint = AccentDanger, modifier = Modifier.size(22.dp))
                                        }
                                    }
                                }

                                if (folder.permissionRevoked) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = AccentWarning.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, AccentWarning.copy(alpha = 0.35f))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = AccentWarning, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = "Permission revoked by system. Re-grant folder access.",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { onPickFolder(null) }) {
                                                Text("Grant")
                                            }
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${folder.accessibleFileCount} files • ${FileFormatUtils.formatBytes(folder.totalIndexedBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        TextButton(onClick = { onBrowseFolder(folder) }) {
                                            Text("Browse Contents")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, glass.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Close")
                    }
                    Button(
                        onClick = {
                            onUseSelectedFoldersMode()
                            onDismiss()
                        },
                        enabled = enabledFolders.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.4f).testTag("scan_selected_folders_button")
                    ) {
                        Text("Scan Selected (${enabledFolders.size})", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    browsedFolder?.let { (folder, files) ->
        ModalBottomSheet(
            onDismissRequest = onDismissBrowse,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
                    .padding(horizontal = 20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(folder.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${files.size} accessible files • ${FileFormatUtils.formatBytes(files.sumOf { it.sizeBytes })}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismissBrowse) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close folder preview")
                    }
                }
                HorizontalDivider(color = glass.glassBorder, modifier = Modifier.padding(vertical = 8.dp))
                if (files.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (folder.permissionRevoked) "Folder access was revoked." else "No accessible non-hidden files found in this folder.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val browseFilesState = rememberLazyListState()
                    LazyColumn(
                        state = browseFilesState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 28.dp)
                    ) {
                        items(files, key = { it.uri.toString() }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .slydeListItemMotion(browseFilesState, item.uri.toString())
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(glass.glassSurfaceSecondary)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CategoryIconBadge(category = item.category, size = 38.dp, iconSize = 18.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${FileFormatUtils.formatBytes(item.sizeBytes)} • ${FileFormatUtils.formatDate(item.lastModifiedMillis)}",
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

@Composable
private fun FilterSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun FilterSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
