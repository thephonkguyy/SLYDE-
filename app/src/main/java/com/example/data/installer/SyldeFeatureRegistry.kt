package com.example.data.installer

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector

data class SyldeFeatureEntry(
    val id: String,
    val name: String,
    val category: String,
    val icon: ImageVector,
    val shortDescription: String,
    val detailedDescription: String,
    val status: FeatureStatus = FeatureStatus.AVAILABLE,
    val introducedVersion: String,
    val latestVersion: String,
    val isNew: Boolean = false
)

enum class FeatureStatus(val label: String) {
    AVAILABLE("Available"),
    EXPERIMENTAL("Experimental")
}

object SyldeFeatureRegistry {
    val categories = listOf(
        "File Management",
        "Gallery & Media",
        "Video Player",
        "Privacy & Security",
        "Private Vault",
        "Storage Management",
        "Device Monitoring",
        "APK & XAPK Tools",
        "Archive Manager",
        "File Conversion",
        "Search & Analysis",
        "Automation",
        "App Management",
        "Performance & System"
    )

    val features = listOf(
        SyldeFeatureEntry(
            id = "file_explorer",
            name = "File Explorer",
            category = "File Management",
            icon = Icons.Outlined.Folder,
            shortDescription = "High-performance local file & folder browser.",
            detailedDescription = "Browse internal storage, SD cards, and connected USB OTG drives. Supports copy, move, rename, delete, archiving, and detailed storage metadata.",
            introducedVersion = "1.0.0",
            latestVersion = "1.2.0"
        ),
        SyldeFeatureEntry(
            id = "media_gallery",
            name = "Media Gallery",
            category = "Gallery & Media",
            icon = Icons.Outlined.PhotoLibrary,
            shortDescription = "Organized photo & video media library.",
            detailedDescription = "Automatic grouping by albums, screenshots, favorites, and file sizes with customizable grid layouts and fast thumbnail caching.",
            introducedVersion = "1.0.0",
            latestVersion = "1.2.0"
        ),
        SyldeFeatureEntry(
            id = "video_player",
            name = "Video Player",
            category = "Video Player",
            icon = Icons.Outlined.VideoLibrary,
            shortDescription = "Advanced media player with VLC timeline & gestures.",
            detailedDescription = "Features precise timeline scrubbing with timestamp previews, YouTube-style press-and-hold 2x playback, background audio, and gesture volume/brightness control.",
            introducedVersion = "1.1.0",
            latestVersion = "1.2.0",
            isNew = true
        ),
        SyldeFeatureEntry(
            id = "private_vault",
            name = "Private Vault",
            category = "Private Vault",
            icon = Icons.Outlined.Lock,
            shortDescription = "AES-256-GCM Keystore encrypted private storage.",
            detailedDescription = "Protects sensitive files using hardware-backed Android Keystore and AES-256-GCM chunked streaming encryption. Completely offline with zero cloud backup.",
            introducedVersion = "1.0.0",
            latestVersion = "1.2.0"
        ),
        SyldeFeatureEntry(
            id = "vault_security_center",
            name = "Vault Security Center",
            category = "Private Vault",
            icon = Icons.Outlined.Shield,
            shortDescription = "Intelligent offline security monitoring.",
            detailedDescription = "Monitors encryption integrity, Keystore health, biometric authentication status, and provides smart security recommendations.",
            introducedVersion = "1.2.0",
            latestVersion = "1.2.0",
            isNew = true
        ),
        SyldeFeatureEntry(
            id = "swipe_cleaner",
            name = "Swipe Cleaner",
            category = "Storage Management",
            icon = Icons.Outlined.AutoAwesome,
            shortDescription = "Tinder-style gesture file organizer.",
            detailedDescription = "Quickly review and sort photos, videos, and documents with left-to-delete and right-to-keep swipes, supported by undo and review filters.",
            introducedVersion = "1.0.0",
            latestVersion = "1.2.0"
        ),
        SyldeFeatureEntry(
            id = "device_monitor",
            name = "Device Monitor",
            category = "Device Monitoring",
            icon = Icons.Outlined.Memory,
            shortDescription = "Live RAM, CPU & app memory telemetry.",
            detailedDescription = "Inspect live system resource utilization, memory consumption breakdown for SLYDE, and device refresh rate capabilities.",
            introducedVersion = "1.1.0",
            latestVersion = "1.2.0"
        ),
        SyldeFeatureEntry(
            id = "apk_editor",
            name = "APK Editor Workspace",
            category = "APK & XAPK Tools",
            icon = Icons.Outlined.DeveloperMode,
            shortDescription = "Inspect, modify, rebuild & sign Android APKs.",
            detailedDescription = "Dedicated workspace featuring project management, installed app preparation, split XAPK bundle support, DEX/Manifest inspection, and local JAR signing.",
            introducedVersion = "1.2.0",
            latestVersion = "1.2.0",
            isNew = true
        ),
        SyldeFeatureEntry(
            id = "archive_manager",
            name = "Archive Manager",
            category = "Archive Manager",
            icon = Icons.Outlined.FolderZip,
            shortDescription = "ZIP, TAR, GZ & RAR archive explorer.",
            detailedDescription = "Browse compressed archives, preview internal entry files, extract selective contents, and manage compressed files offline.",
            introducedVersion = "1.0.0",
            latestVersion = "1.1.0"
        ),
        SyldeFeatureEntry(
            id = "file_converter",
            name = "File Converter",
            category = "File Conversion",
            icon = Icons.Outlined.Refresh,
            shortDescription = "Offline image, audio & document transcoding.",
            detailedDescription = "Transcode media and documents locally without uploading data to external servers.",
            introducedVersion = "1.1.0",
            latestVersion = "1.2.0"
        ),
        SyldeFeatureEntry(
            id = "advanced_search",
            name = "Advanced Search",
            category = "Search & Analysis",
            icon = Icons.Outlined.Search,
            shortDescription = "Multi-criteria file search and analytics.",
            detailedDescription = "Filter files by category, size range, date modified, and name with instant indexing.",
            introducedVersion = "1.0.0",
            latestVersion = "1.1.0"
        ),
        SyldeFeatureEntry(
            id = "automation_center",
            name = "Automation Center",
            category = "Automation",
            icon = Icons.Outlined.Tune,
            shortDescription = "Local rules for automated file management.",
            detailedDescription = "Set up automated cleanup and organization rules that run locally on your device.",
            introducedVersion = "1.1.0",
            latestVersion = "1.2.0"
        ),
        SyldeFeatureEntry(
            id = "app_manager",
            name = "App Manager",
            category = "App Management",
            icon = Icons.Outlined.Apps,
            shortDescription = "Inspect installed user & system apps.",
            detailedDescription = "View app details, launch installed packages, export APK files, and jump directly into the APK Editor workspace.",
            introducedVersion = "1.1.0",
            latestVersion = "1.2.0"
        ),
        SyldeFeatureEntry(
            id = "theme_engine",
            name = "Themes & Liquid Glass",
            category = "Performance & System",
            icon = Icons.Outlined.Palette,
            shortDescription = "Material 3 themes and liquid glass refraction.",
            detailedDescription = "Customizable dark/light themes, accent color presets, glass intensity levels, and interactive liquid magnification effects.",
            introducedVersion = "1.0.0",
            latestVersion = "1.2.0"
        )
    )
}
