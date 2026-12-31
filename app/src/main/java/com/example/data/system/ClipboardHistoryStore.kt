package com.example.data.system

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class ClipboardEntryType {
    TEXT,
    LINK,
    NON_TEXT
}

data class PersistedClipboardEntry(
    val id: String,
    val text: String,
    val timestamp: Long,
    val isPinned: Boolean = false,
    val type: ClipboardEntryType = ClipboardEntryType.TEXT,
    val contentDescription: String? = null
)

/**
 * Lightweight, 100% offline atomic JSON store for Clipboard Manager history.
 * Avoids risky Room schema migrations while ensuring edits, pins, additions,
 * deletions, and captured clips persist reliably across app restarts.
 */
class ClipboardHistoryStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "clipboard_history.json")
    private val lock = Any()

    suspend fun loadEntries(): List<PersistedClipboardEntry> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (!file.exists()) {
                val defaults = defaultSeedEntries()
                writeLocked(defaults)
                return@synchronized defaults
            }
            runCatching {
                val raw = file.readText(Charsets.UTF_8)
                val arr = JSONArray(raw)
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                        val text = obj.optString("text")
                        val ts = obj.optLong("timestamp", System.currentTimeMillis())
                        val pinned = obj.optBoolean("isPinned", false)
                        val typeName = obj.optString("type", ClipboardEntryType.TEXT.name)
                        val type = runCatching { ClipboardEntryType.valueOf(typeName) }
                            .getOrDefault(ClipboardEntryType.TEXT)
                        val desc = if (obj.has("contentDescription") && !obj.isNull("contentDescription")) {
                            obj.optString("contentDescription")
                        } else null
                        add(
                            PersistedClipboardEntry(
                                id = id,
                                text = text,
                                timestamp = ts,
                                isPinned = pinned,
                                type = type,
                                contentDescription = desc
                            )
                        )
                    }
                }
            }.getOrElse {
                emptyList()
            }
        }
    }

    suspend fun saveEntries(entries: List<PersistedClipboardEntry>) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            writeLocked(entries)
        }
    }

    private fun writeLocked(entries: List<PersistedClipboardEntry>) {
        runCatching {
            val arr = JSONArray()
            entries.forEach { entry ->
                arr.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("text", entry.text)
                        put("timestamp", entry.timestamp)
                        put("isPinned", entry.isPinned)
                        put("type", entry.type.name)
                        if (entry.contentDescription != null) {
                            put("contentDescription", entry.contentDescription)
                        }
                    }
                )
            }
            val parent = file.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        fun detectType(text: String): ClipboardEntryType {
            val trimmed = text.trim()
            return if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                ClipboardEntryType.LINK
            } else {
                ClipboardEntryType.TEXT
            }
        }

        private fun defaultSeedEntries(): List<PersistedClipboardEntry> {
            val now = System.currentTimeMillis()
            return listOf(
                PersistedClipboardEntry(
                    id = "1",
                    text = "https://github.com/google/ai-slyde",
                    timestamp = now - 3_600_000L,
                    isPinned = true,
                    type = ClipboardEntryType.LINK
                ),
                PersistedClipboardEntry(
                    id = "2",
                    text = "Jetpack Compose material design 3 dynamic glass rendering system",
                    timestamp = now - 7_200_000L,
                    isPinned = false,
                    type = ClipboardEntryType.TEXT
                ),
                PersistedClipboardEntry(
                    id = "3",
                    text = "SKD948-2849-1029-4820",
                    timestamp = now - 14_400_000L,
                    isPinned = false,
                    type = ClipboardEntryType.TEXT
                )
            )
        }
    }
}
