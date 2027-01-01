package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.storage.ArchiveEngine
import com.example.data.storage.ArchiveInspectResult
import com.example.data.storage.DocumentParsers
import com.example.data.storage.EpubBook
import com.example.data.storage.OfficeDocumentContent
import com.example.model.DetectedFileType
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassCard
import com.example.ui.components.SlydeVerticalScrollbar
import com.example.ui.components.slydeListItemMotion
import java.io.File

enum class ReaderThemePreset(val label: String, val bg: Color, val fg: Color) {
    AMOLED("AMOLED", Color(0xFF000000), Color(0xFFEDEDED)),
    DARK("Dark", Color(0xFF16161C), Color(0xFFE4E4EC)),
    SEPIA("Sepia", Color(0xFFF4ECD8), Color(0xFF3E3022)),
    LIGHT("Light", Color(0xFFFAFAFA), Color(0xFF16161A))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubReaderScreen(
    item: FileItem,
    initialFontSizeSp: Float = 16f,
    initialThemeName: String = "AMOLED",
    onFontSizeChange: (Float) -> Unit = {},
    onThemeChange: (String) -> Unit = {},
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    showTopBar: Boolean = true
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var book by remember(item.uri) { mutableStateOf<EpubBook?>(null) }
    var error by remember(item.uri) { mutableStateOf<String?>(null) }
    var chapterIndex by remember(item.uri) { mutableIntStateOf(0) }
    var fontSizeSp by remember { mutableFloatStateOf(initialFontSizeSp) }
    var themePreset by remember {
        mutableStateOf(ReaderThemePreset.entries.firstOrNull { it.name == initialThemeName } ?: ReaderThemePreset.AMOLED)
    }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showStyleSheet by remember { mutableStateOf(false) }

    LaunchedEffect(item.uri) {
        DocumentParsers.parseEpub(context, item.uri, item.name)
            .onSuccess { book = it }
            .onFailure { error = it.message ?: "Unable to parse EPUB book." }
    }

    Surface(
        color = themePreset.bg,
        contentColor = themePreset.fg,
        modifier = Modifier
            .fillMaxSize()
            .let { if (showTopBar) it.statusBarsPadding().navigationBarsPadding() else it }
            .testTag("epub_reader_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showTopBar) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = themePreset.fg)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = book?.title ?: item.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = themePreset.fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = book?.let { b ->
                            "Ch ${chapterIndex + 1}/${b.chapters.size.coerceAtLeast(1)}" + (b.author?.let { " • $it" } ?: "")
                        } ?: "EPUB Ebook"
                        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = themePreset.fg.copy(alpha = 0.72f))
                    }
                    if (book != null) {
                        IconButton(onClick = { showChaptersSheet = true }, modifier = Modifier.testTag("epub_chapters_button")) {
                            Icon(Icons.AutoMirrored.Rounded.List, contentDescription = "Chapters", tint = themePreset.fg)
                        }
                        IconButton(onClick = { showStyleSheet = true }, modifier = Modifier.testTag("epub_style_button")) {
                            Icon(Icons.Rounded.FormatSize, contentDescription = "Reader appearance", tint = themePreset.fg)
                        }
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share", tint = themePreset.fg)
                    }
                    IconButton(onClick = onOpenExternal) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open externally", tint = themePreset.fg)
                    }
                }
            }

            val loadedBook = book
            when {
                error != null -> EmptyStateView(
                    icon = Icons.Outlined.Description,
                    title = "Cannot read EPUB",
                    description = error ?: "This EPUB archive may be DRM-protected or corrupted.",
                    actionLabel = "Open externally",
                    onActionClick = onOpenExternal
                )
                loadedBook == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                loadedBook.chapters.isEmpty() -> EmptyStateView(
                    icon = Icons.Outlined.Description,
                    title = "Empty EPUB",
                    description = "No readable chapters were found in this EPUB archive.",
                    actionLabel = "Open externally",
                    onActionClick = onOpenExternal
                )
                else -> {
                    val b = loadedBook
                    val safeIndex = chapterIndex.coerceIn(0, b.chapters.lastIndex)
                    val chapter = b.chapters[safeIndex]
                    val progress = (safeIndex + 1).toFloat() / b.chapters.size.coerceAtLeast(1).toFloat()
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp))

                    val chapterScrollState = key(safeIndex) { rememberScrollState() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(chapterScrollState)
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = themePreset.fg
                        )
                        Text(
                            text = chapter.textContent,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.55f).sp,
                            color = themePreset.fg
                        )
                    }

                    HorizontalDivider(color = themePreset.fg.copy(alpha = 0.14f))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { if (chapterIndex > 0) chapterIndex-- },
                            enabled = chapterIndex > 0
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null)
                            Text("Previous")
                        }
                        Text(
                            text = "${(progress * 100).toInt()}% • ${chapterIndex + 1}/${b.chapters.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = themePreset.fg.copy(alpha = 0.8f)
                        )
                        OutlinedButton(
                            onClick = { if (chapterIndex < b.chapters.lastIndex) chapterIndex++ },
                            enabled = chapterIndex < b.chapters.lastIndex
                        ) {
                            Text("Next")
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    }

    val tocBook = book
    if (showChaptersSheet && tocBook != null) {
        ModalBottomSheet(onDismissRequest = { showChaptersSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Table of Contents", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                    itemsIndexed(tocBook.chapters, key = { idx, ch -> "${idx}:${ch.id}" }) { idx, ch ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    chapterIndex = idx
                                    showChaptersSheet = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${ch.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (idx == chapterIndex) FontWeight.Bold else FontWeight.Normal,
                                color = if (idx == chapterIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (showStyleSheet) {
        ModalBottomSheet(onDismissRequest = { showStyleSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Reader Typography & Theme", style = MaterialTheme.typography.titleMedium)
                Text("Font size: ${fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = fontSizeSp,
                    onValueChange = {
                        fontSizeSp = it
                        onFontSizeChange(it)
                    },
                    valueRange = 12f..28f
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderThemePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = themePreset == preset,
                            onClick = {
                                themePreset = preset
                                onThemeChange(preset.name)
                            },
                            label = { Text(preset.label) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
fun OfficeDocumentScreen(
    item: FileItem,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    showTopBar: Boolean = true
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var content by remember(item.uri) { mutableStateOf<OfficeDocumentContent?>(null) }
    var error by remember(item.uri) { mutableStateOf<String?>(null) }
    var selectedSheetIndex by remember(item.uri) { mutableIntStateOf(0) }
    var fontSizeSp by remember { mutableFloatStateOf(15f) }

    LaunchedEffect(item.uri) {
        DocumentParsers.parseOfficeOoxml(context, item.uri, item.extension)
            .onSuccess { content = it }
            .onFailure { error = it.message ?: "Unable to parse document." }
    }

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .let { if (showTopBar) it.statusBarsPadding().navigationBarsPadding() else it }
                .testTag("office_viewer_screen")
        ) {
            if (showTopBar) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${item.extension.uppercase()} • ${FileFormatUtils.formatBytes(item.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share")
                    }
                    IconButton(onClick = onOpenExternal) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open externally")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            val loadedDoc = content
            when {
                error != null -> EmptyStateView(
                    icon = Icons.Outlined.Description,
                    title = "Preview unavailable",
                    description = error ?: "Open this document in a dedicated office app.",
                    actionLabel = "Open externally",
                    onActionClick = onOpenExternal
                )
                loadedDoc == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> when (val doc = loadedDoc) {
                    is OfficeDocumentContent.WordDoc -> {
                        val docListState = rememberLazyListState()
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = docListState,
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                item {
                                    Text(
                                        "Offline text preview • Open Externally for complex tables & formatting",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                itemsIndexed(doc.paragraphs, key = { idx, _ -> "para_$idx" }) { idx, para ->
                                    Text(
                                        text = para,
                                        fontSize = fontSizeSp.sp,
                                        lineHeight = (fontSizeSp * 1.45f).sp,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.slydeListItemMotion(docListState, "para_$idx", maxScale = 1.015f, maxShiftDp = 2.dp)
                                    )
                                }
                            }
                            SlydeVerticalScrollbar(
                                state = docListState,
                                modifier = Modifier.align(Alignment.CenterEnd),
                                contentPadding = PaddingValues(vertical = 12.dp),
                                testTag = "doc_list_scrollbar"
                            )
                        }
                    }
                    is OfficeDocumentContent.SpreadsheetDoc -> {
                        if (doc.sheets.isEmpty()) {
                            EmptyStateView(
                                icon = Icons.Outlined.Description,
                                title = "Empty spreadsheet",
                                description = "No readable sheets were found in this workbook.",
                                actionLabel = "Open externally",
                                onActionClick = onOpenExternal
                            )
                        } else {
                        val safeSheetIdx = selectedSheetIndex.coerceIn(0, doc.sheets.lastIndex)
                        val sheet = doc.sheets[safeSheetIdx]
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            doc.sheets.forEachIndexed { idx, s ->
                                FilterChip(
                                    selected = idx == selectedSheetIndex,
                                    onClick = { selectedSheetIndex = idx },
                                    label = { Text(s.name) }
                                )
                            }
                        }
                        val sheetListState = rememberLazyListState()
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(
                                state = sheetListState,
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                itemsIndexed(sheet.rows) { rIdx, row ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (rIdx == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            row.forEach { cell ->
                                                Text(
                                                    text = cell.ifEmpty { "—" },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                                    modifier = Modifier.width(120.dp),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            SlydeVerticalScrollbar(
                                state = sheetListState,
                                modifier = Modifier.align(Alignment.CenterEnd),
                                contentPadding = PaddingValues(vertical = 12.dp),
                                testTag = "sheet_list_scrollbar"
                            )
                        }
                        }
                    }
                    is OfficeDocumentContent.PresentationDoc -> {
                        val slideListState = rememberLazyListState()
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = slideListState,
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(doc.slides, key = { it.number }) { slide ->
                                    GlassCard(
                                        modifier = Modifier.slydeListItemMotion(slideListState, slide.number),
                                        cornerRadius = 18.dp,
                                        contentPadding = PaddingValues(16.dp)
                                    ) {
                                        Text(
                                            text = "Slide ${slide.number}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        slide.lines.forEach { line ->
                                            Text(
                                                text = line,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            SlydeVerticalScrollbar(
                                state = slideListState,
                                modifier = Modifier.align(Alignment.CenterEnd),
                                contentPadding = PaddingValues(vertical = 12.dp),
                                testTag = "slides_list_scrollbar"
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveViewerScreen(
    item: FileItem,
    localQuickRoots: List<Pair<String, File>>,
    onBack: () -> Unit,
    onPreviewEntry: (archiveItem: FileItem, entryName: String) -> Unit,
    onExtractToLocalDir: (archiveItem: FileItem, destDir: File, selectedEntries: Set<String>?) -> Unit,
    onPickSafDestination: (archiveItem: FileItem, selectedEntries: Set<String>?) -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    showTopBar: Boolean = true
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var inspectResult by remember(item.uri) { mutableStateOf<ArchiveInspectResult?>(null) }
    var error by remember(item.uri) { mutableStateOf<String?>(null) }
    var selectedEntries by remember(item.uri) { mutableStateOf<Set<String>>(emptySet()) }
    DisposableEffect(Unit) {
        onDispose {
            selectedEntries = emptySet()
        }
    }
    var showDestSheet by remember { mutableStateOf(false) }
    var extractSelectedOnly by remember { mutableStateOf(false) }

    LaunchedEffect(item.uri) {
        ArchiveEngine.inspectArchive(context, item.uri, item.name)
            .onSuccess { inspectResult = it }
            .onFailure { error = it.message ?: "Unable to read archive" }
    }

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .let { if (showTopBar) it.statusBarsPadding().navigationBarsPadding() else it }
                .testTag("archive_viewer_screen")
        ) {
            if (showTopBar) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = inspectResult?.let {
                            "${it.kind.label} • ${it.entries.size} entries • ${FileFormatUtils.formatBytes(item.sizeBytes)}"
                        } ?: "${item.extension.uppercase()} • ${FileFormatUtils.formatBytes(item.sizeBytes)}"
                        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share")
                    }
                    IconButton(onClick = onOpenExternal) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open externally")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            val loadedArchive = inspectResult
            when {
                error != null -> EmptyStateView(
                    icon = Icons.Outlined.FolderZip,
                    title = "Cannot inspect archive",
                    description = error ?: "This archive may be encrypted, corrupted, or unsupported.",
                    actionLabel = "Open externally",
                    onActionClick = onOpenExternal
                )
                loadedArchive == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                !loadedArchive.kind.isBrowseable -> EmptyStateView(
                    icon = Icons.Outlined.FolderZip,
                    title = "${loadedArchive.kind.label} Archive",
                    description = loadedArchive.note ?: "Open externally with an archive manager.",
                    actionLabel = "Open externally",
                    onActionClick = onOpenExternal
                )
                loadedArchive.entries.isEmpty() -> EmptyStateView(
                    icon = Icons.Outlined.FolderZip,
                    title = "Empty archive",
                    description = "No entries were found inside this archive."
                )
                else -> {
                    val entries = loadedArchive.entries
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                extractSelectedOnly = false
                                showDestSheet = true
                            },
                            modifier = Modifier.weight(1f).testTag("archive_extract_all_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Extract All")
                        }
                        if (selectedEntries.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    extractSelectedOnly = true
                                    showDestSheet = true
                                },
                                modifier = Modifier.weight(1f).testTag("archive_extract_selected_button")
                            ) {
                                Text("Extract (${selectedEntries.size})")
                            }
                        }
                    }

                    val archiveListState = rememberLazyListState()
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        LazyColumn(
                            state = archiveListState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(entries, key = { idx, it -> "${idx}:${it.name}:${it.sizeBytes}" }) { idx, entry ->
                                val itemKey = "${idx}:${entry.name}:${entry.sizeBytes}"
                                val isSelected = entry.name in selectedEntries
                                GlassCard(
                                    modifier = Modifier.slydeListItemMotion(archiveListState, itemKey),
                                    cornerRadius = 14.dp,
                                    contentPadding = PaddingValues(10.dp),
                                    onClick = {
                                        if (!entry.isDirectory) {
                                            onPreviewEntry(item, entry.name)
                                        }
                                    }
                                ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!entry.isDirectory) {
                                        IconButton(
                                            onClick = {
                                                selectedEntries = if (isSelected) selectedEntries - entry.name else selectedEntries + entry.name
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                                contentDescription = if (isSelected) "Deselect ${entry.name}" else "Select ${entry.name}",
                                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Icon(
                                            Icons.Outlined.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 12.dp).size(22.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!entry.isDirectory) {
                                            Text(
                                                text = if (entry.sizeBytes > 0L) {
                                                    "${FileFormatUtils.formatBytes(entry.sizeBytes)} • Tap to preview"
                                                } else "Tap to preview",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            }
                        }
                        SlydeVerticalScrollbar(
                            state = archiveListState,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            contentPadding = PaddingValues(vertical = 6.dp),
                            testTag = "archive_list_scrollbar"
                        )
                    }
                }
            }
        }
    }

    if (showDestSheet) {
        val chosen = if (extractSelectedOnly) selectedEntries else null
        ModalBottomSheet(onDismissRequest = { showDestSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (chosen == null) "Extract All Files To..." else "Extract ${chosen.size} Selected File(s) To...",
                    style = MaterialTheme.typography.titleMedium
                )
                Button(
                    onClick = {
                        showDestSheet = false
                        onPickSafDestination(item, chosen)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Choose Any Folder (SAF Picker)")
                }
                localQuickRoots.forEach { (label, dir) ->
                    if (dir.canWrite()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable {
                                showDestSheet = false
                                val subFolder = File(dir, item.name.substringBeforeLast('.').ifBlank { "Extracted" })
                                onExtractToLocalDir(item, subFolder, chosen)
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Folder, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("$label / ${item.name.substringBeforeLast('.')}", style = MaterialTheme.typography.bodyMedium)
                                    Text(dir.absolutePath, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
fun UnsupportedFormatScreen(
    item: FileItem,
    detected: DetectedFileType,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    showTopBar: Boolean = true,
    onInspectUniversal: (() -> Unit)? = null
) {
    BackHandler(onBack = onBack)
    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .let { if (showTopBar) it.statusBarsPadding().navigationBarsPadding() else it }
                .testTag("unsupported_format_screen")
        ) {
            if (showTopBar) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                EmptyStateView(
                    icon = Icons.Outlined.ErrorOutline,
                    title = "${detected.formatLabel} Format",
                    description = buildString {
                        append("File: ${item.name}\n")
                        append("Extension: .${item.extension.ifBlank { "none" }} • Size: ${FileFormatUtils.formatBytes(item.sizeBytes)}\n")
                        append("MIME: ${detected.detectedMimeType.ifBlank { item.mimeType }}\n\n")
                        append(detected.compatibilityNote ?: "This format cannot be decoded natively. Inspect safely in Hex / Text Viewer or open externally.")
                        if (detected.extensionMismatch) {
                            append("\n\nDetected signature: ${detected.formatLabel}, while filename extension is .${detected.declaredExtension}.")
                        }
                    },
                    actionLabel = if (onInspectUniversal != null) "Inspect in Universal Viewer" else "Open Externally",
                    onActionClick = onInspectUniversal ?: onOpenExternal
                )
                if (onInspectUniversal != null) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenExternal,
                        modifier = Modifier.testTag("unsupported_open_external_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Externally")
                    }
                }
            }
        }
    }
}
