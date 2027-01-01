package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector

enum class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    IMAGES("images", "Gallery", Icons.Rounded.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    VIDEOS("videos", "Player", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary),
    FILES("files", "Explorer", Icons.Rounded.Folder, Icons.Outlined.Folder),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

object Routes {
    const val HOME = "home"
    const val CLEAN = "clean"
    const val GALLERY = "gallery"
    const val IMAGES = "images"
    const val VIDEOS = "videos"
    const val FILES = "files"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val CLEANUP = "cleanup"
    const val TRASH = "trash"
    const val SWIPE_CLEANER = "swipe_cleaner"
    const val ANALYTICS = "analytics"
    const val BIN = "bin"
    const val VAULT = "vault"
    const val VAULT_SETTINGS = "vault_settings"
    const val NOTIFICATION_CENTER = "notification_center"
    const val NOTIFICATION_HISTORY = "notification_history"
    const val DEVICE_MONITOR = "device_monitor"
    const val APP_MANAGER = "app_manager"
    const val CLIPBOARD_MANAGER = "clipboard_manager"
    const val FILE_CONVERTER = "file_converter"
    const val AUTOMATION_CENTER = "automation_center"
    const val ABOUT = "about"
    const val APP_UPDATES = "app_updates"
    const val APK_EDITOR = "apk_editor"
}
