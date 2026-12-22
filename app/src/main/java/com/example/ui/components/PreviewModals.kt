package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.example.data.media.MediaDecoderModule
import com.example.data.storage.DocumentParsers
import com.example.data.storage.FileSystemRepository
import com.example.data.storage.ZipEntryInfo
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.screens.ReaderThemePreset
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextCodePreviewScreen(
    item: FileItem,
    fileSystemRepo: FileSystemRepository,
    initialFontSizeSp: Float = 14f,
    initialThemeName: String = "AMOLED",
    onFontSizeChange: (Float) -> Unit = {},
    onThemeChange: (String) -> Unit = {},
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    showTopBar: Boolean = true
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var rawText by remember(item.uri) { mutableStateOf<String?>(null) }
    var truncated by remember(item.uri) { mutableStateOf(false) }
    var error by remember(item.uri) { mutableStateOf<String?>(null) }

    val extLower = item.extension.lowercase(Locale.ROOT)
    val isRtfOrHtml = extLower in setOf("rtf", "html", "htm")
    var formattedMode by remember(item.uri) { mutableStateOf(isRtfOrHtml) }
    var fontSizeSp by remember { mutableFloatStateOf(initialFontSizeSp) }
    var themePreset by remember {
        mutableStateOf(ReaderThemePreset.entries.firstOrNull { it.name == initialThemeName } ?: ReaderThemePreset.AMOLED)
    }
    var showStyleSheet by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchIdx by remember { mutableIntStateOf(0) }
    val scrollState = rememberScrollState()

    LaunchedEffect(item.uri) {
        fileSystemRepo.readTextPreview(item.uri)
            .onSuccess { (content, wasTruncated) ->
                rawText = content
                truncated = wasTruncated
            }
            .onFailure { err ->
                error = err.message ?: "Unable to read file"
            }
    }

    val displayedText = remember(rawText, formattedMode, extLower) {
        val raw = rawText ?: return@remember ""
        when {
            !formattedMode -> raw
            extLower == "rtf" -> DocumentParsers.extractReadableRtf(raw)
            extLower in setOf("html", "htm") -> DocumentParsers.extractReadableHtml(raw)
            else -> raw
        }
    }

    val matchOffsets = remember(displayedText, searchQuery) {
        if (searchQuery.isBlank()) emptyList()
        else {
            val matches = mutableListOf<Int>()
            var idx = displayedText.indexOf(searchQuery, ignoreCase = true)
            while (idx >= 0 && matches.size < 300) {
                matches.add(idx)
                idx = displayedText.indexOf(searchQuery, idx + searchQuery.length.coerceAtLeast(1), ignoreCase = true)
            }
            matches
        }
    }

    LaunchedEffect(matchOffsets) {
        activeMatchIdx = 0
    }

    Surface(
        color = themePreset.bg,
        contentColor = themePreset.fg,
        modifier = Modifier
            .fillMaxSize()
            .let { if (showTopBar) it.statusBarsPadding().navigationBarsPadding() else it }
            .testTag("text_code_preview_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showTopBar) {
                PreviewTopBar(
                    title = item.name,
                    subtitle = "${FileFormatUtils.formatBytes(item.sizeBytes)} • ${item.extension.uppercase().ifEmpty { "TEXT" }}",
                    tint = themePreset.fg,
                    onBack = onBack,
                    onOpenExternal = onOpenExternal,
                    onShare = onShare,
                    extraActions = {
                        IconButton(onClick = { showSearchBar = !showSearchBar }, modifier = Modifier.testTag("text_search_toggle")) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search text", tint = themePreset.fg)
                        }
                        IconButton(onClick = { showStyleSheet = true }, modifier = Modifier.testTag("text_style_toggle")) {
                            Icon(Icons.Rounded.FormatSize, contentDescription = "Font & theme", tint = themePreset.fg)
                        }
                    }
                )
            }

            if (showSearchBar) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search in file...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("text_search_input")
                    )
                    if (matchOffsets.isNotEmpty()) {
                        Text(
                            text = "${activeMatchIdx + 1}/${matchOffsets.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = themePreset.fg
                        )
                        IconButton(onClick = {
                            activeMatchIdx = if (activeMatchIdx > 0) activeMatchIdx - 1 else matchOffsets.lastIndex
                            val frac = matchOffsets[activeMatchIdx].toFloat() / displayedText.length.coerceAtLeast(1)
                            scope.launch { scrollState.animateScrollTo((scrollState.maxValue * frac).toInt()) }
                        }) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match", tint = themePreset.fg)
                        }
                        IconButton(onClick = {
                            activeMatchIdx = (activeMatchIdx + 1) % matchOffsets.size
                            val frac = matchOffsets[activeMatchIdx].toFloat() / displayedText.length.coerceAtLeast(1)
                            scope.launch { scrollState.animateScrollTo((scrollState.maxValue * frac).toInt()) }
                        }) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match", tint = themePreset.fg)
                        }
                    }
                }
            }

            if (isRtfOrHtml && rawText != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = formattedMode,
                        onClick = { formattedMode = true },
                        label = { Text("Readable") }
                    )
                    FilterChip(
                        selected = !formattedMode,
                        onClick = { formattedMode = false },
                        label = { Text("Raw Source") }
                    )
                }
            }

            when {
                error != null -> EmptyStateView(
                    icon = Icons.Outlined.InsertDriveFile,
                    title = "Preview unavailable",
                    description = error ?: "This file could not be read.",
                    actionLabel = "Open externally",
                    onActionClick = onOpenExternal
                )
                rawText == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> {
                    if (truncated) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "Showing first 256 KB to keep scrolling smooth. Open externally for the full file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    val annotated = remember(displayedText, matchOffsets, searchQuery, activeMatchIdx) {
                        if (searchQuery.isBlank() || matchOffsets.isEmpty()) {
                            buildAnnotatedString { append(displayedText) }
                        } else {
                            buildAnnotatedString {
                                append(displayedText)
                                matchOffsets.forEachIndexed { idx, start ->
                                    val end = (start + searchQuery.length).coerceAtMost(displayedText.length)
                                    val bg = if (idx == activeMatchIdx) Color(0xFFFFD54F) else Color(0x6655C8FF)
                                    val fg = if (idx == activeMatchIdx) Color.Black else themePreset.fg
                                    addStyle(SpanStyle(background = bg, color = fg, fontWeight = FontWeight.SemiBold), start, end)
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = annotated,
                            fontFamily = if (!formattedMode && extLower in setOf("json", "xml", "kt", "js", "html", "htm", "css", "py", "sh", "sql", "yaml", "yml", "csv")) {
                                JetBrainsMono
                            } else {
                                FontFamily.Default
                            },
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.48f).sp,
                            color = themePreset.fg
                        )
                    }
                }
            }
        }
    }

    if (showStyleSheet) {
        ModalBottomSheet(onDismissRequest = { showStyleSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Reader Appearance", style = MaterialTheme.typography.titleMedium)
                Text("Font size: ${fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = fontSizeSp,
                    onValueChange = {
                        fontSizeSp = it
                        onFontSizeChange(it)
                    },
                    valueRange = 11f..26f
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
fun ZipInspectorScreen(
    item: FileItem,
    fileSystemRepo: FileSystemRepository,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit
) {
    BackHandler(onBack = onBack)
    var entries by remember(item.uri) { mutableStateOf<List<ZipEntryInfo>?>(null) }
    var error by remember(item.uri) { mutableStateOf<String?>(null) }

    LaunchedEffect(item.uri) {
        fileSystemRepo.inspectZipArchive(item.uri)
            .onSuccess { entries = it }
            .onFailure { error = it.message ?: "Unable to read archive" }
    }

    AmbientBackdrop {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            PreviewTopBar(
                title = item.name,
                subtitle = "${entries?.size ?: 0} entries • ${FileFormatUtils.formatBytes(item.sizeBytes)}",
                onBack = onBack,
                onOpenExternal = onOpenExternal,
                onShare = onShare
            )
            when {
                error != null -> EmptyStateView(
                    icon = Icons.Outlined.FolderZip,
                    title = "Cannot inspect archive",
                    description = error ?: "This archive may be password-protected, damaged, or unsupported.",
                    actionLabel = "Open externally",
                    onActionClick = onOpenExternal
                )
                entries == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                entries.isNullOrEmpty() -> EmptyStateView(
                    icon = Icons.Outlined.FolderZip,
                    title = "Empty archive",
                    description = "No entries were found inside this ZIP file."
                )
                else -> {
                    val archiveListState = rememberLazyListState()
                    LazyColumn(
                        state = archiveListState,
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(entries.orEmpty(), key = { "${it.name}:${it.sizeBytes}" }) { entry ->
                            val entryKey = "${entry.name}:${entry.sizeBytes}"
                            GlassCard(
                                cornerRadius = 14.dp,
                                contentPadding = PaddingValues(12.dp),
                                modifier = Modifier.slydeListItemMotion(archiveListState, entryKey)
                            ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!entry.isDirectory) {
                                        Text(
                                            text = FileFormatUtils.formatBytes(entry.sizeBytes),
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
}

@Composable
fun PdfPreviewScreen(
    item: FileItem,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    showTopBar: Boolean = true
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var fitWidthMode by remember { mutableStateOf(false) }
    var showThumbnails by remember { mutableStateOf(true) }
    var showSearchBar by remember { mutableStateOf(false) }
    var pdfSearchQuery by remember { mutableStateOf("") }
    var pdfSearchStatus by remember { mutableStateOf<String?>(null) }
    val thumbnails = remember(item.uri) { mutableStateMapOf<Int, Bitmap>() }
    val renderMutex = remember(item.uri) { Mutex() }
    val scope = rememberCoroutineScope()

    val rendererHolder = remember(item.uri) {
        runCatching {
            val pfd: ParcelFileDescriptor? = context.contentResolver.openFileDescriptor(item.uri, "r")
            pfd?.let { PdfRenderer(it) to it }
        }.getOrElse {
            error = it.message ?: "Unable to open PDF"
            null
        }
    }

    DisposableEffect(rendererHolder) {
        pageCount = rendererHolder?.first?.pageCount ?: 0
        onDispose {
            runCatching { rendererHolder?.first?.close() }
            runCatching { rendererHolder?.second?.close() }
            bitmap?.let { if (!it.isRecycled) it.recycle() }
            bitmap = null
            thumbnails.values.forEach { bmp -> if (!bmp.isRecycled) bmp.recycle() }
            thumbnails.clear()
        }
    }

    LaunchedEffect(rendererHolder, currentPage) {
        val renderer = rendererHolder?.first ?: return@LaunchedEffect
        if (currentPage !in 0 until renderer.pageCount) return@LaunchedEffect
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        val rendered = renderMutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val page = renderer.openPage(currentPage)
                    val targetWidth = (page.width * 2).coerceIn(720, 1800)
                    val targetHeight = (page.height * targetWidth / page.width.coerceAtLeast(1)).coerceIn(720, 2600)
                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    bmp
                }.getOrNull()
            }
        }
        if (rendered != null) bitmap = rendered
        else error = "Could not render PDF page ${currentPage + 1}"
    }

    // Generate lightweight page thumbnails asynchronously only after first page renders
    LaunchedEffect(rendererHolder, pageCount, showThumbnails, bitmap != null) {
        val renderer = rendererHolder?.first ?: return@LaunchedEffect
        if (!showThumbnails || pageCount <= 1 || bitmap == null) return@LaunchedEffect
        val maxThumbs = minOf(pageCount, 30)
        for (idx in 0 until maxThumbs) {
            if (thumbnails.containsKey(idx)) continue
            val thumb = renderMutex.withLock {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val page = renderer.openPage(idx)
                        val w = 110
                        val h = (page.height * w / page.width.coerceAtLeast(1)).coerceIn(80, 180)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        bmp
                    }.getOrNull()
                }
            }
            if (thumb != null) thumbnails[idx] = thumb
        }
    }

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .let { if (showTopBar) it.statusBarsPadding().navigationBarsPadding() else it }
                .testTag("pdf_preview_screen")
        ) {
            if (showTopBar) {
                PreviewTopBar(
                    title = item.name,
                    subtitle = if (pageCount > 0) "Page ${currentPage + 1} of $pageCount" else "PDF Document",
                    onBack = onBack,
                    onOpenExternal = onOpenExternal,
                    onShare = onShare,
                    extraActions = {
                        IconButton(
                            onClick = { fitWidthMode = !fitWidthMode },
                            modifier = Modifier.testTag("pdf_fit_toggle")
                        ) {
                            Icon(
                                Icons.Outlined.FitScreen,
                                contentDescription = if (fitWidthMode) "Fit page" else "Fit width",
                                tint = if (fitWidthMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (pageCount > 1) {
                            IconButton(onClick = { showThumbnails = !showThumbnails }) {
                                Icon(
                                    Icons.Outlined.ViewCarousel,
                                    contentDescription = "Toggle page thumbnails",
                                    tint = if (showThumbnails) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        IconButton(onClick = { showSearchBar = !showSearchBar }, modifier = Modifier.testTag("pdf_search_button")) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search PDF text")
                        }
                    }
                )
            }

            if (showSearchBar) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (Build.VERSION.SDK_INT >= 35) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = pdfSearchQuery,
                                    onValueChange = { pdfSearchQuery = it },
                                    placeholder = { Text("Search text in PDF...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    val renderer = rendererHolder?.first ?: return@TextButton
                                    val q = pdfSearchQuery.trim()
                                    if (q.isEmpty()) return@TextButton
                                    scope.launch {
                                        val foundPage = renderMutex.withLock {
                                            withContext(Dispatchers.IO) {
                                                var matchPage: Int? = null
                                                for (pIdx in 0 until renderer.pageCount) {
                                                    val p = renderer.openPage(pIdx)
                                                    val res = runCatching {
                                                        val m = p.javaClass.getMethod("searchText", String::class.java)
                                                        (m.invoke(p, q) as? List<*>)?.isNotEmpty() == true
                                                    }.getOrDefault(false)
                                                    p.close()
                                                    if (res) {
                                                        matchPage = pIdx
                                                        break
                                                    }
                                                }
                                                matchPage
                                            }
                                        }
                                        if (foundPage != null) {
                                            currentPage = foundPage
                                            pdfSearchStatus = "Found \"$q\" on page ${foundPage + 1}"
                                        } else {
                                            pdfSearchStatus = "No matches for \"$q\""
                                        }
                                    }
                                }) { Text("Find") }
                            }
                            pdfSearchStatus?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "Android's built-in PdfRenderer does not support text search below Android 15.",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onOpenExternal) { Text("Open Externally") }
                            }
                        }
                    }
                }
            }

            when {
                error != null || rendererHolder == null -> EmptyStateView(
                    icon = Icons.Outlined.InsertDriveFile,
                    title = "Cannot preview PDF",
                    description = error ?: "This PDF may be password-protected or corrupted.",
                    actionLabel = "Open externally",
                    onActionClick = onOpenExternal
                )
                bitmap == null -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                                    scale = newScale
                                    if (newScale > 1f) {
                                        offsetX += pan.x
                                        offsetY += pan.y
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = "PDF Page ${currentPage + 1}",
                            contentScale = if (fitWidthMode) ContentScale.FillWidth else ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp)
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offsetX,
                                    translationY = offsetY
                                )
                        )
                    }
                    if (showThumbnails && pageCount > 1) {
                        val thumbIndices = remember(pageCount) { (0 until minOf(pageCount, 30)).toList() }
                        val thumbRowState = rememberLazyListState()
                        LazyRow(
                            state = thumbRowState,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(thumbIndices, key = { it }) { idx ->
                                val selected = idx == currentPage
                                val thumb = thumbnails[idx]
                                Box(
                                    modifier = Modifier
                                        .size(width = 52.dp, height = 68.dp)
                                        .slydeListItemMotion(thumbRowState, idx, isHorizontal = true)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White)
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { currentPage = idx },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = "Thumbnail page ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text("${idx + 1}", style = MaterialTheme.typography.labelSmall, color = Color.Black)
                                    }
                                }
                            }
                        }
                    }
                    if (pageCount > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { if (currentPage > 0) currentPage-- },
                                enabled = currentPage > 0
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous page")
                            }
                            Text(
                                text = "Page ${currentPage + 1} / $pageCount",
                                style = MaterialTheme.typography.labelLarge
                            )
                            IconButton(
                                onClick = { if (currentPage < pageCount - 1) currentPage++ },
                                enabled = currentPage < pageCount - 1
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next page")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerSheet(
    item: FileItem,
    onDismiss: () -> Unit,
    onShare: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(item.uri) {
        MediaDecoderModule.createAudioPlayer(context).apply {
            setMediaItem(MediaItem.fromUri(item.uri))
            prepare()
            playWhenReady = true
        }
    }
    var isPlaying by remember(item.uri) { mutableStateOf(true) }
    var positionMs by remember(item.uri) { mutableLongStateOf(0L) }
    var durationMs by remember(item.uri) { mutableLongStateOf(item.durationMillis.coerceAtLeast(1L)) }
    var errorMsg by remember(item.uri) { mutableStateOf<String?>(null) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player.duration > 0L) durationMs = player.duration
                if (playbackState == Player.STATE_ENDED) isPlaying = false
            }
            override fun onPlayerError(error: PlaybackException) {
                isPlaying = false
                errorMsg = error.localizedMessage ?: "Audio format not supported by device decoder."
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, isPlaying, errorMsg) {
        positionMs = player.currentPosition.coerceAtLeast(0L)
        if (player.duration > 0L) durationMs = player.duration
        while (isPlaying && errorMsg == null) {
            delay(250L)
            positionMs = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0L) durationMs = player.duration
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.AudioFile,
                    contentDescription = "Audio",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${FileFormatUtils.formatBytes(item.sizeBytes)} • ${item.extension.uppercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (errorMsg != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorMsg ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Slider(
                value = (positionMs.toFloat() / durationMs.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f),
                onValueChange = { frac ->
                    val target = (frac * durationMs).toLong()
                    positionMs = target
                    player.seekTo(target)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(FileFormatUtils.formatDuration(positionMs), style = MaterialTheme.typography.labelSmall)
                Text(FileFormatUtils.formatDuration(durationMs), style = MaterialTheme.typography.labelSmall)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share audio")
                }
                Surface(
                    onClick = { if (player.isPlaying) player.pause() else player.play() },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }
        }
    }
}

@Composable
private fun PreviewTopBar(
    title: String,
    subtitle: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    extraActions: @Composable () -> Unit = {}
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = tint)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint.copy(alpha = 0.7f),
                    maxLines = 1
                )
            }
            extraActions()
            IconButton(onClick = onShare) {
                Icon(Icons.Outlined.Share, contentDescription = "Share", tint = tint)
            }
            IconButton(onClick = onOpenExternal) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open externally", tint = tint)
            }
        }
        HorizontalDivider(color = tint.copy(alpha = 0.14f))
    }
}
