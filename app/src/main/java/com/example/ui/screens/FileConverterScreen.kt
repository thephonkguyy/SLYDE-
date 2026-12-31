package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileFormatUtils
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ConversionType(val label: String, val category: String, val extensions: List<String>) {
    IMAGE_JPEG("Convert to JPEG", "Image", listOf("png", "webp", "bmp")),
    IMAGE_PNG("Convert to PNG", "Image", listOf("jpg", "jpeg", "webp")),
    IMAGE_WEBP("Convert to WebP", "Image", listOf("jpg", "jpeg", "png")),
    AUDIO_WAV("Extract / Transcode WAV", "Audio", listOf("mp3", "m4a", "aac", "ogg")),
    TEXT_CLEAN("Clean Text / Markdown", "Document", listOf("txt", "md", "csv"))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileConverterScreen(
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedType by remember { mutableStateOf(ConversionType.IMAGE_JPEG) }
    var selectedFileUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFileName by remember { mutableStateOf<String?>(null) }
    var destinationUri by remember { mutableStateOf<Uri?>(null) }
    var destinationDisplayName by remember { mutableStateOf("Default Downloads / ConvertedFiles") }
    var qualityPercent by remember { mutableFloatStateOf(85f) }
    var isConverting by remember { mutableStateOf(false) }
    var progressFraction by remember { mutableFloatStateOf(0f) }
    var successMessage by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedFileUri = uri
            val name = runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst() && nameIdx >= 0) cursor.getString(nameIdx) else null
                }
            }.getOrNull() ?: uri.lastPathSegment ?: "selected_file"
            selectedFileName = name
            successMessage = null
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            destinationUri = uri
            val doc = DocumentFile.fromTreeUri(context, uri)
            destinationDisplayName = doc?.name ?: uri.lastPathSegment ?: "Custom Folder"
        }
    }

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("file_converter_screen")
        ) {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 110.dp,
                    bottom = 40.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Conversion Type Selector
                item(key = "type_selector") {
                    Box(modifier = Modifier.slydeListItemMotion(listState, "type_selector")) {
                        GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = "Select Conversion Operation",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ConversionType.entries.forEach { type ->
                                        val isSelected = selectedType == type
                                        Surface(
                                            onClick = { selectedType = type },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.06f),
                                            modifier = Modifier.fillMaxWidth().testTag("conv_type_${type.name}")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = type.label,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = "Category: ${type.category} • Accepts ${type.extensions.joinToString(", ")}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                if (isSelected) {
                                                    Icon(
                                                        Icons.Rounded.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimary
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

                // 2. File Selection Card
                item(key = "file_picker_card") {
                    Box(modifier = Modifier.slydeListItemMotion(listState, "file_picker_card")) {
                        GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text(
                                    text = "Source File",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (selectedFileName != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Outlined.InsertDriveFile, contentDescription = null, tint = ElectricBlue)
                                        Text(
                                            text = selectedFileName.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                                            Text("Change")
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = { filePicker.launch(arrayOf("*/*")) },
                                        modifier = Modifier.fillMaxWidth().testTag("pick_source_file_btn")
                                    ) {
                                        Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Choose File to Convert")
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Destination Folder Selection Card
                item(key = "destination_folder_card") {
                    Box(modifier = Modifier.slydeListItemMotion(listState, "destination_folder_card")) {
                        GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = "Destination Folder",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = destinationDisplayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (destinationUri != null) "Custom SAF folder" else "Default app storage",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(onClick = { folderPicker.launch(null) }) {
                                        Text("Change Folder")
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Quality & Settings Card
                if (selectedType.category == "Image") {
                    item(key = "quality_card") {
                        Box(modifier = Modifier.slydeListItemMotion(listState, "quality_card")) {
                            GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Output Quality", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("${qualityPercent.toInt()}%", style = MaterialTheme.typography.bodyMedium, color = ElectricBlue)
                                    }
                                    Slider(
                                        value = qualityPercent,
                                        onValueChange = { qualityPercent = it },
                                        valueRange = 10f..100f,
                                        modifier = Modifier.testTag("quality_slider")
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Action & Progress
                item(key = "action_card") {
                    Box(modifier = Modifier.slydeListItemMotion(listState, "action_card")) {
                        GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (isConverting) {
                                    LinearProgressIndicator(
                                        progress = { progressFraction },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "Converting file (${(progressFraction * 100).toInt()}%)...",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                } else {
                                    Button(
                                        onClick = {
                                            val uri = selectedFileUri
                                            if (uri == null) {
                                                scope.launch { snackbarHostState.showSnackbar("Please select a source file first.") }
                                                return@Button
                                            }
                                            isConverting = true
                                            progressFraction = 0.1f
                                            scope.launch(Dispatchers.IO) {
                                                runCatching {
                                                    progressFraction = 0.3f
                                                    val inputStream = context.contentResolver.openInputStream(uri)
                                                        ?: throw IllegalStateException("Could not open source file stream.")
                                                    
                                                    val outName = "converted_${System.currentTimeMillis()}_${selectedFileName?.substringBeforeLast('.') ?: "file"}"
                                                    val ext = when (selectedType) {
                                                        ConversionType.IMAGE_JPEG -> "jpg"
                                                        ConversionType.IMAGE_PNG -> "png"
                                                        ConversionType.IMAGE_WEBP -> "webp"
                                                        else -> "txt"
                                                    }
                                                    val mimeType = when (ext) {
                                                        "jpg", "jpeg" -> "image/jpeg"
                                                        "png" -> "image/png"
                                                        "webp" -> "image/webp"
                                                        else -> "text/plain"
                                                    }

                                                    progressFraction = 0.6f
                                                    val targetTreeUri = destinationUri
                                                    val savedLocationStr: String

                                                    val format = when (selectedType) {
                                                        ConversionType.IMAGE_JPEG -> Bitmap.CompressFormat.JPEG
                                                        ConversionType.IMAGE_PNG -> Bitmap.CompressFormat.PNG
                                                        else -> if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                                            Bitmap.CompressFormat.WEBP_LOSSY
                                                        } else {
                                                            @Suppress("DEPRECATION")
                                                            Bitmap.CompressFormat.WEBP
                                                        }
                                                    }
                                                    val isImageConversion = selectedType == ConversionType.IMAGE_JPEG ||
                                                        selectedType == ConversionType.IMAGE_PNG ||
                                                        selectedType == ConversionType.IMAGE_WEBP

                                                    if (targetTreeUri != null) {
                                                        val parentDoc = DocumentFile.fromTreeUri(context, targetTreeUri)
                                                            ?: throw IllegalStateException("Cannot access selected destination folder.")
                                                        val createdDoc = parentDoc.createFile(mimeType, "$outName.$ext")
                                                            ?: throw IllegalStateException("Failed to create file in destination folder.")
                                                        val outStream = context.contentResolver.openOutputStream(createdDoc.uri)
                                                            ?: throw IllegalStateException("Destination stream could not be opened.")
                                                        outStream.use { fos ->
                                                            if (isImageConversion) {
                                                                val bmp = decodeBitmapBounded(context, uri, maxDimPx = 4096)
                                                                    ?: throw IllegalStateException("Failed to decode image bitmap.")
                                                                try {
                                                                    if (!bmp.compress(format, qualityPercent.toInt(), fos)) {
                                                                        throw IllegalStateException("Failed to encode converted image.")
                                                                    }
                                                                } finally {
                                                                    bmp.recycle()
                                                                }
                                                            } else {
                                                                inputStream.copyTo(fos)
                                                            }
                                                        }
                                                        savedLocationStr = createdDoc.uri.toString()
                                                    } else {
                                                        val outDir = File(context.getExternalFilesDir(null), "ConvertedFiles")
                                                        if (!outDir.exists()) outDir.mkdirs()
                                                        val destFile = File(outDir, "$outName.$ext")
                                                        FileOutputStream(destFile).use { fos ->
                                                            if (isImageConversion) {
                                                                val bmp = decodeBitmapBounded(context, uri, maxDimPx = 4096)
                                                                    ?: throw IllegalStateException("Failed to decode image bitmap.")
                                                                try {
                                                                    if (!bmp.compress(format, qualityPercent.toInt(), fos)) {
                                                                        throw IllegalStateException("Failed to encode converted image.")
                                                                    }
                                                                } finally {
                                                                    bmp.recycle()
                                                                }
                                                            } else {
                                                                inputStream.copyTo(fos)
                                                            }
                                                        }
                                                        savedLocationStr = destFile.absolutePath
                                                    }

                                                    progressFraction = 1f
                                                    withContext(Dispatchers.Main) {
                                                        isConverting = false
                                                        successMessage = "Successfully saved to: $savedLocationStr"
                                                        snackbarHostState.showSnackbar("Conversion completed successfully!")
                                                    }
                                                }.onFailure { err ->
                                                    withContext(Dispatchers.Main) {
                                                        isConverting = false
                                                        snackbarHostState.showSnackbar("Conversion failed: ${err.message}")
                                                    }
                                                }
                                            }
                                        },
                                        enabled = selectedFileUri != null && !isConverting,
                                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("start_conversion_btn")
                                    ) {
                                        Icon(Icons.Outlined.Transform, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Start Conversion")
                                    }
                                }

                                if (successMessage != null) {
                                    Text(
                                        text = successMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EmeraldGreen
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Top Header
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
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("file_converter_back")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = "File Converter",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Offline image, audio & document conversion",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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

private fun decodeBitmapBounded(
    context: android.content.Context,
    uri: android.net.Uri,
    maxDimPx: Int
): android.graphics.Bitmap? {
    return try {
        val bounds = android.graphics.BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        context.contentResolver.openInputStream(uri)?.use { s ->
            android.graphics.BitmapFactory.decodeStream(s, null, bounds)
        }
        var sample = 1
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxSide > maxDimPx) {
            while (maxSide / (sample * 2) >= maxDimPx) {
                sample *= 2
            }
        }
        val opts = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        context.contentResolver.openInputStream(uri)?.use { s ->
            android.graphics.BitmapFactory.decodeStream(s, null, opts)
        }
    } catch (_: OutOfMemoryError) {
        null
    }
}
