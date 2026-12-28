package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ClipboardItem(
    val id: String,
    val text: String,
    val timestamp: Long,
    val isPinned: Boolean = false,
    val category: ClipboardCategory = ClipboardCategory.TEXT
)

enum class ClipboardCategory(val label: String) {
    ALL("All"),
    PINNED("Pinned"),
    LINKS("Links"),
    TEXT("Text")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipboardManagerScreen(
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val clipboardManager = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    var itemsList = remember {
        mutableStateListOf(
            ClipboardItem("1", "https://github.com/google/ai-slyde", System.currentTimeMillis() - 3600000L, true, ClipboardCategory.LINKS),
            ClipboardItem("2", "Jetpack Compose material design 3 dynamic glass rendering system", System.currentTimeMillis() - 7200000L, false, ClipboardCategory.TEXT),
            ClipboardItem("3", "SKD948-2849-1029-4820", System.currentTimeMillis() - 14400000L, false, ClipboardCategory.TEXT)
        )
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(ClipboardCategory.ALL) }
    var newTextContent by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    // Poll system clipboard for new clips
    LaunchedEffect(Unit) {
        var lastClipText = ""
        while (isActive) {
            runCatching {
                val clip = clipboardManager.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val txt = clip.getItemAt(0)?.text?.toString().orEmpty()
                    if (txt.isNotBlank() && txt != lastClipText) {
                        lastClipText = txt
                        val isUrl = txt.startsWith("http://", ignoreCase = true) || txt.startsWith("https://", ignoreCase = true)
                        val cat = if (isUrl) ClipboardCategory.LINKS else ClipboardCategory.TEXT
                        if (itemsList.none { it.text == txt }) {
                            itemsList.add(
                                0,
                                ClipboardItem(
                                    id = System.currentTimeMillis().toString(),
                                    text = txt,
                                    timestamp = System.currentTimeMillis(),
                                    category = cat
                                )
                            )
                        }
                    }
                }
            }
            delay(2000L)
        }
    }

    val filteredItems = remember(itemsList.toList(), searchQuery, selectedCategory) {
        itemsList.filter { item ->
            val matchesSearch = item.text.contains(searchQuery, ignoreCase = true)
            val matchesCategory = when (selectedCategory) {
                ClipboardCategory.ALL -> true
                ClipboardCategory.PINNED -> item.isPinned
                ClipboardCategory.LINKS -> item.category == ClipboardCategory.LINKS
                ClipboardCategory.TEXT -> item.category == ClipboardCategory.TEXT
            }
            matchesSearch && matchesCategory
        }.sortedWith(compareByDescending<ClipboardItem> { it.isPinned }.thenByDescending { it.timestamp })
    }

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("clipboard_manager_screen")
        ) {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 150.dp,
                    bottom = 90.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredItems.isEmpty()) {
                    item {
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
                        Box(modifier = Modifier.slydeListItemMotion(listState, item.id)) {
                            ClipboardCard(
                                item = item,
                                onCopy = {
                                    clipboardManager.setPrimaryClip(ClipData.newPlainText("SLYDE", item.text))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Copied to clipboard")
                                    }
                                },
                                onPinToggle = {
                                    val idx = itemsList.indexOfFirst { it.id == item.id }
                                    if (idx >= 0) {
                                        itemsList[idx] = itemsList[idx].copy(isPinned = !itemsList[idx].isPinned)
                                    }
                                },
                                onDelete = {
                                    itemsList.remove(item)
                                }
                            )
                        }
                    }
                }
            }

            // Top Header & Search/Filter Bar
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = glass.glassSurfaceElevated,
                border = BorderStroke(1.dp, glass.glassBorderStrong),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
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
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${itemsList.size} captured entries",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { showAddDialog = true },
                            modifier = Modifier.testTag("add_clipboard_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add snippet", tint = MaterialTheme.colorScheme.primary)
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
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ClipboardCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label) },
                                modifier = Modifier.testTag("clip_cat_${cat.name.lowercase()}")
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
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newTextContent.isNotBlank()) {
                            val isUrl = newTextContent.startsWith("http://", ignoreCase = true) || newTextContent.startsWith("https://", ignoreCase = true)
                            itemsList.add(
                                0,
                                ClipboardItem(
                                    id = System.currentTimeMillis().toString(),
                                    text = newTextContent,
                                    timestamp = System.currentTimeMillis(),
                                    category = if (isUrl) ClipboardCategory.LINKS else ClipboardCategory.TEXT
                                )
                            )
                            newTextContent = ""
                            showAddDialog = false
                        }
                    }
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
}

@Composable
private fun ClipboardCard(
    item: ClipboardItem,
    onCopy: () -> Unit,
    onPinToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val timeStr = dateFormat.format(Date(item.timestamp))

    GlassCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (item.category == ClipboardCategory.LINKS) Icons.Outlined.Link else Icons.Outlined.TextSnippet,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = timeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPinToggle,
                        modifier = Modifier.size(36.dp).testTag("pin_btn_${item.id}")
                    ) {
                        Icon(
                            imageVector = if (item.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                            contentDescription = "Pin item",
                            tint = if (item.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(36.dp).testTag("delete_btn_${item.id}")
                    ) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = "Delete item",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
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
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onCopy,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("copy_btn_${item.id}")
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
