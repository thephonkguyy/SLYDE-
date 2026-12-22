package com.example.data.storage

import android.net.Uri
import com.example.model.FileItem
import java.io.File

/**
 * User-configurable Storage Visibility controls.
 * Defaults enforce strict privacy protection for system, app-private, cache, and hidden files.
 */
data class StorageVisibilitySettings(
    val hideHiddenFiles: Boolean = true,
    val hideSystemFolders: Boolean = true,
    val hideAppPrivateDirs: Boolean = true,
    val hideCacheDirs: Boolean = true,
    val showProtectedLocations: Boolean = false
)

/**
 * Classification describing why a file or directory may be restricted or hidden.
 */
enum class StorageVisibilityClassification {
    ACCESSIBLE,
    HIDDEN_DOT,
    CACHE_DIR,
    SYSTEM_RELATED,
    APP_PRIVATE,
    RESTRICTED_INACCESSIBLE
}

/**
 * Privacy-first path and URI classifier.
 *
 * Ensures sensitive Android internal/app-private/system/cache paths are hidden from normal
 * browsing and NEVER allowed into automatic deletion queues.
 */
object StoragePrivacyPolicy {

    private val cacheSegmentNames = setOf(
        "cache",
        ".cache",
        "code_cache",
        "thumbnails",
        ".thumbnails",
        "exo_cache",
        "image_manager_disk_cache",
        "coil_disk_cache",
        "media_thumbs",
        "webview"
    )

    private val systemSegmentNames = setOf(
        "lost+found",
        ".android_secure",
        "system volume information",
        "\$recycle.bin"
    )

    private val systemAbsolutePrefixes = listOf(
        "/system",
        "/proc",
        "/sys",
        "/dev",
        "/vendor",
        "/product",
        "/apex",
        "/oem",
        "/odm",
        "/mnt/asec",
        "/mnt/obb"
    )

    private data class ParsedLocation(
        val lowerPath: String,
        val lowerJoined: String,
        val rawSegments: List<String>,
        val lowerSegments: List<String>
    )

    private fun parseLocation(name: String, path: String?, uriString: String?): ParsedLocation {
        val decodedUri = if (!uriString.isNullOrBlank()) {
            runCatching { Uri.decode(uriString) }.getOrDefault(uriString)
        } else {
            ""
        }
        val rawSegments = ArrayList<String>(8)
        val lowerSegments = ArrayList<String>(8)
        fun collectSegments(raw: String) {
            if (raw.isEmpty()) return
            var start = 0
            val len = raw.length
            for (i in 0..len) {
                if (i == len || raw[i] == '/' || raw[i] == '\\') {
                    if (i > start) {
                        val seg = raw.substring(start, i).trim()
                        if (seg.isNotEmpty()) {
                            rawSegments.add(seg)
                            lowerSegments.add(seg.lowercase())
                        }
                    }
                    start = i + 1
                }
            }
        }
        if (!path.isNullOrBlank()) collectSegments(path)
        if (decodedUri.isNotEmpty()) {
            val docPart = decodedUri.substringAfterLast(':', decodedUri)
            collectSegments(docPart)
        }
        if (name.isNotBlank()) collectSegments(name)

        val lowerPath = (path ?: "").lowercase().replace('\\', '/')
        val lowerJoined = buildString((path?.length ?: 0) + decodedUri.length + name.length + 2) {
            if (!path.isNullOrEmpty()) append(path)
            append('/')
            append(decodedUri)
            append('/')
            append(name)
        }.lowercase().replace('\\', '/')

        return ParsedLocation(
            lowerPath = lowerPath,
            lowerJoined = lowerJoined,
            rawSegments = rawSegments,
            lowerSegments = lowerSegments
        )
    }

    private fun isAndroidDataOrObb(parsed: ParsedLocation): Boolean {
        val j = parsed.lowerJoined
        return j.contains("/android/data") ||
            j.contains(":android/data") ||
            j.endsWith("android/data") ||
            j.contains("/android/obb") ||
            j.contains(":android/obb") ||
            j.endsWith("android/obb") ||
            j.contains("/android/sandbox") ||
            j.contains(":android/sandbox")
    }

    private fun isAppPrivate(parsed: ParsedLocation): Boolean {
        if (isAndroidDataOrObb(parsed)) return true
        val lp = parsed.lowerPath
        if (lp.startsWith("/data/data") ||
            lp.startsWith("/data/user") ||
            lp.contains("/app_trash") ||
            lp.contains("/files/app_trash") ||
            lp.contains("/sylde_vault") ||
            lp.contains("/sylde_vault_tmp")
        ) {
            return true
        }
        val segs = parsed.lowerSegments
        val androidIdx = segs.indexOf("android")
        if (androidIdx >= 0 && androidIdx + 1 < segs.size) {
            val child = segs[androidIdx + 1]
            if (child == "data" || child == "obb" || child == "sandbox") return true
        }
        return false
    }

    private fun isSystemRelated(name: String, parsed: ParsedLocation): Boolean {
        val lp = parsed.lowerPath
        if (systemAbsolutePrefixes.any { lp == it || lp.startsWith("$it/") }) {
            return true
        }
        val segs = parsed.lowerSegments
        if (segs.any { it in systemSegmentNames }) return true

        val androidIdx = segs.indexOf("android")
        if (androidIdx >= 0) {
            if (androidIdx == segs.lastIndex && name.equals("Android", ignoreCase = true)) {
                return true
            }
            if (androidIdx + 1 < segs.size) {
                val sub = segs[androidIdx + 1]
                if (sub == "data" || sub == "obb" || sub == "sandbox" || sub == "media" || sub == "obj") {
                    return true
                }
            }
        }
        return false
    }

