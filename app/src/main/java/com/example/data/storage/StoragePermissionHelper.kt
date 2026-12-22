package com.example.data.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.model.StoragePermissionsState

object StoragePermissionHelper {

    fun checkPermissions(context: Context): StoragePermissionsState {
        val is13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val is11Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val hasAllFiles = if (is11Plus) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            false
        }

        if (is13Plus) {
            val images = isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)
            val videos = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
            val audio = isGranted(context, Manifest.permission.READ_MEDIA_AUDIO)
            val partial = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            } else {
                false
            }
            return StoragePermissionsState(
                hasMediaImages = images || hasAllFiles,
                hasMediaVideos = videos || hasAllFiles,
                hasMediaAudio = audio || hasAllFiles,
                hasPartialVisual = partial && !(images && videos),
                hasAllFilesAccess = hasAllFiles,
                isAndroid13OrNewer = true,
                isAndroid11OrNewer = true
            )
        } else {
            val readLegacy = isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
            return StoragePermissionsState(
                hasMediaImages = readLegacy || hasAllFiles,
                hasMediaVideos = readLegacy || hasAllFiles,
                hasMediaAudio = readLegacy || hasAllFiles,
                hasPartialVisual = false,
                hasAllFilesAccess = hasAllFiles,
                isAndroid13OrNewer = false,
                isAndroid11OrNewer = is11Plus
            )
        }
    }

    fun requiredMediaPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        }
    }

    fun buildAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            buildAppSettingsIntent(context)
        }
    }

    fun buildAppSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }

    private fun isGranted(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
