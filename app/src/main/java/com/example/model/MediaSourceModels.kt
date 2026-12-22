package com.example.model

enum class MediaSourceKind(val label: String) {
    PHOTO("Photos"),
    VIDEO("Videos")
}

/**
 * Represents a real photo or video source folder (MediaStore album/bucket or user-picked SAF folder).
 */
data class MediaSourceFolder(
    val id: String,
    val displayName: String,
    val kind: MediaSourceKind,
    val isCustomSaf: Boolean,
    val itemCount: Int,
    val totalBytes: Long,
    val bucketKey: String? = null,
    val safUriString: String? = null,
    val relativePath: String? = null,
    val permissionRevoked: Boolean = false,
    val isSelected: Boolean = true,
    val categoryRank: Int = 100
)

/**
 * Persisted user preferences controlling which folders supply photos to Gallery
 * and videos to Video Player. Photo and video lists are stored independently.
 *
 * Excluded IDs default to empty so all accessible device folders are included automatically
 * on first launch and newly added folders show up without manual reconfiguration.
 */
data class MediaSourcePreferences(
    val excludedPhotoFolderIds: Set<String> = emptySet(),
    val excludedVideoFolderIds: Set<String> = emptySet(),
    val customPhotoSafUris: Set<String> = emptySet(),
    val customVideoSafUris: Set<String> = emptySet()
)
