package com.example.data.installer

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

enum class BinaryInspectionKind {
    AXML,
    DEX,
    ARSC,
    ELF,
    UNKNOWN_BINARY
}

data class BinaryInspectionResult(
    val kind: BinaryInspectionKind,
    val title: String,
    val summaryLines: List<String>,
    val decodedContent: String
)

object ApkBinaryInspectors {

    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_RES_TABLE = 0x0002
    private const val CHUNK_AXML_FILE = 0x0003
    private const val CHUNK_XML_START_NAMESPACE = 0x0100
    private const val CHUNK_XML_END_NAMESPACE = 0x0101
    private const val CHUNK_XML_START_ELEMENT = 0x0102
    private const val CHUNK_XML_END_ELEMENT = 0x0103
    private const val CHUNK_XML_CDATA = 0x0104
    private const val CHUNK_XML_RESOURCE_MAP = 0x0180
    private const val CHUNK_TABLE_PACKAGE = 0x0200
    private const val CHUNK_TABLE_TYPE_SPEC = 0x0202

    private const val TYPE_NULL = 0x00
    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_ATTRIBUTE = 0x02
    private const val TYPE_STRING = 0x03
    private const val TYPE_FLOAT = 0x04
    private const val TYPE_DIMENSION = 0x05
    private const val TYPE_FRACTION = 0x06
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12
    private const val TYPE_FIRST_COLOR = 0x1C
    private const val TYPE_LAST_COLOR = 0x1F

    fun isBinaryAxml(data: ByteArray): Boolean {
        if (data.size < 8) return false
        return (data[0].toInt() and 0xFF) == 0x03 &&
            (data[1].toInt() and 0xFF) == 0x00 &&
            (data[2].toInt() and 0xFF) == 0x08 &&
            (data[3].toInt() and 0xFF) == 0x00
    }

    fun isDex(data: ByteArray): Boolean {
        if (data.size < 8) return false
        return data[0] == 'd'.code.toByte() &&
            data[1] == 'e'.code.toByte() &&
            data[2] == 'x'.code.toByte() &&
            data[3] == '\n'.code.toByte() &&
            data[7] == 0.toByte()
    }

    fun isResourcesArsc(data: ByteArray): Boolean {
        if (data.size < 12) return false
        return (data[0].toInt() and 0xFF) == 0x02 &&
            (data[1].toInt() and 0xFF) == 0x00 &&
            (data[2].toInt() and 0xFF) == 0x0C &&
            (data[3].toInt() and 0xFF) == 0x00
    }

    fun isElf(data: ByteArray): Boolean {
        if (data.size < 20) return false
        return (data[0].toInt() and 0xFF) == 0x7F &&
            data[1] == 'E'.code.toByte() &&
            data[2] == 'L'.code.toByte() &&
            data[3] == 'F'.code.toByte()
    }

    fun detectAndInspect(entryName: String, data: ByteArray): BinaryInspectionResult? = runCatching {
        when {
            isBinaryAxml(data) -> decodeBinaryAxml(entryName, data)
            isDex(data) -> inspectDexBytes(entryName, data)
            isResourcesArsc(data) -> inspectResourcesArsc(entryName, data)
            isElf(data) -> inspectElfNativeLib(entryName, data)
            else -> null
        }
    }.getOrNull()

