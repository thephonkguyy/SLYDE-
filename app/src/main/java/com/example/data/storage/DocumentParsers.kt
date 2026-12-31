package com.example.data.storage

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

data class EpubChapter(
    val id: String,
    val title: String,
    val textContent: String
)

data class EpubBook(
    val title: String,
    val author: String?,
    val chapters: List<EpubChapter>
)

data class ExcelSheet(
    val name: String,
    val rows: List<List<String>>
)

data class OfficeSlide(
    val number: Int,
    val lines: List<String>
)

sealed interface OfficeDocumentContent {
    data class WordDoc(val paragraphs: List<String>) : OfficeDocumentContent
    data class SpreadsheetDoc(val sheets: List<ExcelSheet>) : OfficeDocumentContent
    data class PresentationDoc(val slides: List<OfficeSlide>) : OfficeDocumentContent
}

object DocumentParsers {

    private const val MAX_ENTRY_BYTES = 2 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 24 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 600

    suspend fun parseEpub(context: Context, uri: Uri, fallbackName: String): Result<EpubBook> =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    parseEpubStream(stream, fallbackName)
                } ?: error("Unable to open EPUB stream")
            }
        }

    fun parseEpubStream(inputStream: InputStream, fallbackTitle: String = "Book"): EpubBook {
        val entries = readZipEntriesMap(inputStream)
        val containerXml = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8)
        val opfPath = containerXml?.let { parseContainerOpfPath(it) }
            ?: entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
            ?: ""

        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val opfXml = entries[opfPath]?.toString(Charsets.UTF_8)

        var bookTitle = fallbackTitle.substringBeforeLast('.').ifBlank { fallbackTitle }
        var author: String? = null
        val manifestHrefs = mutableMapOf<String, String>()
        val spineIds = mutableListOf<String>()

        if (opfXml != null) {
            runCatching {
                val parser = newXmlParser(opfXml)
                var event = parser.eventType
                var currentTag = ""
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            currentTag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                            when (currentTag) {
                                "item" -> {
                                    val id = parser.getAttributeValue(null, "id")
                                    val href = parser.getAttributeValue(null, "href")
                                    if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                                        manifestHrefs[id] = href
                                    }
                                }
                                "itemref" -> {
                                    val idref = parser.getAttributeValue(null, "idref")
                                    if (!idref.isNullOrBlank()) spineIds.add(idref)
                                }
                            }
                        }
                        XmlPullParser.TEXT -> {
                            val t = parser.text?.trim().orEmpty()
                            if (t.isNotEmpty()) {
                                if (currentTag == "title") bookTitle = t
                                else if (currentTag == "creator" && author == null) author = t
                            }
                        }
                        XmlPullParser.END_TAG -> currentTag = ""
                    }
                    event = parser.next()
                }
            }
        }

        val chapters = mutableListOf<EpubChapter>()
        val orderedPaths = if (spineIds.isNotEmpty()) {
            spineIds.mapNotNull { id ->
                val href = manifestHrefs[id] ?: return@mapNotNull null
                resolveZipRelativePath(opfDir, href)
            }
        } else {
            entries.keys.filter {
                val lower = it.lowercase(Locale.ROOT)
                lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")
            }.sorted()
        }

        orderedPaths.forEachIndexed { idx, path ->
            val rawBytes = entries[path] ?: entries.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value
            if (rawBytes != null) {
                runCatching {
                    val html = rawBytes.toString(Charsets.UTF_8)
                    val extracted = extractReadableHtml(html)
                    if (extracted.isNotBlank()) {
                        val heading = extractHtmlTitle(html) ?: "Chapter ${chapters.size + 1}"
                        chapters.add(EpubChapter(id = "$idx:$path", title = heading, textContent = extracted))
                    }
                }.onFailure { err ->
                    Log.w("DocumentParsers", "Skipped unreadable EPUB chapter: $path", err)
                }
            }
        }

        if (chapters.isEmpty()) {
            error("No readable chapters found in this EPUB archive.")
        }
        return EpubBook(title = bookTitle, author = author, chapters = chapters)
    }

    suspend fun parseOfficeOoxml(context: Context, uri: Uri, extension: String): Result<OfficeDocumentContent> =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    parseOfficeOoxmlStream(stream, extension)
                } ?: error("Unable to open document stream")
            }
        }

    fun parseOfficeOoxmlStream(inputStream: InputStream, extension: String): OfficeDocumentContent {
        val entries = readZipEntriesMap(inputStream)
        val ext = extension.lowercase(Locale.ROOT)
        return when {
            ext == "docx" || entries.containsKey("word/document.xml") -> parseDocx(entries)
            ext == "xlsx" || entries.keys.any { it.startsWith("xl/worksheets/") } -> parseXlsx(entries)
            ext == "pptx" || entries.keys.any { it.startsWith("ppt/slides/") } -> parsePptx(entries)
            else -> error("Unsupported Office container structure")
        }
    }

    private fun parseDocx(entries: Map<String, ByteArray>): OfficeDocumentContent.WordDoc {
        val xmlBytes = entries["word/document.xml"] ?: error("Missing word/document.xml inside DOCX")
        val xml = xmlBytes.toString(Charsets.UTF_8)
        val paragraphs = mutableListOf<String>()
        val parser = newXmlParser(xml)
        var event = parser.eventType
        val currentParagraph = StringBuilder()
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name
                    if (tag == "w:tab" || tag == "tab") currentParagraph.append("    ")
                    if (tag == "w:br" || tag == "br") currentParagraph.append("\n")
                }
                XmlPullParser.TEXT -> {
                    currentParagraph.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name
                    if (tag == "w:p" || tag == "p") {
                        val line = currentParagraph.toString().trim()
                        if (line.isNotEmpty()) paragraphs.add(line)
                        currentParagraph.clear()
                    }
                }
            }
            event = parser.next()
        }
        return OfficeDocumentContent.WordDoc(paragraphs.ifEmpty { listOf("(No readable text paragraphs found)") })
    }

    private fun parseXlsx(entries: Map<String, ByteArray>): OfficeDocumentContent.SpreadsheetDoc {
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it.toString(Charsets.UTF_8)) } ?: emptyList()
        val sheetPaths = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sortedBy { extractTrailingInt(it) }
        if (sheetPaths.isEmpty()) error("No worksheets found inside XLSX")

        val sheets = sheetPaths.mapIndexedNotNull { idx, path ->
            runCatching {
                val xml = entries[path]?.toString(Charsets.UTF_8).orEmpty()
                val rows = parseWorksheetRows(xml, sharedStrings)
                ExcelSheet(name = "Sheet ${idx + 1}", rows = rows)
            }.onFailure { err ->
                Log.w("DocumentParsers", "Skipped unreadable XLSX sheet: $path", err)
            }.getOrNull()
        }
        if (sheets.isEmpty()) error("No readable worksheets found inside XLSX")
        return OfficeDocumentContent.SpreadsheetDoc(sheets)
    }

    private fun parseSharedStrings(xml: String): List<String> {
        val list = mutableListOf<String>()
        val parser = newXmlParser(xml)
        var event = parser.eventType
        val sb = StringBuilder()
        var insideSi = false
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> if (parser.name.substringAfter(':') == "si") {
                    insideSi = true
                    sb.clear()
                }
                XmlPullParser.TEXT -> if (insideSi) sb.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> if (parser.name.substringAfter(':') == "si") {
                    insideSi = false
                    list.add(sb.toString())
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetRows(xml: String, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = newXmlParser(xml)
        var event = parser.eventType
        var currentRow = mutableListOf<String>()
        var currentType: String? = null
        val cellText = StringBuilder()
        var inCell = false
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                    "row" -> currentRow = mutableListOf()
                    "c" -> {
                        inCell = true
                        currentType = parser.getAttributeValue(null, "t")
                        cellText.clear()
                    }
                }
                XmlPullParser.TEXT -> if (inCell) cellText.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name.substringAfter(':')) {
                    "c" -> {
                        inCell = false
                        val raw = cellText.toString().trim()
                        val resolved = if (currentType == "s") {
                            raw.toIntOrNull()?.let { idx -> sharedStrings.getOrNull(idx) } ?: raw
                        } else raw
                        currentRow.add(resolved)
                    }
                    "row" -> if (currentRow.any { it.isNotBlank() }) rows.add(currentRow)
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parsePptx(entries: Map<String, ByteArray>): OfficeDocumentContent.PresentationDoc {
        val slidePaths = entries.keys
            .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .sortedBy { extractTrailingInt(it) }
        if (slidePaths.isEmpty()) error("No slides found inside PPTX")

        val slides = slidePaths.mapIndexedNotNull { idx, path ->
            runCatching {
                val xml = entries[path]?.toString(Charsets.UTF_8).orEmpty()
                val lines = mutableListOf<String>()
                val parser = newXmlParser(xml)
                var event = parser.eventType
                val current = StringBuilder()
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.TEXT -> current.append(parser.text.orEmpty())
                        XmlPullParser.END_TAG -> {
                            val tag = parser.name
                            if (tag == "a:p" || tag == "p") {
                                val line = current.toString().trim()
                                if (line.isNotEmpty()) lines.add(line)
                                current.clear()
                            }
                        }
                    }
                    event = parser.next()
                }
                OfficeSlide(number = idx + 1, lines = lines.ifEmpty { listOf("(Visual or empty slide)") })
            }.onFailure { err ->
                Log.w("DocumentParsers", "Skipped unreadable PPTX slide: $path", err)
            }.getOrNull()
        }
        if (slides.isEmpty()) error("No readable slides found inside PPTX")
        return OfficeDocumentContent.PresentationDoc(slides)
    }

    fun extractReadableRtf(rawRtf: String): String {
        val sb = StringBuilder(rawRtf.length)
        var i = 0
        var braceDepth = 0
        var skipGroupDepth = Int.MAX_VALUE
        while (i < rawRtf.length) {
            val ch = rawRtf[i]
            when (ch) {
                '{' -> {
                    braceDepth++
                    // Skip metadata groups like {\fonttbl ...}, {\colortbl ...}, {\stylesheet ...}
                    val lookahead = rawRtf.substring(i + 1, minOf(i + 20, rawRtf.length))
                    if (lookahead.startsWith("\\fonttbl") || lookahead.startsWith("\\colortbl") ||
                        lookahead.startsWith("\\stylesheet") || lookahead.startsWith("\\info") ||
                        lookahead.startsWith("\\*\\")
                    ) {
                        skipGroupDepth = minOf(skipGroupDepth, braceDepth)
                    }
                    i++
                }
                '}' -> {
                    if (braceDepth == skipGroupDepth) skipGroupDepth = Int.MAX_VALUE
                    braceDepth = (braceDepth - 1).coerceAtLeast(0)
                    i++
                }
                '\\' -> {
                    if (braceDepth >= skipGroupDepth) {
                        i++
                        continue
                    }
                    if (i + 1 < rawRtf.length) {
                        val next = rawRtf[i + 1]
                        when {
                            next == '\\' || next == '{' || next == '}' -> {
                                sb.append(next)
                                i += 2
                            }
                            next == '\'' && i + 3 < rawRtf.length -> {
                                val hex = rawRtf.substring(i + 2, i + 4).toIntOrNull(16)
                                if (hex != null) sb.append(hex.toChar())
                                i += 4
                            }
                            next == '~' -> {
                                sb.append(' ')
                                i += 2
                            }
                            else -> {
                                var end = i + 1
                                while (end < rawRtf.length && rawRtf[end].isLetter()) end++
                                val word = rawRtf.substring(i + 1, end)
                                while (end < rawRtf.length && (rawRtf[end].isDigit() || rawRtf[end] == '-')) end++
                                if (end < rawRtf.length && rawRtf[end] == ' ') end++
                                if (word == "par" || word == "line") sb.append('\n')
                                else if (word == "tab") sb.append("    ")
                                i = end
                            }
                        }
                    } else i++
                }
                '\r', '\n' -> i++
                else -> {
                    if (braceDepth < skipGroupDepth) sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString().trim()
    }

    fun extractReadableHtml(html: String): String {
        val sb = StringBuilder(html.length.coerceAtMost(256 * 1024))
        val len = html.length
        var i = 0
        var skipUntilTag: String? = null
        while (i < len) {
            val ch = html[i]
            if (ch == '<') {
                val close = html.indexOf('>', i + 1)
                if (close < 0) break
                val rawTag = html.substring(i + 1, close).trim()
                val isClosing = rawTag.startsWith('/')
                val tagName = rawTag.removePrefix("/")
                    .takeWhile { it.isLetterOrDigit() }
                    .lowercase(Locale.ROOT)
                if (skipUntilTag != null) {
                    if (isClosing && tagName == skipUntilTag) {
                        skipUntilTag = null
                        sb.append(' ')
                    }
                } else {
                    when (tagName) {
                        "style", "script", "head" -> if (!isClosing && !rawTag.endsWith("/")) {
                            skipUntilTag = tagName
                        }
                        "br", "p", "div", "li", "tr", "h1", "h2", "h3", "h4", "h5", "h6" -> sb.append('\n')
                    }
                }
                i = close + 1
            } else {
                if (skipUntilTag == null) sb.append(ch)
                i++
            }
        }
        return decodeHtmlEntities(sb.toString())
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }

    private fun extractHtmlTitle(html: String): String? {
        val sample = if (html.length > 16_384) html.substring(0, 16_384) else html
        val hMatch = extractFirstTagText(sample, setOf("h1", "h2", "h3"))
        if (!hMatch.isNullOrBlank()) return hMatch
        return extractFirstTagText(sample, setOf("title"))
    }

    private fun extractFirstTagText(html: String, tags: Set<String>): String? {
        var i = 0
        val len = html.length
        while (i < len) {
            val start = html.indexOf('<', i)
            if (start < 0) return null
            val end = html.indexOf('>', start + 1)
            if (end < 0) return null
            val raw = html.substring(start + 1, end).trim()
            val name = raw.takeWhile { it.isLetterOrDigit() }.lowercase(Locale.ROOT)
            if (name in tags && !raw.startsWith('/') && !raw.endsWith('/')) {
                val closeToken = "</$name"
                val closeIdx = html.indexOf(closeToken, end + 1, ignoreCase = true)
                if (closeIdx > end) {
                    val inner = html.substring(end + 1, closeIdx)
                    val cleaned = extractReadableHtml(inner).trim()
                    if (cleaned.isNotEmpty()) return cleaned
                }
            }
            i = end + 1
        }
        return null
    }

    private fun decodeHtmlEntities(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")

    private fun parseContainerOpfPath(xml: String): String? {
        return Regex("full-path\\s*=\\s*\"([^\"]+)\"").find(xml)?.groupValues?.getOrNull(1)
    }

    private fun resolveZipRelativePath(baseDir: String, href: String): String {
        val cleanHref = href.substringBefore('#').removePrefix("./")
        return if (baseDir.isEmpty()) cleanHref else "$baseDir$cleanHref"
    }

    private fun isReadableDocumentZipEntry(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".xml") ||
            lower.endsWith(".xhtml") ||
            lower.endsWith(".html") ||
            lower.endsWith(".htm") ||
            lower.endsWith(".opf") ||
            lower.endsWith(".ncx") ||
            lower.endsWith(".rels") ||
            lower.endsWith(".txt")
    }

    private fun readZipEntriesMap(inputStream: InputStream): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        var cumulativeBytes = 0
        ZipInputStream(inputStream).use { zis ->
            var entry = try { zis.nextEntry } catch (_: ZipException) { null }
            while (entry != null && map.size < MAX_ZIP_ENTRIES && cumulativeBytes < MAX_TOTAL_BYTES) {
                if (!entry.isDirectory && isReadableDocumentZipEntry(entry.name)) {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    val allowedForEntry = minOf(MAX_ENTRY_BYTES, MAX_TOTAL_BYTES - cumulativeBytes)
                    while (total < allowedForEntry) {
                        val read = try {
                            zis.read(buf, 0, minOf(buf.size, allowedForEntry - total))
                        } catch (_: ZipException) {
                            -1
                        }
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        total += read
                    }
                    cumulativeBytes += total
                    map[entry.name] = out.toByteArray()
                }
                runCatching { zis.closeEntry() }
                entry = try { zis.nextEntry } catch (_: ZipException) { break }
            }
        }
        return map
    }

    private fun newXmlParser(xml: String): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        return factory.newPullParser().apply { setInput(StringReader(xml)) }
    }

    private fun extractTrailingInt(s: String): Int {
        val digits = s.filter { it.isDigit() }
        return digits.toIntOrNull() ?: Int.MAX_VALUE
    }
}
