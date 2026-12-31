package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.system.ClipboardEntryType
import com.example.data.system.ClipboardHistoryStore
import com.example.data.system.PersistedClipboardEntry
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ClipboardItem(
    val id: String,
    val text: String,
    val timestamp: Long,
    val isPinned: Boolean = false,
    val category: ClipboardCategory = ClipboardCategory.TEXT,
    val isEditableText: Boolean = true,
    val contentLabel: String? = null
)

enum class ClipboardCategory(val label: String) {
    ALL("All"),
    PINNED("Pinned"),
    LINKS("Links"),
    TEXT("Text")
}

private fun PersistedClipboardEntry.toUiItem(): ClipboardItem = ClipboardItem(
    id = id,
    text = text,
    timestamp = timestamp,
    isPinned = isPinned,
    category = when (type) {
        ClipboardEntryType.LINK -> ClipboardCategory.LINKS
        ClipboardEntryType.TEXT, ClipboardEntryType.NON_TEXT -> ClipboardCategory.TEXT
    },
    isEditableText = type != ClipboardEntryType.NON_TEXT,
    contentLabel = contentDescription
)

private fun ClipboardItem.toPersistedEntry(): PersistedClipboardEntry = PersistedClipboardEntry(
    id = id,
    text = text,
    timestamp = timestamp,
    isPinned = isPinned,
    type = when {
        !isEditableText -> ClipboardEntryType.NON_TEXT
        category == ClipboardCategory.LINKS -> ClipboardEntryType.LINK
        else -> ClipboardEntryType.TEXT
    },
    contentDescription = contentLabel
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipboardManagerScreen(
    onBack: () -> Unit,
    store: ClipboardHistoryStore? = null
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val clipboardManager = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }
    val historyStore = remember(context, store) { store ?: ClipboardHistoryStore(context) }

    val itemsList = remember { mutableStateListOf<ClipboardItem>() }
    var isLoaded by remember { mutableStateOf(false) }

    fun persistCurrent() {
        val snapshot = itemsList.map { it.toPersistedEntry() }
        scope.launch { historyStore.saveEntries(snapshot) }
    }

    LaunchedEffect(historyStore) {
        val loaded = historyStore.loadEntries().map { it.toUiItem() }
        itemsList.clear()
        itemsList.addAll(loaded)
        isLoaded = true
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(ClipboardCategory.ALL) }
    var newTextContent by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ClipboardItem?>(null) }
    var editTextDraft by remember { mutableStateOf("") }

    // Poll system clipboard for new clips after initial load
    LaunchedEffect(isLoaded) {
        if (!isLoaded) return@LaunchedEffect
        var lastClipText = ""
        while (isActive) {
            runCatching {
                val clip = clipboardManager.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val clipItem = clip.getItemAt(0)
                    val txt = clipItem?.text?.toString().orEmpty()
                    if (txt.isNotBlank() && txt != lastClipText) {
                        lastClipText = txt
                        val type = ClipboardHistoryStore.detectType(txt)
                        val cat = if (type == ClipboardEntryType.LINK) ClipboardCategory.LINKS else ClipboardCategory.TEXT
                        if (itemsList.none { it.text == txt && it.isEditableText }) {
                            itemsList.add(
                                0,
                                ClipboardItem(
                                    id = UUID.randomUUID().toString(),
                                    text = txt,
                                    timestamp = System.currentTimeMillis(),
                                    category = cat,
                                    isEditableText = true
                                )
                            )
                            persistCurrent()
                        }
                    } else if (txt.isBlank() && clipItem?.uri != null) {
                        val uriStr = clipItem.uri.toString()
                        if (uriStr != lastClipText) {
                            lastClipText = uriStr
                            if (itemsList.none { it.text == uriStr }) {
                                itemsList.add(
                                    0,
                                    ClipboardItem(
                                        id = UUID.randomUUID().toString(),
                                        text = uriStr,
                                        timestamp = System.currentTimeMillis(),
                                        category = ClipboardCategory.TEXT,
                                        isEditableText = false,
                                        contentLabel = "Shared media / URI"
                                    )
                                )
                                persistCurrent()
                            }
                        }
                    }
                }
            }
            delay(2000L)
        }
    }

    val filteredItems = remember(itemsList.toList(), searchQuery, selectedCategory) {
        itemsList.filter { item ->
            val matchesSearch = item.text.contains(searchQuery, ignoreCase = true) ||
                item.contentLabel?.contains(searchQuery, ignoreCase = true) == true
            val matchesCategory = when (selectedCategory) {
                ClipboardCategory.ALL -> true
                ClipboardCategory.PINNED -> item.isPinned
                ClipboardCategory.LINKS -> item.category == ClipboardCategory.LINKS
                ClipboardCategory.TEXT -> item.category == ClipboardCategory.TEXT
            }
            matchesSearch && matchesCategory
        }.sortedWith(compareByDescending<ClipboardItem> { it.isPinned }.thenByDescending { it.timestamp })
    }

    fun shareEntry(item: ClipboardItem) {
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, item.text)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share clipboard entry"))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Unable to share entry") }
        }
    }

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("clipboard_manager_screen")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Header sits strictly above LazyColumn so content can never overlap it
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = glass.glassSurfaceElevated,
                    border = BorderStroke(1.dp, glass.glassBorderStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("clipboard_header")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("clipboard_back")) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Clipboard Manager",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${itemsList.size} captured entries",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { showAddDialog = true },
                                modifier = Modifier.testTag("add_clipboard_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = "Add snippet",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search clipboard history…") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clipboard_search_input")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            ClipboardCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat.label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.testTag("clip_cat_${cat.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("clipboard_list"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (filteredItems.isEmpty()) {
                        item(key = "clipboard_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No clipboard entries found",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filteredItems, key = { it.id }) { item ->
                            ClipboardCard(
                                item = item,
                                modifier = Modifier.testTag("clipboard_card_${item.id}"),
                                onCopy = {
                                    clipboardManager.setPrimaryClip(ClipData.newPlainText("SLYDE", item.text))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Copied to clipboard")
                                    }
                                },
                                onEdit = {
                                    if (item.isEditableText) {
                                        editingItem = item
                                        editTextDraft = item.text
                                    }
                                },
                                onPinToggle = {
                                    val idx = itemsList.indexOfFirst { it.id == item.id }
                                    if (idx >= 0) {
                                        itemsList[idx] = itemsList[idx].copy(isPinned = !itemsList[idx].isPinned)
                                        persistCurrent()
                                    }
                                },
                                onShare = { shareEntry(item) },
                                onDelete = {
                                    itemsList.removeAll { it.id == item.id }
                                    persistCurrent()
                                }
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            )
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Snippet") },
            text = {
                OutlinedTextField(
                    value = newTextContent,
                    onValueChange = { newTextContent = it },
                    placeholder = { Text("Enter text or URL…") },
                    minLines = 2,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_clipboard_input"),
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newTextContent.isNotBlank()) {
                            val type = ClipboardHistoryStore.detectType(newTextContent)
                            itemsList.add(
                                0,
                                ClipboardItem(
                                    id = UUID.randomUUID().toString(),
                                    text = newTextContent,
                                    timestamp = System.currentTimeMillis(),
                                    category = if (type == ClipboardEntryType.LINK) ClipboardCategory.LINKS else ClipboardCategory.TEXT,
                                    isEditableText = true
                                )
                            )
                            persistCurrent()
                            newTextContent = ""
                            showAddDialog = false
                        }
                    },
                    modifier = Modifier.testTag("add_clipboard_confirm")
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    val targetEdit = editingItem
    if (targetEdit != null) {
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text("Edit Clipboard Entry") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = editTextDraft,
                        onValueChange = { editTextDraft = it },
                        placeholder = { Text("Enter text or URL…") },
                        minLines = 3,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_clipboard_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    if (editTextDraft.length > 500) {
                        Text(
                            text = "${editTextDraft.length} characters",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editTextDraft.isNotBlank(),
                    onClick = {
                        val idx = itemsList.indexOfFirst { it.id == targetEdit.id }
                        if (idx >= 0) {
                            val type = ClipboardHistoryStore.detectType(editTextDraft)
                            itemsList[idx] = itemsList[idx].copy(
                                text = editTextDraft,
                                timestamp = System.currentTimeMillis(),
                                category = if (type == ClipboardEntryType.LINK) ClipboardCategory.LINKS else ClipboardCategory.TEXT
                            )
                            persistCurrent()
                            scope.launch { snackbarHostState.showSnackbar("Entry updated") }
                        }
                        editingItem = null
                    },
                    modifier = Modifier.testTag("edit_clipboard_save")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingItem = null },
                    modifier = Modifier.testTag("edit_clipboard_cancel")
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ClipboardCard(
    item: ClipboardItem,
    modifier: Modifier = Modifier,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onPinToggle: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val timeStr = remember(item.timestamp) { dateFormat.format(Date(item.timestamp)) }
    var menuExpanded by remember { mutableStateOf(false) }

    GlassCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (item.category == ClipboardCategory.LINKS) Icons.Outlined.Link else Icons.Outlined.TextSnippet,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = buildString {
                            if (item.contentLabel != null) {
                                append(item.contentLabel)
                                append(" • ")
                            }
                            append(timeStr)
                            if (item.isPinned) append(" • Pinned")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPinToggle,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("pin_btn_${item.id}")
                    ) {
                        Icon(
                            imageVector = if (item.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (item.isPinned) "Unpin item" else "Pin item",
                            tint = if (item.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("menu_btn_${item.id}")
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "More actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Copy") },
                                leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                onClick = { menuExpanded = false; onCopy() }
                            )
                            if (item.isEditableText) {
                                DropdownMenuItem(
                                    text = { Text("Edit") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = { menuExpanded = false; onEdit() },
                                    modifier = Modifier.testTag("menu_edit_${item.id}")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (item.isPinned) "Unpin" else "Pin") },
                                leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                                onClick = { menuExpanded = false; onPinToggle() }
                            )
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                onClick = { menuExpanded = false; onShare() }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = { menuExpanded = false; onDelete() }
                            )
                        }
                    }
                }
            }

            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.isEditableText) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("edit_btn_${item.id}")
                    ) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "Edit item",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("share_btn_${item.id}")
                ) {
                    Icon(
                        Icons.Outlined.Share,
                        contentDescription = "Share item",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("delete_btn_${item.id}")
                ) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "Delete item",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Button(
                    onClick = onCopy,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("copy_btn_${item.id}")
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
