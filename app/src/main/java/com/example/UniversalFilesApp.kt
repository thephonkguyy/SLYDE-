package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Build
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.AppRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class UniversalFilesApp : Application(), ImageLoaderFactory {

    private val appIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var createdImageLoader: ImageLoader? = null

    val fileSystem: com.example.data.storage.FileSystemRepository by lazy {
        com.example.data.storage.FileSystemRepository(this)
    }
    val preferences: com.example.data.local.PreferencesManager by lazy {
        com.example.data.local.PreferencesManager(this)
    }
    val vaultRepository: com.example.vault.VaultRepository by lazy {
        com.example.vault.VaultRepository(this, fileSystem)
    }
    val repository: AppRepository by lazy {
        AppRepository(this, fileSystem, preferences, vaultRepository)
    }
    val notificationPreferences: com.example.notifications.NotificationPreferencesStore by lazy {
        com.example.notifications.NotificationPreferencesStore(this)
    }
    val notificationManager: com.example.notifications.SlydeNotificationManager by lazy {
        com.example.notifications.SlydeNotificationManager(this, notificationPreferences, repository)
    }

    override fun onCreate() {
        super.onCreate()
        // Move non-critical startup disk cleanup and WorkManager sync off the main thread
        // to keep cold launch responsive without reducing rendering quality.
        appIoScope.launch {
            runCatching {
                cacheDir.resolve("sylde_vault_tmp").takeIf { it.exists() }?.deleteRecursively()
            }.onFailure { err ->
                Log.w("UniversalFilesApp", "Startup vault temp cleanup failed", err)
            }
            runCatching {
                notificationManager.createChannels()
                com.example.notifications.NotificationScheduler.syncSchedule(this@UniversalFilesApp, enabled = true)
            }.onFailure { err ->
                Log.w("UniversalFilesApp", "Startup notification setup failed", err)
            }
            runCatching {
                com.example.data.installer.AppUpdateScheduler.syncSchedule(this@UniversalFilesApp, enabled = true)
            }.onFailure { err ->
                Log.w("UniversalFilesApp", "Startup update scheduler setup failed", err)
            }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(SvgDecoder.Factory())
                add(VideoFrameDecoder.Factory())
            }
            // Full 32-bit ARGB_8888 color fidelity on all devices (no RGB_565 banding downgrade)
            .allowRgb565(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("media_thumbs"))
                    .maxSizePercent(0.03)
                    .build()
            }
            .crossfade(160)
            .respectCacheHeaders(false)
            .build()
            .also { createdImageLoader = it }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val loader = createdImageLoader ?: return
        runCatching {
            val memCache = loader.memoryCache ?: return@runCatching
            when {
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                    level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> memCache.clear()
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                    level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ->
                    memCache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_MODERATE)
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching {
            createdImageLoader?.memoryCache?.clear()
        }
    }
}
