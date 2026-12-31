package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.example.data.installer.ApkBinaryInspectors
import com.example.data.installer.BinaryInspectionResult
import com.example.model.FileFormatUtils
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.highlightCodeAnnotatedString
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale

private const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024
private const val MAX_TEXT_EDIT_BYTES = 256 * 1024
private const val HEX_PAGE_SIZE = 4096
private const val MAX_IMAGE_DIM_PX = 2048

private enum class UniversalViewerMode {
    INSPECT,
    EDIT
}

private data class HexPageData(
    val offset: Long,
    val bytesRead: Int,
    val totalKnownBytes: Long,
    val hasMore: Boolean,
    val lines: List<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalFileViewerScreen(
    uri: Uri,
    fileName: String,
    mimeType: String = "",
    fileSizeBytes: Long = 0L,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val ext = remember(fileName) { FileFormatUtils.extractExtension(fileName).lowercase(Locale.ROOT) }
    val isTextFile = remember(ext, mimeType) {
        ext in setOf(
            "txt", "json", "xml", "html", "htm", "css", "js", "ts", "kt", "java",
            "py", "c", "cpp", "h", "hpp", "csv", "tsv", "md", "properties", "ini",
            "cfg", "conf", "yaml", "yml", "toml", "log", "sql", "sh", "bat", "gradle",
            "kts", "smali", "svg", "rtf"
        ) || mimeType.startsWith("text/")
    }
    val isImageFile = remember(ext, mimeType) {
        ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp") || mimeType.startsWith("image/")
    }

    var viewerMode by remember(uri) { mutableStateOf(UniversalViewerMode.INSPECT) }
    var textContent by remember(uri) { mutableStateOf<String?>(null) }
    var textTruncated by remember(uri) { mutableStateOf(false) }
    var textBytesLoaded by remember(uri) { mutableIntStateOf(0) }
    var binaryInspection by remember(uri) { mutableStateOf<BinaryInspectionResult?>(null) }
    var imageBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var imageMeta by remember(uri) { mutableStateOf<String?>(null) }
    var svgBytes by remember(uri) { mutableStateOf<ByteArray?>(null) }
    var hexPage by remember(uri) { mutableStateOf<HexPageData?>(null) }
    var hexOffset by remember(uri) { mutableLongStateOf(0L) }
    var isLoading by remember(uri) { mutableStateOf(true) }
    var loadError by remember(uri) { mutableStateOf<String?>(null) }
    var searchQuery by remember(uri) { mutableStateOf("") }
    var showHexFallback by remember(uri) { mutableStateOf(false) }
    var isSaving by remember(uri) { mutableStateOf(false) }

    val isSvgFile = ext == "svg" || mimeType == "image/svg+xml"
    val svgImageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(SvgDecoder.Factory()) }
            .build()
    }
    val isDark = MaterialTheme.colorScheme.surface.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.5f
    }

    LaunchedEffect(uri, isTextFile, isImageFile, isSvgFile, showHexFallback, hexOffset) {
        isLoading = true
        loadError = null
        withContext(Dispatchers.IO) {
            runCatching {
                if (showHexFallback) {
                    hexPage = readHexPage(context, uri, hexOffset, HEX_PAGE_SIZE, fileSizeBytes)
                    return@runCatching
                }

                // First peek bounded header bytes so binary AXML / DEX / ARSC / ELF are decoded cleanly
                // instead of being misread as garbled UTF-8 text (e.g. compiled AndroidManifest.xml).
                val header = context.contentResolver.openInputStream(uri)?.use { inp ->
                    val buf = ByteArray(32)
                    var got = 0
                    while (got < buf.size) {
                        val r = inp.read(buf, got, buf.size - got)
                        if (r <= 0) break
                        got += r
                    }
                    buf.copyOf(got)
                } ?: ByteArray(0)

                val isBinaryAndroid = ApkBinaryInspectors.isBinaryAxml(header) ||
                    ApkBinaryInspectors.isDex(header) ||
                    ApkBinaryInspectors.isResourcesArsc(header) ||
                    ApkBinaryInspectors.isElf(header)

                when {
                    isBinaryAndroid -> {
                        val bounded = context.contentResolver.openInputStream(uri)?.use { inp ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            val cap = 2 * 1024 * 1024
                            var total = 0
                            while (total < cap) {
                                val r = inp.read(buf, 0, minOf(buf.size, cap - total))
                                if (r <= 0) break
                                out.write(buf, 0, r)
                                total += r
                            }
                            out.toByteArray()
                        } ?: ByteArray(0)
                        val inspected = ApkBinaryInspectors.detectAndInspect(fileName, bounded)
                        if (inspected != null) {
                            binaryInspection = inspected
                            textContent = inspected.decodedContent
                            textTruncated = true
                        } else {
                            showHexFallback = true
                            hexPage = readHexPage(context, uri, 0L, HEX_PAGE_SIZE, fileSizeBytes)
                        }
                    }
                    isSvgFile -> {
                        val bounded = context.contentResolver.openInputStream(uri)?.use { inp ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            val cap = MAX_TEXT_PREVIEW_BYTES
                            var total = 0
                            while (total < cap) {
                                val r = inp.read(buf, 0, minOf(buf.size, cap - total))
                                if (r <= 0) break
                                out.write(buf, 0, r)
                                total += r
                            }
                            out.toByteArray()
                        } ?: ByteArray(0)
                        svgBytes = bounded
                        textContent = String(bounded, Charsets.UTF_8)
                    }
                    isTextFile -> {
                        val (content, truncated, bytesRead) = readBoundedUtf8Text(
                            context = context,
                            uri = uri,
                            maxBytes = MAX_TEXT_PREVIEW_BYTES
                        )
                        textContent = content
                        textTruncated = truncated
                        textBytesLoaded = bytesRead
                    }
                    isImageFile -> {
                        val (bmp, info) = decodeBoundedImage(context, uri, MAX_IMAGE_DIM_PX)
                        if (bmp == null) {
                            showHexFallback = true
                            hexPage = readHexPage(context, uri, 0L, HEX_PAGE_SIZE, fileSizeBytes)
                        } else {
                            imageBitmap = bmp
                            imageMeta = info
                        }
                    }
                    else -> {
                        showHexFallback = true
                        hexPage = readHexPage(context, uri, hexOffset, HEX_PAGE_SIZE, fileSizeBytes)
                    }
                }
            }.onFailure { err ->
                Log.w("UniversalFileViewer", "Failed loading $fileName ($uri)", err)
                loadError = err.message ?: "Unable to read this file safely."
            }
        }
        isLoading = false
    }

    DisposableEffect(uri) {
        onDispose {
            imageBitmap = null
        }
    }

    val textLines = remember(textContent, searchQuery) {
        val raw = textContent ?: return@remember emptyList<String>()
        val all = raw.split('\n')
        if (searchQuery.isBlank()) all
        else all.filter { it.contains(searchQuery, ignoreCase = true) }
    }

    val canDirectEdit = isTextFile && binaryInspection == null && !showHexFallback && !textTruncated && textBytesLoaded <= MAX_TEXT_EDIT_BYTES

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("universal_viewer_screen")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = glass.glassSurfaceElevated,
                    border = BorderStroke(1.dp, glass.glassBorderStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("universal_viewer_back")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 6.dp)
                            ) {
                                Text(
                                    text = fileName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitleMode = when {
                                    showHexFallback -> "Binary / Hex Inspector"
                                    binaryInspection != null -> binaryInspection?.title ?: "Binary Inspector"
                                    isSvgFile -> "SVG Vector Preview"
                                    isTextFile -> if (viewerMode == UniversalViewerMode.EDIT) "Text / Code Editor" else "Text / Code Inspector"
                                    isImageFile -> imageMeta ?: "Image Preview"
                                    else -> "Binary / Hex Inspector"
                                }
                                Text(
                                    text = "${ext.uppercase(Locale.ROOT).ifBlank { "FILE" }} • $subtitleMode",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isTextFile || binaryInspection != null || isSvgFile) {
                                TextButton(
                                    onClick = {
                                        showHexFallback = !showHexFallback
                                        if (showHexFallback) viewerMode = UniversalViewerMode.INSPECT
                                    },
                                    modifier = Modifier.testTag("universal_toggle_hex")
                                ) {
                                    Text(if (showHexFallback) "Preview" else "Hex")
                                }
                            }
                            IconButton(onClick = onShare) {
                                Icon(Icons.Outlined.Share, contentDescription = "Share")
                            }
                            IconButton(onClick = onOpenExternal) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open externally")
                            }
                        }

                        if (isTextFile && !showHexFallback) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = viewerMode == UniversalViewerMode.INSPECT,
                                    onClick = { viewerMode = UniversalViewerMode.INSPECT },
                                    label = { Text("Inspect Mode") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("universal_inspect_chip")
                                )
                                FilterChip(
                                    selected = viewerMode == UniversalViewerMode.EDIT,
                                    enabled = canDirectEdit,
                                    onClick = {
                                        if (canDirectEdit) viewerMode = UniversalViewerMode.EDIT
                                    },
                                    label = {
                                        Text(
                                            when {
                                                canDirectEdit -> "Edit Mode"
                                                binaryInspection != null -> "Read-Only (Binary)"
                                                else -> "Read-Only (>256 KB)"
                                            }
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("universal_edit_chip")
                                )
                            }
                            if (viewerMode == UniversalViewerMode.INSPECT) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Filter lines...") },
                                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp)
                                        .testTag("universal_search_input")
                                )
                            }
                        }
                    }
                }

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    loadError != null -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            GlassCard(cornerRadius = 18.dp, contentPadding = PaddingValues(18.dp)) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "Could not load file",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = loadError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(onClick = onOpenExternal) {
                                        Text("Open Externally")
                                    }
                                }
                            }
                        }
                    }
                    !showHexFallback && isSvgFile && svgBytes != null -> {
                        val safeSvg = svgBytes ?: ByteArray(0)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp)
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(safeSvg)
                                        .crossfade(true)
                                        .build(),
                                    imageLoader = svgImageLoader,
                                    contentDescription = fileName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp)
                                )
                            }
                            textContent?.let { src ->
                                val lines = remember(src) { src.lines().take(1200) }
                                GlassCard(
                                    cornerRadius = 16.dp,
                                    contentPadding = PaddingValues(12.dp),
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                ) {
                                    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        itemsIndexed(lines, key = { idx, _ -> "svg_$idx" }) { idx, line ->
                                            Text(
                                                text = highlightCodeAnnotatedString("${idx + 1}: $line", fileName, isDark),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    !showHexFallback && (isTextFile || binaryInspection != null) && textContent != null -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (textTruncated) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AccentWarning.copy(alpha = 0.14f),
                                    border = BorderStroke(0.8.dp, AccentWarning.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = AccentWarning,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (binaryInspection != null) {
                                                binaryInspection?.summaryLines?.joinToString(" • ").orEmpty()
                                            } else {
                                                "Large file preview capped at ${FileFormatUtils.formatBytes(MAX_TEXT_PREVIEW_BYTES.toLong())} to prevent memory exhaustion. Direct editing is disabled for partial previews."
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AccentWarning
                                        )
                                    }
                                }
                            }

                            GlassCard(
                                cornerRadius = 16.dp,
                                contentPadding = PaddingValues(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                if (viewerMode == UniversalViewerMode.EDIT && canDirectEdit) {
                                    val editable = textContent.orEmpty()
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = editable,
                                            onValueChange = { textContent = it },
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .testTag("code_editor_input"),
                                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp
                                            )
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = {
                                                    val payload = textContent.orEmpty()
                                                    isSaving = true
                                                    scope.launch {
                                                        val saveResult = withContext(Dispatchers.IO) {
                                                            writeUtf8Safely(context, uri, payload)
                                                        }
                                                        isSaving = false
                                                        saveResult.onSuccess {
                                                            snackbarHostState.showSnackbar("Changes saved.")
                                                        }.onFailure { err ->
                                                            Log.w("UniversalFileViewer", "Save failed for $uri", err)
                                                            snackbarHostState.showSnackbar(
                                                                err.message ?: "Save failed. File may be read-only."
                                                            )
                                                        }
                                                    }
                                                },
                                                enabled = !isSaving,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("universal_save_button")
                                            ) {
                                                Icon(Icons.Rounded.Save, contentDescription = null)
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (isSaving) "Saving..." else "Save Changes")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val payload = textContent.orEmpty()
                                                    isSaving = true
                                                    scope.launch {
                                                        val copyRes = withContext(Dispatchers.IO) {
                                                            saveCopyToEditedDir(context, fileName, payload)
                                                        }
                                                        isSaving = false
                                                        copyRes.onSuccess { savedFile ->
                                                            snackbarHostState.showSnackbar("Saved copy: ${savedFile.name}")
                                                        }.onFailure { err ->
                                                            snackbarHostState.showSnackbar("Copy failed: ${err.message}")
                                                        }
                                                    }
                                                },
                                                enabled = !isSaving,
                                                modifier = Modifier.testTag("universal_save_copy_button")
                                            ) {
                                                Text("Save Copy")
                                            }
                                        }
                                    }
                                } else {
                                    val listState = rememberLazyListState()
                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        itemsIndexed(
                                            items = textLines,
                                            key = { idx, _ -> "ln_$idx" }
                                        ) { idx, line ->
                                            val displayName = if (binaryInspection != null) "decoded.xml" else fileName
                                            val prefix = if (searchQuery.isBlank()) "${idx + 1}: " else ""
                                            Text(
                                                text = remember(line, displayName, isDark, prefix) {
                                                    highlightCodeAnnotatedString("$prefix$line", displayName, isDark)
                                                },
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 12.sp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    !showHexFallback && isImageFile && imageBitmap != null -> {
                        val safeBmp = imageBitmap
                        if (safeBmp != null) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = safeBmp.asImageBitmap(),
                                    contentDescription = fileName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                    else -> {
                        val page = hexPage
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassCard(
                                cornerRadius = 16.dp,
                                contentPadding = PaddingValues(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Universal Binary & Hex Inspector",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (page != null) {
                                        val sizeLabel = if (page.totalKnownBytes > 0L) {
                                            FileFormatUtils.formatBytes(page.totalKnownBytes)
                                        } else {
                                            "Unknown size"
                                        }
                                        val endOffset = (page.offset + page.bytesRead).coerceAtLeast(page.offset)
                                        Text(
                                            text = "Size: $sizeLabel • MIME: ${mimeType.ifBlank { "application/octet-stream" }} • Bytes ${page.offset}–$endOffset",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        LazyColumn(
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            itemsIndexed(
                                                items = page.lines,
                                                key = { idx, _ -> "hx_${page.offset}_$idx" }
                                            ) { _, line ->
                                                Text(
                                                    text = line,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 11.sp
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = "No readable bytes found in this file.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (page != null && (page.offset > 0L || page.hasMore)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = { hexOffset = (hexOffset - HEX_PAGE_SIZE).coerceAtLeast(0L) },
                                        enabled = hexOffset > 0L
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null)
                                        Text("Prev 4 KB")
                                    }
                                    Text(
                                        text = "Offset 0x${page.offset.toString(16).uppercase(Locale.US)}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    OutlinedButton(
                                        onClick = { hexOffset += HEX_PAGE_SIZE },
                                        enabled = page.hasMore
                                    ) {
                                        Text("Next 4 KB")
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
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

private fun readBoundedUtf8Text(
    context: Context,
    uri: Uri,
    maxBytes: Int
): Triple<String, Boolean, Int> {
    val input = context.contentResolver.openInputStream(uri)
        ?: error("Unable to open file stream for reading.")
    input.use { stream ->
        val out = ByteArrayOutputStream(minOf(maxBytes, 32 * 1024))
        val buf = ByteArray(8192)
        var total = 0
        var truncated = false
        while (true) {
            val remaining = maxBytes - total
            if (remaining <= 0) {
                if (stream.read() >= 0) truncated = true
                break
            }
            val read = stream.read(buf, 0, minOf(buf.size, remaining))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return Triple(out.toByteArray().toString(Charsets.UTF_8), truncated, total)
    }
}

private fun decodeBoundedImage(
    context: Context,
    uri: Uri,
    maxDimPx: Int
): Pair<Bitmap?, String?> {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { s ->
            BitmapFactory.decodeStream(s, null, bounds)
        } ?: return null to null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null to null

        var sample = 1
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxSide / (sample * 2) >= maxDimPx) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = context.contentResolver.openInputStream(uri)?.use { s ->
            BitmapFactory.decodeStream(s, null, opts)
        }
        val meta = "${bounds.outWidth}×${bounds.outHeight}" + if (sample > 1) " (scaled 1/$sample)" else ""
        bmp to meta
    } catch (oom: OutOfMemoryError) {
        Log.e("UniversalFileViewer", "OOM decoding image $uri", oom)
        null to null
    }
}

private fun readHexPage(
    context: Context,
    uri: Uri,
    offset: Long,
    pageSize: Int,
    knownSizeBytes: Long
): HexPageData {
    val input: InputStream = context.contentResolver.openInputStream(uri)
        ?: error("Unable to open file stream for hex inspection.")
    input.use { stream ->
        var skipped = 0L
        val skipBuf = ByteArray(8192)
        while (skipped < offset) {
            val s = stream.skip(offset - skipped)
            if (s > 0L) {
                skipped += s
            } else {
                val r = stream.read(skipBuf, 0, minOf(skipBuf.size.toLong(), offset - skipped).toInt())
                if (r <= 0) break
                skipped += r
            }
        }
        val buf = ByteArray(pageSize)
        var total = 0
        while (total < pageSize) {
            val r = stream.read(buf, total, pageSize - total)
            if (r <= 0) break
            total += r
        }
        val hasMore = stream.read() >= 0
        val lines = formatHexDumpLines(buf, total, offset)
        return HexPageData(
            offset = offset,
            bytesRead = total,
            totalKnownBytes = knownSizeBytes,
            hasMore = hasMore,
            lines = lines
        )
    }
}

internal fun formatHexDumpLines(data: ByteArray, length: Int, baseOffset: Long = 0L): List<String> {
    val safeLen = length.coerceIn(0, data.size)
    if (safeLen == 0) return listOf("(Empty file — 0 bytes)")
    val lines = ArrayList<String>((safeLen + 15) / 16)
    var i = 0
    while (i < safeLen) {
        val rowEnd = minOf(i + 16, safeLen)
        val hexPart = StringBuilder(48)
        val asciiPart = StringBuilder(16)
        for (j in i until i + 16) {
            if (j < rowEnd) {
                val b = data[j].toInt() and 0xFF
                hexPart.append(String.format(Locale.US, "%02X ", b))
                asciiPart.append(if (b in 32..126) b.toChar() else '.')
            } else {
                hexPart.append("   ")
            }
        }
        lines.add(String.format(Locale.US, "%08X  %s %s", baseOffset + i, hexPart.toString(), asciiPart.toString()))
        i += 16
    }
    return lines
}

private fun writeUtf8Safely(context: Context, uri: Uri, content: String): Result<Unit> = runCatching {
    val bytes = content.toByteArray(Charsets.UTF_8)
    val stream = runCatching {
        context.contentResolver.openOutputStream(uri, "wt")
    }.getOrNull() ?: context.contentResolver.openOutputStream(uri, "w")
        ?: error("This file location is read-only. Use 'Save Copy' instead.")
    stream.use { fos ->
        fos.write(bytes)
        fos.flush()
    }
}

private fun saveCopyToEditedDir(context: Context, originalName: String, content: String): Result<File> = runCatching {
    val baseDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "EditedFiles")
    if (!baseDir.exists()) baseDir.mkdirs()
    val dot = originalName.lastIndexOf('.')
    val base = if (dot > 0) originalName.substring(0, dot) else originalName
    val ext = if (dot > 0) originalName.substring(dot) else ".txt"
    val safeBase = base.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "edited" }
    val outFile = File(baseDir, "${safeBase}_${System.currentTimeMillis()}$ext")
    FileOutputStream(outFile).use { fos ->
        fos.write(content.toByteArray(Charsets.UTF_8))
        fos.flush()
    }
    outFile
}
