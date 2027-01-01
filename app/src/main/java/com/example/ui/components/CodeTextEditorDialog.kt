package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.LocalGlassTokens
import java.util.Locale

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "when",
    "for", "while", "import", "package", "private", "public", "internal", "override",
    "const", "true", "false", "null", "function", "let", "async", "await", "export",
    "default", "new", "void", "int", "boolean", "string", "float", "double", "static",
    "final", "extends", "implements", "try", "catch", "finally", "throw", "def", "from"
)

private val CODE_EXTENSIONS_WITH_LINE_NUMBERS = setOf(
    "json", "xml", "html", "htm", "css", "js", "ts", "kt", "java", "py",
    "sql", "sh", "gradle", "kts", "yaml", "yml", "properties", "ini", "cfg",
    "conf", "smali", "svg", "pro", "csv", "tsv"
)

fun shouldShowLineNumbers(fileName: String): Boolean {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return ext in CODE_EXTENSIONS_WITH_LINE_NUMBERS
}

fun highlightCodeAnnotatedString(
    text: String,
    fileName: String,
    isDark: Boolean
): AnnotatedString {
    // Cap syntax highlighting spans for huge buffers so editing stays 60fps smooth
    if (text.length > 64_000) return AnnotatedString(text)
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val kwColor = if (isDark) Color(0xFF79C0FF) else Color(0xFF0550AE)
    val strColor = if (isDark) Color(0xFFA5D6FF) else Color(0xFF0A3069)
    val numColor = if (isDark) Color(0xFFFFA657) else Color(0xFF953800)
    val commentColor = if (isDark) Color(0xFF8B949E) else Color(0xFF6E7781)
    val tagColor = if (isDark) Color(0xFF7EE787) else Color(0xFF116329)

    return buildAnnotatedString {
        append(text)
        var i = 0
        val n = text.length
        when (ext) {
            "xml", "html", "htm", "svg" -> {
                while (i < n) {
                    if (text.startsWith("<!--", i)) {
                        val end = text.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                        addStyle(SpanStyle(color = commentColor), i, end)
                        i = end
                    } else if (text[i] == '"') {
                        val end = text.indexOf('"', i + 1).let { if (it < 0) n else it + 1 }
                        addStyle(SpanStyle(color = strColor), i, end)
                        i = end
                    } else if (text[i] == '<') {
                        var j = i + 1
                        if (j < n && (text[j] == '/' || text[j] == '?' || text[j] == '!')) j++
                        while (j < n && (text[j].isLetterOrDigit() || text[j] == ':' || text[j] == '-' || text[j] == '_')) j++
                        if (j > i + 1) addStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold), i, j)
                        i = j
                    } else {
                        i++
                    }
                }
            }
            "json" -> {
                while (i < n) {
                    val ch = text[i]
                    if (ch == '"') {
                        var j = i + 1
                        while (j < n) {
                            if (text[j] == '\\') { j += 2; continue }
                            if (text[j] == '"') { j++; break }
                            j++
                        }
                        var after = j
                        while (after < n && text[after].isWhitespace()) after++
                        val isKey = after < n && text[after] == ':'
                        addStyle(SpanStyle(color = if (isKey) tagColor else strColor), i, j.coerceAtMost(n))
                        i = j
                    } else if (ch.isDigit() || (ch == '-' && i + 1 < n && text[i + 1].isDigit())) {
                        var j = i + 1
                        while (j < n && (text[j].isDigit() || text[j] in ".eE+-")) j++
                        addStyle(SpanStyle(color = numColor), i, j)
                        i = j
                    } else if (ch.isLetter()) {
                        var j = i + 1
                        while (j < n && text[j].isLetter()) j++
                        val w = text.substring(i, j)
                        if (w == "true" || w == "false" || w == "null") {
                            addStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.SemiBold), i, j)
                        }
                        i = j
                    } else {
                        i++
                    }
                }
            }
            "properties", "ini", "cfg", "conf", "yaml", "yml", "sh", "py" -> {
                while (i < n) {
                    val ch = text[i]
                    if (ch == '#' || (ext in setOf("ini", "cfg", "conf") && ch == ';')) {
                        val end = text.indexOf('\n', i).let { if (it < 0) n else it }
                        addStyle(SpanStyle(color = commentColor), i, end)
                        i = end + 1
                    } else if (ch == '"' || ch == '\'') {
                        val q = ch
                        var j = i + 1
                        while (j < n && text[j] != q && text[j] != '\n') j++
                        if (j < n && text[j] == q) j++
                        addStyle(SpanStyle(color = strColor), i, j)
                        i = j
                    } else if (ch == '=' || ch == ':') {
                        addStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.SemiBold), i, i + 1)
                        i++
                    } else {
                        i++
                    }
                }
            }
            else -> {
                while (i < n) {
                    val ch = text[i]
                    when {
                        ch == '/' && i + 1 < n && text[i + 1] == '/' -> {
                            val end = text.indexOf('\n', i).let { if (it < 0) n else it }
                            addStyle(SpanStyle(color = commentColor), i, end)
                            i = end + 1
                        }
                        ch == '/' && i + 1 < n && text[i + 1] == '*' -> {
                            val end = text.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                            addStyle(SpanStyle(color = commentColor), i, end)
                            i = end
                        }
                        ch == '"' || ch == '\'' -> {
                            val q = ch
                            var j = i + 1
                            while (j < n) {
                                if (text[j] == '\\') { j += 2; continue }
                                if (text[j] == q) { j++; break }
                                j++
                            }
                            addStyle(SpanStyle(color = strColor), i, j.coerceAtMost(n))
                            i = j
                        }
                        ch.isDigit() -> {
                            var j = i + 1
                            while (j < n && (text[j].isDigit() || text[j] in ".xXa-fA-F_")) j++
                            addStyle(SpanStyle(color = numColor), i, j)
                            i = j
                        }
                        ch.isLetter() || ch == '_' -> {
                            var j = i + 1
                            while (j < n && (text[j].isLetterOrDigit() || text[j] == '_')) j++
                            val w = text.substring(i, j)
                            if (w in CODE_KEYWORDS) {
                                addStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.SemiBold), i, j)
                            }
                            i = j
                        }
                        else -> i++
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun CodeTextEditorDialog(
    title: String,
    initialText: String,
    encodingLabel: String = "UTF-8",
    saveLabel: String = "Save",
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onSaveAs: ((String) -> Unit)? = null
) {
    val glass = LocalGlassTokens.current
    val clipboard = LocalClipboardManager.current
    val isDark = MaterialTheme.colorScheme.surface.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.5f
    }

    var value by remember(title, initialText) { mutableStateOf(TextFieldValue(initialText)) }
    val undoStack = remember(title, initialText) { mutableStateListOf<String>() }
    val redoStack = remember(title, initialText) { mutableStateListOf<String>() }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var matchCursor by remember { mutableIntStateOf(0) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val isDirty = value.text != initialText
    val showLineNumbers = remember(title) { shouldShowLineNumbers(title) }
    val lineCount = remember(value.text) { value.text.count { it == '\n' } + 1 }

    val matchOffsets = remember(value.text, searchQuery) {
        if (searchQuery.isBlank()) emptyList()
        else {
            val hits = mutableListOf<Int>()
            var idx = value.text.indexOf(searchQuery, 0, ignoreCase = true)
            while (idx >= 0 && hits.size < 500) {
                hits.add(idx)
                idx = value.text.indexOf(searchQuery, idx + searchQuery.length, ignoreCase = true)
            }
            hits
        }
    }

    val syntaxTransformation = remember(title, isDark) {
        VisualTransformation { raw ->
            TransformedText(
                highlightCodeAnnotatedString(raw.text, title, isDark),
                OffsetMapping.Identity
            )
        }
    }

    Dialog(
        onDismissRequest = { if (isDirty) showDiscardConfirm = true else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .testTag("code_text_editor_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header
                Surface(
                    color = glass.glassSurfaceElevated,
                    border = BorderStroke(0.5.dp, glass.glassBorderStrong),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(onClick = { if (isDirty) showDiscardConfirm = true else onDismiss() }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close editor")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$encodingLabel • $lineCount line(s)${if (isDirty) " • Unsaved" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { onSave(value.text) },
                                modifier = Modifier.testTag("code_editor_save_button")
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(saveLabel, maxLines = 1)
                            }
                        }

                        // Compact Editor Action Toolbar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (undoStack.isNotEmpty()) {
                                        redoStack.add(value.text)
                                        val prev = undoStack.removeAt(undoStack.lastIndex)
                                        value = TextFieldValue(prev, TextRange(prev.length))
                                    }
                                },
                                enabled = undoStack.isNotEmpty()
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                            }
                            IconButton(
                                onClick = {
                                    if (redoStack.isNotEmpty()) {
                                        undoStack.add(value.text)
                                        val next = redoStack.removeAt(redoStack.lastIndex)
                                        value = TextFieldValue(next, TextRange(next.length))
                                    }
                                },
                                enabled = redoStack.isNotEmpty()
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                            }
                            IconButton(onClick = { searchVisible = !searchVisible }) {
                                Icon(
                                    if (searchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                                    contentDescription = "Find in file"
                                )
                            }
                            IconButton(onClick = {
                                value = value.copy(selection = TextRange(0, value.text.length))
                            }) {
                                Icon(Icons.Outlined.SelectAll, contentDescription = "Select all")
                            }
                            IconButton(onClick = {
                                val sel = value.selection
                                val clipText = if (sel.length > 0) {
                                    value.text.substring(sel.min, sel.max)
                                } else {
                                    value.text
                                }
                                clipboard.setText(AnnotatedString(clipText))
                            }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy")
                            }
                            IconButton(onClick = {
                                val pasted = clipboard.getText()?.text ?: return@IconButton
                                undoStack.add(value.text)
                                if (undoStack.size > 40) undoStack.removeAt(0)
                                redoStack.clear()
                                val sel = value.selection
                                val updated = buildString {
                                    append(value.text, 0, sel.min)
                                    append(pasted)
                                    append(value.text, sel.max, value.text.length)
                                }
                                val cursor = sel.min + pasted.length
                                value = TextFieldValue(updated, TextRange(cursor))
                            }) {
                                Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste")
                            }
                            if (onSaveAs != null) {
                                IconButton(
                                    onClick = { onSaveAs(value.text) },
                                    modifier = Modifier.testTag("code_editor_save_as_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.Save,
                                        contentDescription = "Save modified copy to folder",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        if (searchVisible) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = {
                                        searchQuery = it
                                        matchCursor = 0
                                    },
                                    placeholder = { Text("Find...") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (matchOffsets.isEmpty()) "0" else "${(matchCursor % matchOffsets.size) + 1}/${matchOffsets.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                IconButton(
                                    onClick = {
                                        if (matchOffsets.isNotEmpty()) {
                                            matchCursor = (matchCursor - 1 + matchOffsets.size) % matchOffsets.size
                                            val start = matchOffsets[matchCursor]
                                            value = value.copy(selection = TextRange(start, start + searchQuery.length))
                                        }
                                    },
                                    enabled = matchOffsets.isNotEmpty()
                                ) {
                                    Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Previous match")
                                }
                                IconButton(
                                    onClick = {
                                        if (matchOffsets.isNotEmpty()) {
                                            matchCursor = (matchCursor + 1) % matchOffsets.size
                                            val start = matchOffsets[matchCursor]
                                            value = value.copy(selection = TextRange(start, start + searchQuery.length))
                                        }
                                    },
                                    enabled = matchOffsets.isNotEmpty()
                                ) {
                                    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match")
                                }
                            }
                        }
                    }
                }

                // Editable body with line numbers gutter and horizontal + vertical scroll
                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()
                val textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(vScroll)
                        .padding(vertical = 8.dp)
                ) {
                    if (showLineNumbers) {
                        val gutterText = remember(lineCount) {
                            (1..lineCount).joinToString("\n")
                        }
                        Box(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                .padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = gutterText,
                                style = textStyle.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    textAlign = TextAlign.End
                                )
                            )
                        }
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = { next ->
                            if (next.text != value.text) {
                                undoStack.add(value.text)
                                if (undoStack.size > 40) undoStack.removeAt(0)
                                redoStack.clear()
                            }
                            value = next
                        },
                        textStyle = textStyle,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        visualTransformation = syntaxTransformation,
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(hScroll)
                            .padding(horizontal = 12.dp)
                            .testTag("code_editor_input")
                    )
                }
            }
        }
    }

    if (showDiscardConfirm) {
        SlydeAlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard Unsaved Changes?") },
            text = { Text("Your edits to $title have not been staged yet.") },
            confirmButton = {
                Button(onClick = {
                    showDiscardConfirm = false
                    onDismiss()
                }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) { Text("Keep Editing") }
            }
        )
    }
}
