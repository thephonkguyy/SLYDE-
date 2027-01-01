package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.example.data.installer.ApkBinaryInspectors
import com.example.data.installer.ApkEditorEngine
import com.example.data.installer.ApkEntryMeta
import com.example.data.installer.BinaryInspectionResult
import com.example.model.FileFormatUtils
import com.example.ui.screens.formatHexDumpLines
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

private const val MAX_ENTRY_PREVIEW_BYTES = 2 * 1024 * 1024
private const val HEX_PAGE_SIZE = 4096

@Suppress("DEPRECATION")
@Composable
fun ApkEntryPreviewDialog(
    sourceFile: File,
    entry: ApkEntryMeta,
    textOverride: String?,
    binaryOverride: ByteArray?,
    onDismiss: () -> Unit,
    onEditText: (() -> Unit)?,
    onPlayMediaExternally: () -> Unit,
    onDownloadEntry: (() -> Unit)? = null,
    onSaveEntryAs: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val clipboard = LocalClipboardManager.current
    val isDark = MaterialTheme.colorScheme.surface.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.5f
    }

    val ext = remember(entry.name) { entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT) }
    val isImage = ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    val isSvg = ext == "svg"
    val isAudio = ext in setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus")
    val isVideo = ext in setOf("mp4", "mkv", "webm", "mov", "3gp")

    var rawBytes by remember(entry.name, textOverride, binaryOverride) { mutableStateOf<ByteArray?>(null) }
    var decodedBinary by remember(entry.name, binaryOverride) { mutableStateOf<BinaryInspectionResult?>(null) }
    var textValue by remember(entry.name, textOverride) { mutableStateOf<String?>(null) }
    var encodingLabel by remember(entry.name) { mutableStateOf("UTF-8") }
    var imageBitmap by remember(entry.name, binaryOverride) { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember(entry.name) { mutableStateOf<String?>(null) }
    var isLoading by remember(entry.name) { mutableStateOf(true) }
    var showRawHex by remember(entry.name) { mutableStateOf(false) }
    var prettyJson by remember(entry.name) { mutableStateOf(ext == "json") }
    var hexPage by remember(entry.name) { mutableIntStateOf(0) }

    val svgImageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(SvgDecoder.Factory()) }
            .build()
    }

    DisposableEffect(entry.name, binaryOverride) {
        onDispose {
            // Clear bitmap reference without calling recycle() synchronously while Compose may still draw a frame.
            imageBitmap = null
        }
    }

    LaunchedEffect(sourceFile, entry.name, textOverride, binaryOverride) {
        isLoading = true
        errorMsg = null
        rawBytes = null
        decodedBinary = null
        textValue = null
        imageBitmap = null

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = when {
                    textOverride != null -> textOverride.toByteArray(Charsets.UTF_8)
                    binaryOverride != null -> binaryOverride
                    else -> ApkEditorEngine.extractEntryBytesBounded(sourceFile, entry.name, MAX_ENTRY_PREVIEW_BYTES).getOrThrow()
                }
                rawBytes = bytes

                // 1. Check binary Android formats first (AXML, DEX, ARSC, ELF)
                val binInfo = ApkBinaryInspectors.detectAndInspect(entry.name, bytes)
                if (binInfo != null) {
                    decodedBinary = binInfo
                    return@runCatching
                }

                // 2. Raster images inside APK
                if (isImage && bytes.isNotEmpty()) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        var sample = 1
                        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        imageBitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
                        if (imageBitmap != null) return@runCatching
                    }
                }

                // 3. SVG or text/code entry
                if (isSvg || entry.isEditableText) {
                    val decoded = runCatching { ApkEditorEngine.decodeTextWithEncoding(bytes) }.getOrNull()
                    if (decoded != null) {
                        textValue = decoded.text
                        encodingLabel = decoded.encodingName
                        return@runCatching
                    }
                }

                // 4. Default to hex view for unknown or unreadable binaries
                showRawHex = !isAudio && !isVideo
            }
        }
        result.onFailure { errorMsg = it.message ?: "Unable to preview entry" }
        isLoading = false
    }

    val displayedText = remember(textValue, decodedBinary, prettyJson, ext) {
        val base = decodedBinary?.decodedContent ?: textValue ?: return@remember null
        if (ext == "json" && prettyJson && decodedBinary == null) {
            runCatching {
                val trimmed = base.trim()
                if (trimmed.startsWith("{")) JSONObject(trimmed).toString(2)
                else if (trimmed.startsWith("[")) JSONArray(trimmed).toString(2)
                else base
            }.getOrDefault(base)
        } else base
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .testTag("apk_entry_preview_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Surface(
                    color = glass.glassSurfaceElevated,
                    border = BorderStroke(0.5.dp, glass.glassBorderStrong),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close preview")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name.substringAfterLast('/'),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${entry.name} • ${FileFormatUtils.formatBytes(entry.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (onDownloadEntry != null) {
                                IconButton(
                                    onClick = onDownloadEntry,
                                    modifier = Modifier.testTag("apk_preview_download_button")
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = "Download file")
                                }
                            }
                            if (onSaveEntryAs != null) {
                                IconButton(
                                    onClick = onSaveEntryAs,
                                    modifier = Modifier.testTag("apk_preview_save_as_button")
                                ) {
                                    Icon(Icons.Outlined.Save, contentDescription = "Save file as")
                                }
                            }
                            if (displayedText != null && !showRawHex) {
                                IconButton(onClick = { clipboard.setText(AnnotatedString(displayedText)) }) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy text")
                                }
                            }
                            if (onEditText != null && entry.isEditableText) {
                                IconButton(onClick = {
                                    onDismiss()
                                    onEditText()
                                }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit entry", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (decodedBinary != null || textValue != null || imageBitmap != null || isSvg) {
                                FilterChip(
                                    selected = !showRawHex,
                                    onClick = { showRawHex = false },
                                    label = { Text(decodedBinary?.title ?: if (isImage || isSvg) "Preview" else encodingLabel) }
                                )
                            }
                            if (rawBytes != null) {
                                FilterChip(
                                    selected = showRawHex,
                                    onClick = { showRawHex = true },
                                    label = { Text("Hex") }
                                )
                            }
                            if (ext == "json" && textValue != null && !showRawHex) {
                                FilterChip(
                                    selected = prettyJson,
                                    onClick = { prettyJson = !prettyJson },
                                    label = { Text("Format JSON") }
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        errorMsg != null -> Text(
                            text = errorMsg.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.align(Alignment.Center).padding(20.dp)
                        )
                        showRawHex && rawBytes != null -> {
                            val data = rawBytes ?: ByteArray(0)
                            val pageCount = ((data.size + HEX_PAGE_SIZE - 1) / HEX_PAGE_SIZE).coerceAtLeast(1)
                            val safePage = hexPage.coerceIn(0, pageCount - 1)
                            val start = safePage * HEX_PAGE_SIZE
                            val end = minOf(start + HEX_PAGE_SIZE, data.size)
                            val slice = remember(data, start, end) { data.copyOfRange(start, end) }
                            val hexLines = remember(slice, start) {
                                formatHexDumpLines(slice, slice.size, baseOffset = start.toLong())
                            }
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Binary Hex View • ${FileFormatUtils.formatBytes(data.size.toLong())} (Page ${safePage + 1}/$pageCount)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            onClick = { hexPage = (safePage - 1).coerceAtLeast(0) },
                                            enabled = safePage > 0
                                        ) { Text("Prev") }
                                        OutlinedButton(
                                            onClick = { hexPage = (safePage + 1).coerceAtMost(pageCount - 1) },
                                            enabled = safePage < pageCount - 1
                                        ) { Text("Next") }
                                    }
                                }
                                LazyColumn(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    contentPadding = PaddingValues(12.dp)
                                ) {
                                    itemsIndexed(hexLines, key = { idx, _ -> "hx_$idx" }) { _, line ->
                                        Text(
                                            text = line,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }
                        }
                        isSvg && rawBytes != null -> {
                            val svgData = rawBytes ?: ByteArray(0)
                            Column(
                                modifier = Modifier.fillMaxSize().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth().height(260.dp)
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(svgData)
                                            .crossfade(true)
                                            .build(),
                                        imageLoader = svgImageLoader,
                                        contentDescription = "SVG preview",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(16.dp)
                                    )
                                }
                                displayedText?.let { src ->
                                    Text("SVG Source", style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth())
                                    HighlightedLinesList(text = src, fileName = entry.name, isDark = isDark, modifier = Modifier.weight(1f).fillMaxWidth())
                                }
                            }
                        }
                        imageBitmap != null -> {
                            val bmp = imageBitmap
                            if (bmp != null) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = entry.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                        isAudio || isVideo -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (isAudio) Icons.Outlined.Audiotrack else Icons.Outlined.Videocam,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(56.dp)
                                )
                                Text(
                                    text = if (isAudio) "Audio asset inside APK" else "Video asset inside APK",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "${entry.name} (${FileFormatUtils.formatBytes(entry.sizeBytes)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(onClick = {
                                    onDismiss()
                                    onPlayMediaExternally()
                                }) {
                                    Text("Play in SLYDE")
                                }
                            }
                        }
                        displayedText != null -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                decodedBinary?.summaryLines?.takeIf { it.isNotEmpty() }?.let { summary ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                            summary.forEach { s ->
                                                Text(
                                                    text = s,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                                HighlightedLinesList(
                                    text = displayedText,
                                    fileName = if (decodedBinary != null) "decoded.xml" else entry.name,
                                    isDark = isDark,
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightedLinesList(
    text: String,
    fileName: String,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val lines = remember(text) { text.lines().take(2500) }
    val showNums = remember(fileName) { shouldShowLineNumbers(fileName) }
    val hScroll = rememberScrollState()
    LazyColumn(
        modifier = modifier.horizontalScroll(hScroll),
        contentPadding = PaddingValues(12.dp)
    ) {
        itemsIndexed(lines, key = { idx, _ -> "ln_$idx" }) { idx, line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showNums) {
                    Text(
                        text = "${idx + 1}".padStart(4, ' '),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
                Text(
                    text = remember(line, fileName, isDark) { highlightCodeAnnotatedString(line, fileName, isDark) },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }
}