    fun decodeBinaryAxml(entryName: String, data: ByteArray): BinaryInspectionResult {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (data.size < 8) error("AXML file too short")
        val fileType = buf.getShort(0).toInt() and 0xFFFF
        val fileHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        if (fileType != CHUNK_AXML_FILE) error("Not a valid binary Android XML file")

        var offset = fileHeaderSize
        var strings: List<String> = emptyList()
        val nsPrefixes = mutableMapOf<String, String>()
        val pendingNamespaces = mutableListOf<Pair<String, String>>()
        val xml = StringBuilder(data.size.coerceAtMost(64 * 1024))
        xml.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")

        var indent = 0
        var elementCount = 0
        var attrTotal = 0
        val maxOutputChars = 220_000

        while (offset + 8 <= data.size && xml.length < maxOutputChars) {
            val chunkType = buf.getShort(offset).toInt() and 0xFFFF
            val headerSize = buf.getShort(offset + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(offset + 4)
            if (chunkSize < 8 || offset + chunkSize > data.size) break

            when (chunkType) {
                CHUNK_STRING_POOL -> {
                    strings = parseStringPool(data, offset, chunkSize)
                }
                CHUNK_XML_RESOURCE_MAP -> {
                    // Valid metadata chunk; decoded attributes still preserve @0x references when needed.
                }
                CHUNK_XML_START_NAMESPACE -> {
                    if (offset + headerSize + 8 <= data.size) {
                        val prefixIdx = buf.getInt(offset + headerSize)
                        val uriIdx = buf.getInt(offset + headerSize + 4)
                        val prefix = strings.getOrNull(prefixIdx).orEmpty()
                        val uri = strings.getOrNull(uriIdx).orEmpty()
                        if (prefix.isNotEmpty() && uri.isNotEmpty()) {
                            nsPrefixes[uri] = prefix
                            pendingNamespaces.add(prefix to uri)
                        }
                    }
                }
                CHUNK_XML_END_NAMESPACE -> {
                    if (offset + headerSize + 8 <= data.size) {
                        val uriIdx = buf.getInt(offset + headerSize + 4)
                        val uri = strings.getOrNull(uriIdx).orEmpty()
                        nsPrefixes.remove(uri)
                    }
                }
                CHUNK_XML_START_ELEMENT -> {
                    val base = offset + headerSize
                    if (base + 20 <= data.size) {
                        val nsIdx = buf.getInt(base)
                        val nameIdx = buf.getInt(base + 4)
                        val attrStart = buf.getShort(base + 8).toInt() and 0xFFFF
                        val attrSize = (buf.getShort(base + 10).toInt() and 0xFFFF).coerceAtLeast(20)
                        val attrCount = buf.getShort(base + 12).toInt() and 0xFFFF
                        val tagName = formatQName(nsPrefixes, strings.getOrNull(nsIdx), strings.getOrElse(nameIdx) { "element" })
                        elementCount++

                        appendIndent(xml, indent)
                        xml.append('<').append(tagName)

                        if (pendingNamespaces.isNotEmpty()) {
                            for ((p, u) in pendingNamespaces) {
                                xml.append('\n')
                                appendIndent(xml, indent + 1)
                                xml.append("xmlns:").append(p).append("=\"").append(escapeXml(u)).append('"')
                            }
                            pendingNamespaces.clear()
                        }

                        var attrOffset = base + attrStart
                        for (i in 0 until attrCount) {
                            if (attrOffset + 20 > offset + chunkSize) break
                            val aNsIdx = buf.getInt(attrOffset)
                            val aNameIdx = buf.getInt(attrOffset + 4)
                            val aRawIdx = buf.getInt(attrOffset + 8)
                            val aDataType = buf.get(attrOffset + 15).toInt() and 0xFF
                            val aData = buf.getInt(attrOffset + 16)

                            val attrName = formatQName(
                                nsPrefixes,
                                strings.getOrNull(aNsIdx),
                                strings.getOrElse(aNameIdx) { "attr_$i" }
                            )
                            val attrVal = formatTypedValue(aDataType, aData, aRawIdx, strings)
                            attrTotal++
                            xml.append('\n')
                            appendIndent(xml, indent + 1)
                            xml.append(attrName).append("=\"").append(escapeXml(attrVal)).append('"')
                            attrOffset += attrSize
                        }
                        xml.append(">\n")
                        indent++
                    }
                }
                CHUNK_XML_END_ELEMENT -> {
                    val base = offset + headerSize
                    if (base + 8 <= data.size) {
                        indent = (indent - 1).coerceAtLeast(0)
                        val nsIdx = buf.getInt(base)
                        val nameIdx = buf.getInt(base + 4)
                        val tagName = formatQName(nsPrefixes, strings.getOrNull(nsIdx), strings.getOrElse(nameIdx) { "element" })
                        appendIndent(xml, indent)
                        xml.append("</").append(tagName).append(">\n")
                    }
                }
                CHUNK_XML_CDATA -> {
                    val base = offset + headerSize
                    if (base + 4 <= data.size) {
                        val txtIdx = buf.getInt(base)
                        val txt = strings.getOrNull(txtIdx)
                        if (!txt.isNullOrBlank()) {
                            appendIndent(xml, indent)
                            xml.append(escapeXml(txt)).append('\n')
                        }
                    }
                }
            }

            offset += chunkSize
        }

        if (xml.length >= maxOutputChars) {
            xml.append("\n<!-- Output truncated for performance -->\n")
        }

        return BinaryInspectionResult(
            kind = BinaryInspectionKind.AXML,
            title = "Decoded Binary XML",
            summaryLines = listOf(
                "Entry: $entryName",
                "Elements: $elementCount • Attributes: $attrTotal • Strings: ${strings.size}",
                "Decoded from compiled Android AXML (read-only)"
            ),
            decodedContent = xml.toString().trimEnd()
        )
    }

    fun inspectDexBytes(entryName: String, data: ByteArray): BinaryInspectionResult {
        if (data.size < 112) error("DEX header truncated")
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = String(data, 4, 3, Charsets.US_ASCII)
        val checksum = buf.getInt(8).toLong() and 0xFFFFFFFFL
        val fileSize = buf.getInt(32).toLong() and 0xFFFFFFFFL
        val endianTag = buf.getInt(40)
        val endianLabel = when (endianTag) {
            0x12345678 -> "Little Endian"
            0x78563412 -> "Big Endian"
            else -> "0x${Integer.toHexString(endianTag)}"
        }
        val stringCount = buf.getInt(56).coerceAtLeast(0)
        val stringOff = buf.getInt(60)
        val typeCount = buf.getInt(64).coerceAtLeast(0)
        val typeOff = buf.getInt(68)
        val protoCount = buf.getInt(72).coerceAtLeast(0)
        val fieldCount = buf.getInt(80).coerceAtLeast(0)
        val methodCount = buf.getInt(88).coerceAtLeast(0)
        val classCount = buf.getInt(96).coerceAtLeast(0)
        val classOff = buf.getInt(100)

        val sha1Hex = data.sliceArray(12 until 32).joinToString("") { "%02x".format(it) }

        fun readDexStringAtIndex(idx: Int): String? {
            if (idx < 0 || idx >= stringCount || stringOff <= 0) return null
            val idPos = stringOff + idx * 4
            if (idPos + 4 > data.size) return null
            val strDataOff = buf.getInt(idPos)
            if (strDataOff <= 0 || strDataOff >= data.size) return null
            var p = strDataOff
            // Skip ULEB128 utf16_size
            var shift = 0
            while (p < data.size && shift <= 28) {
                val b = data[p++].toInt() and 0xFF
                if ((b and 0x80) == 0) break
                shift += 7
            }
            val start = p
            while (p < data.size && data[p] != 0.toByte() && (p - start) < 200) {
                p++
            }
            return runCatching { String(data, start, p - start, Charsets.UTF_8) }.getOrNull()
        }

        val sampleClasses = mutableListOf<String>()
        if (classOff > 0 && typeOff > 0 && stringOff > 0) {
            val maxClasses = minOf(classCount, 80)
            for (i in 0 until maxClasses) {
                val defOff = classOff + i * 32
                if (defOff + 4 > data.size) break
                val typeIdx = buf.getInt(defOff)
                if (typeIdx !in 0 until typeCount) continue
                val tPos = typeOff + typeIdx * 4
                if (tPos + 4 > data.size) continue
                val descIdx = buf.getInt(tPos)
                val raw = readDexStringAtIndex(descIdx) ?: continue
                val pretty = raw.removePrefix("L").removeSuffix(";").replace('/', '.')
                sampleClasses.add(pretty)
            }
        }

        val sampleStrings = mutableListOf<String>()
        if (stringOff > 0) {
            val maxStr = minOf(stringCount, 60)
            for (i in 0 until maxStr) {
                val s = readDexStringAtIndex(i)?.replace('\n', ' ')?.replace('\r', ' ')
                if (!s.isNullOrBlank()) sampleStrings.add(s)
            }
        }

        val body = buildString {
            appendLine("=== DEX Bytecode Header ===")
            appendLine("File: $entryName")
            appendLine("DEX Version: $version")
            appendLine("Endianness: $endianLabel")
            appendLine("Declared Size: $fileSize bytes")
            appendLine("Adler32 Checksum: 0x${checksum.toString(16).uppercase(Locale.ROOT)}")
            appendLine("SHA-1: $sha1Hex")
            appendLine()
            appendLine("=== Table Counts ===")
            appendLine("Classes: $classCount")
            appendLine("Methods: $methodCount")
            appendLine("Fields:  $fieldCount")
            appendLine("Protos:  $protoCount")
            appendLine("Types:   $typeCount")
            appendLine("Strings: $stringCount")
            if (sampleClasses.isNotEmpty()) {
                appendLine()
                appendLine("=== Sample Class Definitions (${sampleClasses.size} of $classCount) ===")
                sampleClasses.forEach { appendLine("• $it") }
            }
            if (sampleStrings.isNotEmpty()) {
                appendLine()
                appendLine("=== Sample String Table (${sampleStrings.size} of $stringCount) ===")
                sampleStrings.forEachIndexed { idx, s -> appendLine("[$idx] $s") }
            }
        }

        return BinaryInspectionResult(
            kind = BinaryInspectionKind.DEX,
            title = "DEX Bytecode Inspector",
            summaryLines = listOf(
                "DEX v$version • $classCount classes • $methodCount methods",
                "$fieldCount fields • $stringCount strings • $endianLabel"
            ),
            decodedContent = body.trimEnd()
        )
    }

    fun inspectResourcesArsc(entryName: String, data: ByteArray): BinaryInspectionResult {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val fileSize = buf.getInt(4).toLong() and 0xFFFFFFFFL
        val packageCount = buf.getInt(8).coerceAtLeast(0)

        var offset = headerSize
        var globalStrings: List<String> = emptyList()
        val packages = mutableListOf<String>()
        var typeSpecCount = 0

        while (offset + 8 <= data.size) {
            val type = buf.getShort(offset).toInt() and 0xFFFF
            val chunkSize = buf.getInt(offset + 4)
            if (chunkSize < 8 || offset + chunkSize > data.size) break
            when (type) {
                CHUNK_STRING_POOL -> if (globalStrings.isEmpty()) {
                    globalStrings = parseStringPool(data, offset, chunkSize, maxStrings = 120)
                }
                CHUNK_TABLE_PACKAGE -> {
                    if (offset + 12 + 256 <= data.size) {
                        val pkgId = buf.getInt(offset + 8)
                        val nameBytes = data.sliceArray(offset + 12 until offset + 12 + 256)
                        val pkgName = String(nameBytes, Charsets.UTF_16LE).substringBefore('\u0000')
                        packages.add("0x${pkgId.toString(16).padStart(2, '0')} — $pkgName")
                    }
                    // Scan nested chunks briefly for type specs
                    val pkgHeaderSize = buf.getShort(offset + 2).toInt() and 0xFFFF
                    var inner = offset + pkgHeaderSize
                    val pkgEnd = offset + chunkSize
                    var guard = 0
                    while (inner + 8 <= pkgEnd && guard < 2000) {
                        val iType = buf.getShort(inner).toInt() and 0xFFFF
                        val iSize = buf.getInt(inner + 4)
                        if (iSize < 8 || inner + iSize > pkgEnd) break
                        if (iType == CHUNK_TABLE_TYPE_SPEC) typeSpecCount++
                        inner += iSize
                        guard++
                    }
                }
            }
            offset += chunkSize
        }

        val body = buildString {
            appendLine("=== Android Resource Table (resources.arsc) ===")
            appendLine("File: $entryName")
            appendLine("Declared Size: $fileSize bytes")
            appendLine("Packages: $packageCount")
            appendLine("Type Specs Found: $typeSpecCount")
            if (packages.isNotEmpty()) {
                appendLine()
                appendLine("=== Packages ===")
                packages.forEach { appendLine("• $it") }
            }
            if (globalStrings.isNotEmpty()) {
                appendLine()
                appendLine("=== Sample Global Resource Strings (${globalStrings.size}) ===")
                globalStrings.take(100).forEachIndexed { idx, s ->
                    val clean = s.replace('\n', ' ').replace('\r', ' ')
                    if (clean.isNotBlank()) appendLine("[$idx] $clean")
                }
            }
        }

        return BinaryInspectionResult(
            kind = BinaryInspectionKind.ARSC,
            title = "Resource Table Inspector",
            summaryLines = listOf(
                "$packageCount package(s) • $typeSpecCount type spec(s)",
                "${globalStrings.size} sampled global strings"
            ),
            decodedContent = body.trimEnd()
        )
    }

    fun inspectElfNativeLib(entryName: String, data: ByteArray): BinaryInspectionResult {
        val bits = when (data[4].toInt()) {
            1 -> "32-bit (ELF32)"
            2 -> "64-bit (ELF64)"
            else -> "Unknown class"
        }
        val isLe = data[5].toInt() == 1
        val order = if (isLe) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val endianLabel = if (isLe) "Little Endian" else "Big Endian"
        val buf = ByteBuffer.wrap(data).order(order)

        val eType = buf.getShort(16).toInt() and 0xFFFF
        val typeLabel = when (eType) {
            1 -> "ET_REL (Relocatable)"
            2 -> "ET_EXEC (Executable)"
            3 -> "ET_DYN (Shared Library .so)"
            4 -> "ET_CORE (Core Dump)"
            else -> "Type 0x${eType.toString(16)}"
        }
        val eMachine = buf.getShort(18).toInt() and 0xFFFF
        val abiLabel = when (eMachine) {
            3 -> "x86 (EM_386)"
            40 -> "armeabi / armeabi-v7a (EM_ARM)"
            62 -> "x86_64 (EM_X86_64)"
            183 -> "arm64-v8a (EM_AARCH64)"
            243 -> "riscv64 (EM_RISCV)"
            else -> "Machine ID $eMachine"
        }
        val abiVersion = data[8].toInt() and 0xFF
        val entryPoint = if (data[4].toInt() == 2 && data.size >= 32) {
            "0x${buf.getLong(24).toULong().toString(16)}"
        } else if (data.size >= 28) {
            "0x${(buf.getInt(24).toLong() and 0xFFFFFFFFL).toString(16)}"
        } else "N/A"
        val shNum = if (data[4].toInt() == 2 && data.size >= 62) {
            buf.getShort(60).toInt() and 0xFFFF
        } else if (data[4].toInt() == 1 && data.size >= 50) {
            buf.getShort(48).toInt() and 0xFFFF
        } else 0
        val phNum = if (data[4].toInt() == 2 && data.size >= 58) {
            buf.getShort(56).toInt() and 0xFFFF
        } else if (data[4].toInt() == 1 && data.size >= 46) {
            buf.getShort(44).toInt() and 0xFFFF
        } else 0

        val body = buildString {
            appendLine("=== Native Library (ELF) Metadata ===")
            appendLine("File: $entryName")
            appendLine("Class: $bits")
            appendLine("Endianness: $endianLabel")
            appendLine("Object Type: $typeLabel")
            appendLine("Architecture / ABI: $abiLabel")
            appendLine("ABI Version: $abiVersion")
            appendLine("Entry Point: $entryPoint")
            appendLine("Program Headers: $phNum")
            appendLine("Section Headers: $shNum")
            appendLine("Read Size: ${data.size} bytes")
        }

        return BinaryInspectionResult(
            kind = BinaryInspectionKind.ELF,
            title = "Native Library (.so) Inspector",
            summaryLines = listOf(
                "$abiLabel • $bits",
                "$typeLabel • $phNum phdr / $shNum shdr"
            ),
            decodedContent = body.trimEnd()
        )
    }

    private fun parseStringPool(
        data: ByteArray,
        offset: Int,
        chunkSize: Int,
        maxStrings: Int = 10_000
    ): List<String> {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (offset + 28 > data.size) return emptyList()
        val stringCount = buf.getInt(offset + 8).coerceAtLeast(0).coerceAtMost(maxStrings)
        val flags = buf.getInt(offset + 16)
        val stringsStart = buf.getInt(offset + 20)
        val isUtf8 = (flags and 0x100) != 0
        val chunkEnd = offset + chunkSize
        val poolDataBase = offset + stringsStart
        val out = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val idxPos = offset + 28 + i * 4
            if (idxPos + 4 > chunkEnd) break
            val rel = buf.getInt(idxPos)
            val strPos = poolDataBase + rel
            if (strPos < 0 || strPos >= chunkEnd) {
                out.add("")
                continue
            }
            val s = if (isUtf8) readPoolUtf8(data, strPos, chunkEnd) else readPoolUtf16(data, strPos, chunkEnd)
            out.add(s)
        }
        return out
    }

