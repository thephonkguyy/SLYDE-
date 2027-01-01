package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.WarningAmber
import com.example.ui.components.SlydeAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.slydeGridItemMotion
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalGlassTokens
import com.example.vault.VaultEntryMetadata
import com.example.vault.VaultOriginalRemovalState
import com.example.vault.VaultSecurityStatus
import com.example.vault.VaultSettings
import com.example.vault.VaultSortOption

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PrivateVaultScreen(
    isUnlocked: Boolean,
    settings: VaultSettings,
    entries: List<VaultEntryMetadata>,
    securityStatus: VaultSecurityStatus,
    onBack: () -> Unit,
    onUnlockVault: () -> Unit,
    onUnlockWithRecoveryKey: () -> Unit,
    onLockVaultNow: () -> Unit,
    onOpenVaultSettings: () -> Unit,
    onOpenEntry: (VaultEntryMetadata) -> Unit,
    onRequestRestore: (List<VaultEntryMetadata>) -> Unit,
    onRemoveOriginalCopy: (VaultEntryMetadata) -> Unit,
    onDeleteEntriesPermanently: (List<VaultEntryMetadata>) -> Unit,
    loadThumbnailBytes: suspend (VaultEntryMetadata) -> ByteArray?
) {
    BackHandler(onBack = onBack)
    val glass = LocalGlassTokens.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<FileCategory?>(null) }
    var sortOption by remember { mutableStateOf(VaultSortOption.DATE_DESC) }
    var isGridView by remember { mutableStateOf(true) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    DisposableEffect(Unit) {
        onDispose {
            selectedIds = emptySet()
        }
    }
    var sheetEntry by remember { mutableStateOf<VaultEntryMetadata?>(null) }
    var infoEntry by remember { mutableStateOf<VaultEntryMetadata?>(null) }
    var confirmDeleteEntries by remember { mutableStateOf<List<VaultEntryMetadata>?>(null) }

    if (!isUnlocked) {
        if (selectedIds.isNotEmpty()) selectedIds = emptySet()
        if (sheetEntry != null) sheetEntry = null
        if (infoEntry != null) infoEntry = null
        if (confirmDeleteEntries != null) confirmDeleteEntries = null
        if (searchQuery.isNotEmpty()) searchQuery = ""
    }

    LaunchedEffect(isUnlocked) {
        if (!isUnlocked) {
            selectedIds = emptySet()
            sheetEntry = null
            infoEntry = null
            confirmDeleteEntries = null
            searchQuery = ""
        }
    }

    val totalVaultBytes = remember(entries) { entries.sumOf { it.sizeBytes } }
    val categoryCounts = remember(entries) { entries.groupingBy { it.category }.eachCount() }
    val remainingOrigCount = remember(entries) {
        entries.count { it.originalRemovalState != VaultOriginalRemovalState.REMOVED_VERIFIED }
    }
    val selectedEntries = remember(entries, selectedIds) {
        if (selectedIds.isEmpty()) emptyList() else entries.filter { it.id in selectedIds }
    }

    val filteredEntries = remember(entries, searchQuery, selectedCategory, sortOption) {
        val q = searchQuery.trim().lowercase()
        val matching = entries.filter { e ->
            val matchQ = q.isEmpty() || e.originalName.lowercase().contains(q) || e.extension.lowercase().contains(q)
            val matchCat = selectedCategory == null || e.category == selectedCategory
            matchQ && matchCat
        }
        when (sortOption) {
            VaultSortOption.DATE_DESC -> matching.sortedByDescending { it.lockedAtMillis }
            VaultSortOption.DATE_ASC -> matching.sortedBy { it.lockedAtMillis }
            VaultSortOption.NAME_ASC -> matching.sortedBy { it.originalName.lowercase() }
            VaultSortOption.NAME_DESC -> matching.sortedByDescending { it.originalName.lowercase() }
            VaultSortOption.SIZE_DESC -> matching.sortedByDescending { it.sizeBytes }
            VaultSortOption.SIZE_ASC -> matching.sortedBy { it.sizeBytes }
            VaultSortOption.TYPE -> matching.sortedWith(compareBy<VaultEntryMetadata> { it.categoryName }.thenBy { it.originalName.lowercase() })
        }
    }

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("private_vault_screen")
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("vault_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectedIds.isNotEmpty() && isUnlocked) "${selectedIds.size} selected" else "Private Vault",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = if (!isUnlocked) {
                            "Locked • Protected on this device"
                        } else {
                            "${entries.size} file(s) • ${FileFormatUtils.formatBytes(totalVaultBytes)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isUnlocked) {
                    if (selectedIds.isNotEmpty()) {
                        IconButton(onClick = {
                            selectedIds = if (selectedIds.size == filteredEntries.size) emptySet()
                            else filteredEntries.map { it.id }.toSet()
                        }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                        }
                    } else {
                        IconButton(onClick = { isGridView = !isGridView }, modifier = Modifier.testTag("vault_toggle_layout")) {
                            Icon(
                                imageVector = if (isGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Outlined.GridView,
                                contentDescription = if (isGridView) "List view" else "Grid view"
                            )
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("vault_sort_button")) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort vault files")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                VaultSortOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                opt.label,
                                                color = if (opt == sortOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = {
                                            sortOption = opt
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = onLockVaultNow, modifier = Modifier.testTag("vault_lock_now_button")) {
                            Icon(Icons.Outlined.Lock, contentDescription = "Lock Vault now")
                        }
                        IconButton(onClick = onOpenVaultSettings, modifier = Modifier.testTag("vault_open_settings_button")) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Vault Settings")
                        }
                    }
                }
            }

            if (!isUnlocked) {
                // LOCKED GATE — strictly zero filenames, zero thumbnails, zero sizes revealed
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GlassCard(
                        cornerRadius = 28.dp,
                        elevated = true,
                        accentGlow = MaterialTheme.colorScheme.primary,
                        contentPadding = PaddingValues(26.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(22.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Vault locked",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Text("Private Vault Locked", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                            Text(
                                text = "Files stay locked and hidden on this device until you unlock.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (!securityStatus.keystoreKeyHealthy && !securityStatus.keystoreInvalidatedError.isNullOrBlank()) {
                                Text(
                                    text = securityStatus.keystoreInvalidatedError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AccentDanger,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Button(
                                onClick = onUnlockVault,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().testTag("vault_unlock_button")
                            ) {
                                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Unlock Private Vault")
                            }
                            if (settings.recoveryKeyConfigured) {
                                OutlinedButton(
                                    onClick = onUnlockWithRecoveryKey,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("vault_recover_button")
                                ) {
                                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Unlock with Recovery Key")
                                }
                            }
                        }
                    }
                }
            } else {
                // UNLOCKED VAULT CONTENT
                if (selectedEntries.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("${selectedEntries.size} selected", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    onRequestRestore(selectedEntries)
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.testTag("vault_multi_restore_button")
                            ) {
                                Text("Restore")
                            }
                            TextButton(
                                onClick = { confirmDeleteEntries = selectedEntries },
                                modifier = Modifier.testTag("vault_multi_delete_button")
                            ) {
                                Text("Delete", color = AccentDanger)
                            }
                        }
                    }
                }

                // Search input
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search your locked files...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("vault_search_input")
                )

                // Category chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All (${entries.size})") }
                    )
                    listOf(
                        FileCategory.IMAGE,
                        FileCategory.VIDEO,
                        FileCategory.AUDIO,
                        FileCategory.DOCUMENT,
                        FileCategory.OTHER
                    ).forEach { cat ->
                        val count = categoryCounts[cat] ?: 0
                        if (count > 0) {
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                                label = { Text("${cat.label} ($count)") }
                            )
                        }
                    }
                }

                // Security & Original-Remains Notice Banner
                if (remainingOrigCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = AccentWarning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AccentWarning.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AccentWarning, modifier = Modifier.size(18.dp))
                            Text(
                                text = "$remainingOrigCount file(s) still have an unlocked copy outside the Vault. Open a file's menu to remove it.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (filteredEntries.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        GlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(24.dp)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                                Text(
                                    text = if (entries.isEmpty()) "Your Private Vault Is Empty" else "No Matching Vault Files",
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (entries.isEmpty()) {
                                        "Tap Lock on any file in Swipe Cleaner to keep it safely tucked away here."
                                    } else {
                                        "Try clearing your search or filter."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else if (isGridView) {
                    val vaultGridState = rememberLazyGridState()
                    LazyVerticalGrid(
                        state = vaultGridState,
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).testTag("vault_grid")
                    ) {
                        items(filteredEntries, key = { it.id }) { entry ->
                            VaultGridCard(
                                entry = entry,
                                selected = entry.id in selectedIds,
                                loadThumbnailBytes = loadThumbnailBytes,
                                modifier = Modifier.slydeGridItemMotion(vaultGridState, entry.id),
                                onClick = {
                                    if (selectedIds.isNotEmpty()) {
                                        selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                                    } else {
                                        onOpenEntry(entry)
                                    }
                                },
                                onLongClick = {
                                    selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                                },
                                onMoreClick = { sheetEntry = entry }
                            )
                        }
                    }
                } else {
                    val vaultListState = rememberLazyListState()
                    LazyColumn(
                        state = vaultListState,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f).testTag("vault_list")
                    ) {
                        items(filteredEntries, key = { it.id }) { entry ->
                            VaultListRow(
                                entry = entry,
                                selected = entry.id in selectedIds,
                                modifier = Modifier.slydeListItemMotion(vaultListState, entry.id),
                                onClick = {
                                    if (selectedIds.isNotEmpty()) {
                                        selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                                    } else {
                                        onOpenEntry(entry)
                                    }
                                },
                                onLongClick = {
                                    selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                                },
                                onMoreClick = { sheetEntry = entry }
                            )
                        }
                    }
                }
            }
        }
    }

    if (isUnlocked) {
        sheetEntry?.let { entry ->
            ModalBottomSheet(
                onDismissRequest = { sheetEntry = null },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(entry.originalName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${FileFormatUtils.formatBytes(entry.sizeBytes)} • Locked on this device",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    VaultSheetAction(Icons.Outlined.Lock, "Open privately") {
                        sheetEntry = null
                        onOpenEntry(entry)
                    }
                    VaultSheetAction(Icons.Outlined.Restore, "Move out of Vault") {
                        sheetEntry = null
                        onRequestRestore(listOf(entry))
                    }
                    if (entry.originalRemovalState != VaultOriginalRemovalState.REMOVED_VERIFIED) {
                        VaultSheetAction(Icons.Rounded.WarningAmber, "Remove outside copy", AccentWarning) {
                            sheetEntry = null
                            onRemoveOriginalCopy(entry)
                        }
                    }
                    VaultSheetAction(Icons.Outlined.Info, "File details") {
                        sheetEntry = null
                        infoEntry = entry
                    }
                    VaultSheetAction(Icons.Outlined.DeleteOutline, "Delete from Vault", AccentDanger) {
                        sheetEntry = null
                        confirmDeleteEntries = listOf(entry)
                    }
                }
            }
        }

        infoEntry?.let { entry ->
            SlydeAlertDialog(
                onDismissRequest = { infoEntry = null },
                title = { Text("File Details") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        InfoLine("Name", entry.originalName)
                        InfoLine("Size", FileFormatUtils.formatBytes(entry.sizeBytes))
                        InfoLine("File type", entry.category.label)
                        InfoLine("Locked on", FileFormatUtils.formatDate(entry.lockedAtMillis))
                        InfoLine("Original folder", entry.originalPath ?: entry.originalUriString)
                        InfoLine(
                            "Outside copy",
                            when (entry.originalRemovalState) {
                                VaultOriginalRemovalState.REMOVED_VERIFIED -> "Removed"
                                VaultOriginalRemovalState.ORIGINAL_STILL_EXISTS -> "Still exists outside the Vault"
                                VaultOriginalRemovalState.PENDING_SYSTEM_APPROVAL -> "Waiting for Android confirmation"
                            }
                        )
                        InfoLine("Protection", "Locked safely on this device")
                        Text("Safety code:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(entry.sha256Hex, fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { infoEntry = null }) { Text("Close") }
                }
            )
        }

        confirmDeleteEntries?.let { targets ->
            SlydeAlertDialog(
                onDismissRequest = { confirmDeleteEntries = null },
                icon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = AccentDanger) },
                title = { Text("Permanently Delete ${targets.size} File(s)?") },
                text = {
                    Text(
                        "These locked copies will be permanently deleted and can't be brought back.",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            confirmDeleteEntries = null
                            selectedIds = emptySet()
                            onDeleteEntriesPermanently(targets)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentDanger),
                        modifier = Modifier.testTag("vault_confirm_permanent_delete")
                    ) {
                        Text("Delete Permanently")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDeleteEntries = null }) { Text("Cancel") }
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultGridCard(
    entry: VaultEntryMetadata,
    selected: Boolean,
    loadThumbnailBytes: suspend (VaultEntryMetadata) -> ByteArray?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val context = LocalContext.current
    var thumbBytes by remember(entry.id) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(entry.id) {
        if (entry.category == FileCategory.IMAGE && entry.sizeBytes <= 18L * 1024L * 1024L) {
            thumbBytes = loadThumbnailBytes(entry)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = glass.glassSurface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else glass.glassBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("vault_item_${entry.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.15f)
                    .background(glass.previewViewportBg),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBytes != null) {
                    val thumbRequest = remember(context, thumbBytes) {
                        ImageRequest.Builder(context)
                            .data(thumbBytes)
                            .diskCachePolicy(CachePolicy.DISABLED)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .size(512)
                            .build()
                    }
                    AsyncImage(
                        model = thumbRequest,
                        contentDescription = entry.originalName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CategoryIconBadge(category = entry.category, size = 52.dp, iconSize = 26.dp)
                }

                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(22.dp)
                    )
                }
                if (entry.originalRemovalState != VaultOriginalRemovalState.REMOVED_VERIFIED) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = AccentWarning.copy(alpha = 0.9f),
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                    ) {
                        Text(
                            text = "Original exists",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Vault file actions")
                }
            }
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = entry.originalName,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${FileFormatUtils.formatBytes(entry.sizeBytes)} • ${entry.extension.uppercase().ifBlank { entry.category.label }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultListRow(
    entry: VaultEntryMetadata,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassSurface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else glass.glassBorder),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryIconBadge(category = entry.category, size = 40.dp, iconSize = 20.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.originalName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = buildString {
                        append(FileFormatUtils.formatBytes(entry.sizeBytes))
                        append(" • ")
                        append(FileFormatUtils.formatDate(entry.lockedAtMillis))
                        if (entry.originalRemovalState != VaultOriginalRemovalState.REMOVED_VERIFIED) {
                            append(" • Original exists")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (entry.originalRemovalState != VaultOriginalRemovalState.REMOVED_VERIFIED) AccentWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onMoreClick) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
            }
        }
    }
}

@Composable
private fun VaultSheetAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit
) {
    val glass = LocalGlassTokens.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = glass.glassSurface,
        border = BorderStroke(1.dp, glass.glassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, color = tint ?: MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
