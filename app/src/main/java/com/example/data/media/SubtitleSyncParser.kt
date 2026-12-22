package com.example.data.media

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SubtitleCue(
    val startMillis: Long,
    val endMillis: Long,
    val text: String
)

object SubtitleSyncParser {

    private val BLOCK_SPLIT_REGEX = Regex("\n{2,}")
    private val WHITESPACE_SPLIT_REGEX = Regex("\\s+")
    private val HTML_TAG_REGEX = Regex("<[^>]+>")

    suspend fun loadFromUri(context: Context, uri: Uri): Result<List<SubtitleCue>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Cannot read subtitle file")
            parse(raw)
        }
    }

    fun parse(rawText: String): List<SubtitleCue> {
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        val cues = mutableListOf<SubtitleCue>()
        val blocks = normalized.split(BLOCK_SPLIT_REGEX)
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            if (lines.first().startsWith("WEBVTT", ignoreCase = true) ||
                lines.first().startsWith("NOTE", ignoreCase = true)
            ) {
                continue
            }

            val timingLineIdx = lines.indexOfFirst { it.contains("-->") }
            if (timingLineIdx < 0) continue
            val timingParts = lines[timingLineIdx].split("-->")
            if (timingParts.size < 2) continue

            val startMs = parseTimestampMs(timingParts[0].trim()) ?: continue
            val endToken = timingParts[1].trim().split(WHITESPACE_SPLIT_REGEX).firstOrNull() ?: continue
            val endMs = parseTimestampMs(endToken) ?: continue
            if (endMs <= startMs) continue

            val cueText = lines.drop(timingLineIdx + 1)
                .joinToString("\n")
                .replace(HTML_TAG_REGEX, "")
                .trim()
            if (cueText.isNotEmpty()) {
                cues.add(SubtitleCue(startMs, endMs, cueText))
            }
        }
        return cues.sortedBy { it.startMillis }
    }

    fun activeCueText(cues: List<SubtitleCue>, positionMs: Long, offsetMs: Long): String? {
        if (cues.isEmpty()) return null
        val adjusted = (positionMs - offsetMs).coerceAtLeast(0L)
        // Binary search for last cue with startMillis <= adjusted
        var low = 0
        var high = cues.lastIndex
        var candidateIdx = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val cue = cues[mid]
            if (cue.startMillis <= adjusted) {
                candidateIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (candidateIdx < 0) return null
        // Check backward briefly in case of overlapping cues
        var idx = candidateIdx
        while (idx >= 0) {
            val cue = cues[idx]
            if (adjusted <= cue.endMillis && adjusted >= cue.startMillis) {
                return cue.text
            }
            if (idx < candidateIdx && adjusted - cue.startMillis > 30_000L) break
            idx--
        }
        return null
    }

    fun parseTimestampMs(token: String): Long? {
        val clean = token.trim().replace(',', '.')
        val parts = clean.split(':')
        return try {
            when (parts.size) {
                3 -> {
                    val h = parts[0].toLong()
                    val m = parts[1].toLong()
                    val secParts = parts[2].split('.')
                    val s = secParts[0].toLong()
                    val ms = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLong() ?: 0L
                    ((h * 3600) + (m * 60) + s) * 1000L + ms
                }
                2 -> {
                    val m = parts[0].toLong()
                    val secParts = parts[1].split('.')
                    val s = secParts[0].toLong()
                    val ms = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLong() ?: 0L
                    ((m * 60) + s) * 1000L + ms
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}