    private fun readPoolUtf8(data: ByteArray, start: Int, limit: Int): String {
        var p = start
        // utf16 len (1-2 bytes)
        if (p >= limit) return ""
        var u16Len = data[p++].toInt() and 0xFF
        if ((u16Len and 0x80) != 0 && p < limit) {
            u16Len = ((u16Len and 0x7F) shl 8) or (data[p++].toInt() and 0xFF)
        }
        // utf8 byte len (1-2 bytes)
        if (p >= limit) return ""
        var byteLen = data[p++].toInt() and 0xFF
        if ((byteLen and 0x80) != 0 && p < limit) {
            byteLen = ((byteLen and 0x7F) shl 8) or (data[p++].toInt() and 0xFF)
        }
        val safeLen = byteLen.coerceIn(0, (limit - p).coerceAtLeast(0))
        return String(data, p, safeLen, Charsets.UTF_8)
    }

    private fun readPoolUtf16(data: ByteArray, start: Int, limit: Int): String {
        if (start + 2 > limit) return ""
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var p = start
        var charLen = buf.getShort(p).toInt() and 0xFFFF
        p += 2
        if ((charLen and 0x8000) != 0) {
            if (p + 2 > limit) return ""
            charLen = ((charLen and 0x7FFF) shl 16) or (buf.getShort(p).toInt() and 0xFFFF)
            p += 2
        }
        val byteLen = (charLen * 2).coerceIn(0, (limit - p).coerceAtLeast(0))
        return String(data, p, byteLen, Charsets.UTF_16LE)
    }

