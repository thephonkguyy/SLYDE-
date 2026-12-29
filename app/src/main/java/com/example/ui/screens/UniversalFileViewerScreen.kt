package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalFileViewerScreen(
    uri: Uri,
    fileName: String,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val ext = FileFormatUtils.extractExtension(fileName).lowercase(Locale.ROOT)
    val isTextFile = ext in listOf("txt", "json", "xml", "html", "css", "js", "ts", "kt", "java", "py", "c", "cpp", "csv", "md", "properties", "ini", "yaml", "log", "sql", "sh", "bat")
    val isImageFile = ext in listOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    var textContent by remember(uri) { mutableStateOf<String?>(null) }
    var imageBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var hexBytes by remember(uri) { mutableStateOf<String?>(null) }
    var isLoading by remember(uri) { mutableStateOf(true) }
    var isEditing by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(uri) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (isTextFile) {
                    val sb = StringBuilder()
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                            var line = reader.readLine()
                            while (line != null) {
                                sb.append(line).append("\n")
                                line = reader.readLine()
                            }
                        }
                    }
                    textContent = sb.toString()
                } else if (isImageFile) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        imageBitmap = BitmapFactory.decodeStream(stream)
                    }
                } else {
                    // Universal Binary / Hex fallback preview
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: byteArrayOf()
                    val hex = bytes.take(1024).joinToString(" ") { String.format(Locale.US, "%02X", it) }
                    hexBytes = "File Size: ${bytes.size} bytes\nFirst 1024 bytes (Hex View):\n$hex"
                }
            }.onFailure {
                textContent = "Error loading file: ${it.message}"
            }
            isLoading = false
        }
    }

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
                // Top Bar
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = glass.glassSurfaceElevated,
                    border = BorderStroke(1.dp, glass.glassBorderStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("universal_viewer_back")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            Text(
                                text = fileName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "${ext.uppercase(Locale.ROOT)} • ${if (isTextFile) "Text / Code Editor" else if (isImageFile) "Image Preview" else "Binary / Hex Viewer"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isTextFile) {
                            TextButton(onClick = { isEditing = !isEditing }) {
                                Text(if (isEditing) "View" else "Edit")
                            }
                        }
                        IconButton(onClick = onShare) {
                            Icon(Icons.Outlined.Share, contentDescription = "Share")
                        }
                        IconButton(onClick = onOpenExternal) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = "Open externally")
                        }
                    }
                }

                if (isLoading) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        when {
                            isTextFile && textContent != null -> {
                                GlassCard(cornerRadius = 16.dp, contentPadding = PaddingValues(14.dp)) {
                                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (isEditing) {
                                            OutlinedTextField(
                                                value = textContent.orEmpty(),
                                                onValueChange = { textContent = it },
                                                modifier = Modifier.weight(1f).fillMaxWidth().testTag("code_editor_input"),
                                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                            )
                                            Button(
                                                onClick = {
                                                    scope.launch(Dispatchers.IO) {
                                                        runCatching {
                                                            context.contentResolver.openOutputStream(uri, "w")?.use { fos ->
                                                                fos.write(textContent!!.toByteArray(Charsets.UTF_8))
                                                            }
                                                            withContext(Dispatchers.Main) {
                                                                snackbarHostState.showSnackbar("Changes saved successfully!")
                                                            }
                                                        }.onFailure { err ->
                                                            withContext(Dispatchers.Main) {
                                                                snackbarHostState.showSnackbar("Save failed: ${err.message}")
                                                            }
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(Icons.Rounded.Save, contentDescription = null)
                                                Spacer(Modifier.width(6.dp))
                                                Text("Save Changes")
                                            }
                                        } else {
                                            val listState = rememberLazyListState()
                                            Box(modifier = Modifier.fillMaxSize()) {
                                                LazyColumn(
                                                    state = listState,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentPadding = PaddingValues(8.dp)
                                                ) {
                                                    item {
                                                        Text(
                                                            text = textContent.orEmpty(),
                                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            isImageFile && imageBitmap != null -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Image(
                                        bitmap = imageBitmap!!.asImageBitmap(),
                                        contentDescription = fileName,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            else -> {
                                GlassCard(cornerRadius = 16.dp, contentPadding = PaddingValues(16.dp)) {
                                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "Universal Binary & Metadata Inspector",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = hexBytes ?: "No preview available for this format.",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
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
