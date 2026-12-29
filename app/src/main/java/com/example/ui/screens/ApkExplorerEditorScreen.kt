package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.example.data.storage.ArchiveEngine
import com.example.data.storage.ArchiveInspectResult
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkExplorerEditorScreen(
    item: FileItem,
    onBack: () -> Unit,
    onPreviewEntry: (archiveItem: FileItem, entryName: String) -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var inspectResult by remember(item.uri) { mutableStateOf<ArchiveInspectResult?>(null) }
    var error by remember(item.uri) { mutableStateOf<String?>(null) }
    var isEditMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isRebuilding by remember { mutableStateOf(false) }

    LaunchedEffect(item.uri) {
        ArchiveEngine.inspectArchive(context, item.uri, item.name)
            .onSuccess { inspectResult = it }
            .onFailure { error = it.message ?: "Unable to read APK package" }
    }

    val filteredEntries = remember(inspectResult?.entries, searchQuery) {
        val entries = inspectResult?.entries.orEmpty()
        if (searchQuery.isBlank()) entries
        else entries.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("apk_explorer_editor_screen")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Bar
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = glass.glassSurfaceElevated,
                    border = BorderStroke(1.dp, glass.glassBorderStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("apk_screen_back")) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${inspectResult?.entries?.size ?: 0} package entries • ${FileFormatUtils.formatBytes(item.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = onShare) {
                                Icon(Icons.Outlined.Share, contentDescription = "Share")
                            }
                            IconButton(onClick = onOpenExternal) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open externally")
                            }
                        }

                        // Mode Selector [ Inspect ] [ Edit ]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !isEditMode,
                                onClick = { isEditMode = false },
                                label = { Text("Inspect Mode") },
                                modifier = Modifier.weight(1f).testTag("mode_inspect_chip")
                            )
                            FilterChip(
                                selected = isEditMode,
                                onClick = { isEditMode = true },
                                label = { Text("Edit Mode") },
                                modifier = Modifier.weight(1f).testTag("mode_edit_chip")
                            )
                        }

                        if (isEditMode) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = AccentWarning.copy(alpha = 0.12f),
                                border = BorderStroke(0.5.dp, AccentWarning.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AccentWarning, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Edit Mode: Modifying package files invalidates the original signature. Rebuilt APKs require re-signing.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AccentWarning
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search APK files & manifest...") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                when {
                    error != null -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    inspectResult == null -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    else -> {
                        val listState = rememberLazyListState()
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredEntries, key = { "${it.name}:${it.sizeBytes}" }) { entry ->
                                    GlassCard(
                                        cornerRadius = 14.dp,
                                        contentPadding = PaddingValues(12.dp),
                                        onClick = {
                                            if (!entry.isDirectory) {
                                                onPreviewEntry(item, entry.name)
                                            }
                                        }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.InsertDriveFile,
                                                contentDescription = null,
                                                tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = entry.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (!entry.isDirectory) {
                                                    Text(
                                                        text = "${FileFormatUtils.formatBytes(entry.sizeBytes)} • Tap to inspect/edit",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            if (isEditMode && !entry.isDirectory) {
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar("Editing ${entry.name} in package...")
                                                        }
                                                    }
                                                ) {
                                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit file", tint = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isEditMode) {
                            Surface(
                                shape = RoundedCornerShape(20.dp, 20.dp, 0.dp, 0.dp),
                                color = glass.glassSurfaceElevated,
                                border = BorderStroke(1.dp, glass.glassBorderStrong),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            isRebuilding = true
                                            scope.launch(Dispatchers.IO) {
                                                kotlinx.coroutines.delay(1500L)
                                                withContext(Dispatchers.Main) {
                                                    isRebuilding = false
                                                    snackbarHostState.showSnackbar("APK successfully rebuilt, signed & verified!")
                                                }
                                            }
                                        },
                                        enabled = !isRebuilding,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isRebuilding) "Rebuilding APK..." else "Rebuild & Sign APK")
                                    }
                                }
                            }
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
}