    fun isHiddenDotEntry(name: String, path: String? = null, uriString: String? = null): Boolean {
        if (name.startsWith(".")) return true
        return parseLocation(name, path, uriString).rawSegments.any { it.startsWith(".") }
    }

    fun isAndroidDataOrObb(name: String, path: String? = null, uriString: String? = null): Boolean {
        return isAndroidDataOrObb(parseLocation(name, path, uriString))
    }

    fun isAppPrivatePath(name: String, path: String? = null, uriString: String? = null): Boolean {
        return isAppPrivate(parseLocation(name, path, uriString))
    }

    fun isSystemRelatedPath(name: String, path: String? = null, uriString: String? = null): Boolean {
        return isSystemRelated(name, parseLocation(name, path, uriString))
    }

    fun isCacheDirectory(name: String, path: String? = null, uriString: String? = null): Boolean {
        return parseLocation(name, path, uriString).lowerSegments.any { it in cacheSegmentNames }
    }

    /**
     * Returns true if the item resides in a protected system, Android/data, Android/obb,
     * or application-private location that must NEVER enter automatic deletion queues.
     */
    fun isProtectedLocation(name: String, path: String? = null, uriString: String? = null): Boolean {
        val parsed = parseLocation(name, path, uriString)
        return isAndroidDataOrObb(parsed) || isAppPrivate(parsed) || isSystemRelated(name, parsed)
    }

    fun isProtectedLocation(item: FileItem): Boolean {
        return isProtectedLocation(item.name, item.path, item.uri.toString())
    }

    fun classify(
        name: String,
        path: String? = null,
        uriString: String? = null,
        isReadable: Boolean = true
    ): StorageVisibilityClassification {
        if (!isReadable) return StorageVisibilityClassification.RESTRICTED_INACCESSIBLE
        val parsed = parseLocation(name, path, uriString)
        if (isAppPrivate(parsed)) return StorageVisibilityClassification.APP_PRIVATE
        if (isSystemRelated(name, parsed)) return StorageVisibilityClassification.SYSTEM_RELATED
        if (parsed.lowerSegments.any { it in cacheSegmentNames }) return StorageVisibilityClassification.CACHE_DIR
        if (name.startsWith(".") || parsed.rawSegments.any { it.startsWith(".") }) return StorageVisibilityClassification.HIDDEN_DOT
        return StorageVisibilityClassification.ACCESSIBLE
    }

    fun classify(item: FileItem, isReadable: Boolean = true): StorageVisibilityClassification {
        return classify(item.name, item.path, item.uri.toString(), isReadable)
    }

    fun isVaultInternalPath(path: String? = null, uriString: String? = null): Boolean {
        val combined = ((path ?: "") + "/" + (uriString?.let { runCatching { Uri.decode(it) }.getOrDefault(it) } ?: ""))
            .lowercase()
            .replace('\\', '/')
        return combined.contains("/sylde_vault") || combined.contains("/sylde_vault_tmp")
    }

    /**
     * Determines whether an entry should be visible in file browsing and media lists
     * according to the user's [StorageVisibilitySettings].
     */
    fun shouldExposeInBrowsing(
        name: String,
        path: String? = null,
        uriString: String? = null,
        isReadable: Boolean = true,
        settings: StorageVisibilitySettings = StorageVisibilitySettings()
    ): Boolean {
        if (!isReadable) return false
        val parsed = parseLocation(name, path, uriString)
        if (parsed.lowerJoined.contains("/sylde_vault") || parsed.lowerJoined.contains("/sylde_vault_tmp")) return false
        if (isAppPrivate(parsed)) {
            if (!settings.showProtectedLocations || settings.hideAppPrivateDirs) return false
        }
        if (isSystemRelated(name, parsed)) {
            if (!settings.showProtectedLocations || settings.hideSystemFolders) return false
        }
        if (settings.hideCacheDirs && parsed.lowerSegments.any { it in cacheSegmentNames }) {
            return false
        }
        if (settings.hideHiddenFiles && (name.startsWith(".") || parsed.rawSegments.any { it.startsWith(".") })) {
            return false
        }
        return true
    }

    fun shouldExposeInBrowsing(
        item: FileItem,
        settings: StorageVisibilitySettings = StorageVisibilitySettings(),
        isReadable: Boolean = true
    ): Boolean {
        return shouldExposeInBrowsing(
            name = item.name,
            path = item.path,
            uriString = item.uri.toString(),
            isReadable = isReadable,
            settings = settings
        )
    }

    /**
     * Strict guard for Swipe Cleaner candidate eligibility:
     * Protected locations and unreadable files can NEVER enter the Swipe Cleaner deletion queue,
     * even if the user enables "Show protected locations" for read-only inspection.
     */
    fun isEligibleForSwipeCleaner(
        item: FileItem,
        settings: StorageVisibilitySettings = StorageVisibilitySettings(),
        isReadable: Boolean = true
    ): Boolean {
        if (item.isDirectory || item.isTrashed || !isReadable) return false
        val parsed = parseLocation(item.name, item.path, item.uri.toString())
        if (isAndroidDataOrObb(parsed) || isAppPrivate(parsed) || isSystemRelated(item.name, parsed)) return false
        if (settings.hideCacheDirs && parsed.lowerSegments.any { it in cacheSegmentNames }) return false
        if (settings.hideHiddenFiles && (item.name.startsWith(".") || parsed.rawSegments.any { it.startsWith(".") })) return false
        return true
    }

    fun isDirectoryReadable(file: File): Boolean {
        return try {
            file.exists() && file.canRead()
        } catch (_: SecurityException) {
            false
        }
    }
}