    private fun formatQName(nsPrefixes: Map<String, String>, nsUri: String?, local: String): String {
        val prefix = if (!nsUri.isNullOrEmpty()) nsPrefixes[nsUri] else null
        return if (!prefix.isNullOrEmpty()) "$prefix:$local" else local
    }

    private fun formatTypedValue(type: Int, data: Int, rawStringIdx: Int, strings: List<String>): String {
        if (rawStringIdx in strings.indices) return strings[rawStringIdx]
        return when (type) {
            TYPE_NULL -> ""
            TYPE_STRING -> strings.getOrElse(data) { "" }
            TYPE_REFERENCE -> "@0x${data.toUInt().toString(16).padStart(8, '0')}"
            TYPE_ATTRIBUTE -> "?0x${data.toUInt().toString(16).padStart(8, '0')}"
            TYPE_FLOAT -> java.lang.Float.intBitsToFloat(data).toString()
            TYPE_DIMENSION -> formatComplex(data, isFraction = false)
            TYPE_FRACTION -> formatComplex(data, isFraction = true)
            TYPE_INT_DEC -> data.toString()
            TYPE_INT_HEX -> "0x${data.toUInt().toString(16)}"
            TYPE_INT_BOOLEAN -> if (data != 0) "true" else "false"
            in TYPE_FIRST_COLOR..TYPE_LAST_COLOR -> "#${data.toUInt().toString(16).padStart(8, '0').uppercase(Locale.ROOT)}"
            else -> "0x${data.toUInt().toString(16)}"
        }
    }

    private fun formatComplex(value: Int, isFraction: Boolean): String {
        val mantissa = (value shr 8).toDouble()
        val radix = (value shr 4) and 0x3
        val scale = when (radix) {
            0 -> 1.0
            1 -> 1.0 / (1 shl 7)
            2 -> 1.0 / (1 shl 15)
            else -> 1.0 / (1 shl 23)
        }
        val unit = if (isFraction) {
            if ((value and 0xF) == 1) "%p" else "%"
        } else {
            when (value and 0xF) {
                0 -> "px"
                1 -> "dp"
                2 -> "sp"
                3 -> "pt"
                4 -> "in"
                5 -> "mm"
                else -> ""
            }
        }
        val num = if (isFraction) mantissa * scale * 100.0 else mantissa * scale
        return String.format(Locale.US, "%.2f%s", num, unit)
    }

    private fun appendIndent(sb: StringBuilder, depth: Int) {
        repeat(depth.coerceAtMost(24)) { sb.append("  ") }
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
