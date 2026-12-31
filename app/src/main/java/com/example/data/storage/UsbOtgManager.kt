package com.example.data.storage

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class UsbStorageState {
    DISCONNECTED,
    DETECTED_NEEDS_PERMISSION,
    PERMISSION_DENIED,
    MOUNTED_NEEDS_FOLDER_ACCESS,
    CONNECTED,
    UNSUPPORTED_FILESYSTEM,
    ERROR
}

data class UsbOtgDevice(
    val id: String,
    val displayName: String,
    val manufacturer: String? = null,
    val productName: String? = null,
    val vendorId: Int = 0,
    val productId: Int = 0,
    val filesystemLabel: String? = null,
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val state: UsbStorageState = UsbStorageState.DISCONNECTED,
    val safTreeUri: Uri? = null,
    val mountPath: String? = null,
    val statusMessage: String? = null,
    val isMassStorage: Boolean = true,
    val volumeUuid: String? = null,
    val usbDeviceName: String? = null
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val canOpen: Boolean get() = state == UsbStorageState.CONNECTED && safTreeUri != null
    val needsUsbPermission: Boolean get() = state == UsbStorageState.DETECTED_NEEDS_PERMISSION || state == UsbStorageState.PERMISSION_DENIED
    val needsFolderAccess: Boolean get() = state == UsbStorageState.MOUNTED_NEEDS_FOLDER_ACCESS
}

class UsbOtgManager(context: Context) {

    private val appContext = context.applicationContext
    private val usbManager: UsbManager? = runCatching {
        appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
    }.getOrNull()
    private val storageManager: StorageManager? = runCatching {
        appContext.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
    }.getOrNull()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _devices = MutableStateFlow<List<UsbOtgDevice>>(emptyList())
    val devices: StateFlow<List<UsbOtgDevice>> = _devices.asStateFlow()

    private val _disconnectedEvents = MutableStateFlow<String?>(null)
    val lastDisconnectMessage: StateFlow<String?> = _disconnectedEvents.asStateFlow()

    private val deniedUsbDeviceNames = mutableSetOf<String>()
    private var pendingFolderAccessDeviceId: String? = null
    private var receiversRegistered = false

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_USB_PERMISSION) return
            val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            if (device != null) {
                synchronized(deniedUsbDeviceNames) {
                    if (granted) {
                        deniedUsbDeviceNames.remove(device.deviceName)
                    } else {
                        deniedUsbDeviceNames.add(device.deviceName)
                    }
                }
            }
            refresh()
        }
    }

    private val usbHardwareReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    _disconnectedEvents.value = null
                    refresh()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    if (device != null) {
                        synchronized(deniedUsbDeviceNames) {
                            deniedUsbDeviceNames.remove(device.deviceName)
                        }
                    }
                    _disconnectedEvents.value = "USB drive disconnected."
                    refresh()
                }
            }
        }
    }

    private val mediaStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_MEDIA_UNMOUNTED,
                Intent.ACTION_MEDIA_REMOVED,
                Intent.ACTION_MEDIA_BAD_REMOVAL,
                Intent.ACTION_MEDIA_EJECT -> {
                    _disconnectedEvents.value = "External storage disconnected."
                }
                Intent.ACTION_MEDIA_MOUNTED -> {
                    _disconnectedEvents.value = null
                }
            }
            refresh()
        }
    }

    private var usbPermissionReceiverRegistered = false
    private var usbHardwareReceiverRegistered = false
    private var mediaStateReceiverRegistered = false

    fun start() {
        if (!usbPermissionReceiverRegistered) {
            runCatching {
                val permissionFilter = IntentFilter(ACTION_USB_PERMISSION)
                ContextCompat.registerReceiver(
                    appContext,
                    usbPermissionReceiver,
                    permissionFilter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                usbPermissionReceiverRegistered = true
            }.onFailure { err ->
                android.util.Log.w("UsbOtgManager", "Failed to register USB permission receiver", err)
            }
        }
        if (!usbHardwareReceiverRegistered) {
            runCatching {
                val usbFilter = IntentFilter().apply {
                    addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                    addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
                }
                ContextCompat.registerReceiver(
                    appContext,
                    usbHardwareReceiver,
                    usbFilter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                usbHardwareReceiverRegistered = true
            }.onFailure { err ->
                android.util.Log.w("UsbOtgManager", "Failed to register USB hardware receiver", err)
            }
        }
        if (!mediaStateReceiverRegistered) {
            runCatching {
                val mediaFilter = IntentFilter().apply {
                    addAction(Intent.ACTION_MEDIA_MOUNTED)
                    addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                    addAction(Intent.ACTION_MEDIA_REMOVED)
                    addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
                    addAction(Intent.ACTION_MEDIA_EJECT)
                    addDataScheme("file")
                }
                ContextCompat.registerReceiver(
                    appContext,
                    mediaStateReceiver,
                    mediaFilter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                mediaStateReceiverRegistered = true
            }.onFailure { err ->
                android.util.Log.w("UsbOtgManager", "Failed to register media state receiver", err)
            }
        }
        receiversRegistered = usbPermissionReceiverRegistered || usbHardwareReceiverRegistered || mediaStateReceiverRegistered
        refresh()
    }

    fun stop() {
        if (usbPermissionReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(usbPermissionReceiver) }
            usbPermissionReceiverRegistered = false
        }
        if (usbHardwareReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(usbHardwareReceiver) }
            usbHardwareReceiverRegistered = false
        }
        if (mediaStateReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(mediaStateReceiver) }
            mediaStateReceiverRegistered = false
        }
        receiversRegistered = false
        scope.cancel()
    }

    fun clearDisconnectMessage() {
        _disconnectedEvents.value = null
    }

    fun refresh() {
        scope.launch {
            _devices.value = scanDevices()
        }
    }

    suspend fun refreshNow(): List<UsbOtgDevice> = withContext(Dispatchers.IO) {
        val result = scanDevices()
        _devices.value = result
        result
    }

    fun requestUsbHostPermission(deviceId: String): Boolean {
        val manager = usbManager ?: return false
        val target = _devices.value.firstOrNull { it.id == deviceId } ?: return false
        val usbName = target.usbDeviceName ?: return false
        val usbDevice = manager.deviceList[usbName] ?: return false
        if (manager.hasPermission(usbDevice)) {
            refresh()
            return true
        }
        return runCatching {
            val intent = Intent(ACTION_USB_PERMISSION).setPackage(appContext.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val pendingIntent = PendingIntent.getBroadcast(appContext, usbDevice.deviceId, intent, flags)
            manager.requestPermission(usbDevice, pendingIntent)
            true
        }.getOrDefault(false)
    }

    fun createSafTreeIntentForVolume(device: UsbOtgDevice?): Intent {
        pendingFolderAccessDeviceId = device?.id
        if (device != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val matchedVolume = findMatchingVolume(device)
            if (matchedVolume != null) {
                val volumeIntent = runCatching {
                    matchedVolume.createOpenDocumentTreeIntent()
                }.getOrNull()
                if (volumeIntent != null) {
                    return volumeIntent.apply {
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                        )
                    }
                }
            }
        }
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
        }
    }

    suspend fun onSafTreeGrantedForDevice(uri: Uri, targetDeviceId: String? = null): List<UsbOtgDevice> =
        withContext(Dispatchers.IO) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(uri, flags)
            }.onFailure {
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            pendingFolderAccessDeviceId = null
            val targetId = targetDeviceId
            val updated = scanDevices().map { dev ->
                if (targetId != null && dev.id == targetId && dev.safTreeUri == null) {
                    dev.copy(
                        safTreeUri = uri,
                        state = UsbStorageState.CONNECTED,
                        statusMessage = "Ready to browse and transfer files."
                    )
                } else {
                    dev
                }
            }
            _devices.value = updated
            updated
        }

    fun isUriConnected(uri: Uri): Boolean {
        val current = _devices.value
        val uriStr = uri.toString()
        val matchedDevice = current.firstOrNull { dev ->
            val tree = dev.safTreeUri?.toString()
            tree != null && (uriStr == tree || uriStr.startsWith(tree) ||
                (dev.volumeUuid != null && isExternalStorageTreeUriForUuid(uriStr, dev.volumeUuid)))
        }
        if (matchedDevice != null) return matchedDevice.canOpen
        return runCatching {
            DocumentFile.fromTreeUri(appContext, uri)?.exists() == true
        }.getOrDefault(false)
    }

    suspend fun calculateFolderSize(item: FileItem): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            if (!item.isDirectory) return@runCatching item.sizeBytes.coerceAtLeast(0L)
            if (item.source == FileSource.SAF_DOCUMENT) {
                val rootDoc = DocumentFile.fromSingleUri(appContext, item.uri)
                    ?.takeIf { it.isDirectory }
                    ?: DocumentFile.fromTreeUri(appContext, item.uri)
                    ?: error("Folder is no longer accessible.")
                sumDocumentFileBytes(rootDoc)
            } else {
                val path = item.path ?: error("Folder path unavailable.")
                val root = File(path)
                if (!root.exists()) error("Folder no longer exists.")
                sumLocalFileBytes(root, mutableSetOf())
            }
        }
    }

    private suspend fun sumLocalFileBytes(dir: File, visited: MutableSet<String>): Long {
        currentCoroutineContext().ensureActive()
        val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
        if (!visited.add(canonical)) return 0L
        var total = 0L
        val children = dir.listFiles() ?: return 0L
        for (child in children) {
            currentCoroutineContext().ensureActive()
            if (child.isDirectory) {
                total += sumLocalFileBytes(child, visited)
            } else {
                total += child.length().coerceAtLeast(0L)
            }
        }
        return total
    }

    private suspend fun sumDocumentFileBytes(dir: DocumentFile): Long {
        currentCoroutineContext().ensureActive()
        var total = 0L
        val children = runCatching { dir.listFiles() }.getOrElse { return 0L }
        for (child in children) {
            currentCoroutineContext().ensureActive()
            if (child.isDirectory) {
                total += sumDocumentFileBytes(child)
            } else {
                total += child.length().coerceAtLeast(0L)
            }
        }
        return total
    }

    private fun scanDevices(): List<UsbOtgDevice> {
        val result = mutableListOf<UsbOtgDevice>()
        val persistedUris = runCatching {
            appContext.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }
        }.getOrDefault(emptyList())
        val matchedPersisted = mutableSetOf<String>()

        // 1. Inspect mounted / removable StorageVolumes (flash drives, OTG readers, SD cards)
        val volumes = runCatching { storageManager?.storageVolumes.orEmpty() }.getOrDefault(emptyList())
        val removableVolumes = volumes.filter { it.isRemovable && !it.isPrimary }
        var hasMountedRemovableVolume = false

        for (volume in removableVolumes) {
            val uuid = volume.uuid
            val volumeState = volume.state
            val mountDir: File? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                volume.directory
            } else {
                uuid?.let { File("/storage/$it") }?.takeIf { it.exists() }
            }
            val (totalBytes, freeBytes) = readVolumeStats(mountDir)
            val matchedTreeUri = if (!uuid.isNullOrBlank()) {
                persistedUris.firstOrNull { isExternalStorageTreeUriForUuid(it.toString(), uuid) }
            } else {
                null
            }
            if (matchedTreeUri != null) {
                matchedPersisted.add(matchedTreeUri.toString())
            }
            val displayName = formatUsbDisplayName(
                description = runCatching { volume.getDescription(appContext) }.getOrNull(),
                productName = null,
                manufacturer = null,
                uuid = uuid
            )
            val isMounted = volumeState == Environment.MEDIA_MOUNTED ||
                volumeState == Environment.MEDIA_MOUNTED_READ_ONLY
            if (isMounted) hasMountedRemovableVolume = true

            val (mappedState, message) = when {
                isMounted && matchedTreeUri != null -> {
                    val reachable = runCatching {
                        DocumentFile.fromTreeUri(appContext, matchedTreeUri)?.exists() == true
                    }.getOrDefault(false)
                    if (reachable) {
                        UsbStorageState.CONNECTED to if (volumeState == Environment.MEDIA_MOUNTED_READ_ONLY) {
                            "Mounted read-only. You can browse and copy files off this drive."
                        } else {
                            "Ready to browse, copy, and move files."
                        }
                    } else {
                        UsbStorageState.MOUNTED_NEEDS_FOLDER_ACCESS to "Grant folder access to reconnect this drive."
                    }
                }
                isMounted -> {
                    UsbStorageState.MOUNTED_NEEDS_FOLDER_ACCESS to "Tap to grant folder access and browse this drive."
                }
                else -> mapVolumeStateToMessage(volumeState)
            }

            val id = "vol:${uuid ?: displayName}"
            result.add(
                UsbOtgDevice(
                    id = id,
                    displayName = displayName,
                    filesystemLabel = runCatching { volume.getDescription(appContext) }.getOrNull(),
                    totalBytes = totalBytes,
                    freeBytes = freeBytes,
                    state = mappedState,
                    safTreeUri = matchedTreeUri?.takeIf { mappedState == UsbStorageState.CONNECTED },
                    mountPath = mountDir?.absolutePath,
                    statusMessage = message,
                    isMassStorage = true,
                    volumeUuid = uuid
                )
            )
        }

        // 2. Surface any remaining persisted removable SAF tree URIs that are currently reachable
        //    (covers OEM devices that hide StorageVolume UUIDs).
        for (uri in persistedUris) {
            if (uri.toString() in matchedPersisted) continue
            if (uri.authority != "com.android.externalstorage.documents") continue
            val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: continue
            if (docId.startsWith("primary:", ignoreCase = true)) continue
            val rootDoc = runCatching { DocumentFile.fromTreeUri(appContext, uri) }.getOrNull()
            if (rootDoc != null && runCatching { rootDoc.exists() }.getOrDefault(false)) {
                val volUuid = docId.substringBefore(':').takeIf { it.isNotBlank() }
                val label = rootDoc.name?.takeIf { it.isNotBlank() } ?: volUuid ?: "USB Storage"
                val (totalBytes, freeBytes) = volUuid?.let { readVolumeStats(File("/storage/$it")) } ?: (0L to 0L)
                result.add(
                    UsbOtgDevice(
                        id = "saf:$docId",
                        displayName = formatUsbDisplayName(label, null, null, volUuid),
                        filesystemLabel = volUuid,
                        totalBytes = totalBytes,
                        freeBytes = freeBytes,
                        state = UsbStorageState.CONNECTED,
                        safTreeUri = uri,
                        mountPath = volUuid?.let { "/storage/$it" }?.takeIf { File(it).exists() },
                        statusMessage = "Connected via Android Storage Access.",
                        isMassStorage = true,
                        volumeUuid = volUuid
                    )
                )
            }
        }

        // 3. Inspect USB Host devices for attached mass-storage drives not yet mounted by the OS
        val usbDevices = runCatching { usbManager?.deviceList?.values.orEmpty() }.getOrDefault(emptyList())
        for (usb in usbDevices) {
            if (!isMassStorageDevice(usb)) continue
            val hasPerm = runCatching { usbManager?.hasPermission(usb) == true }.getOrDefault(false)
            val wasDenied = synchronized(deniedUsbDeviceNames) { usb.deviceName in deniedUsbDeviceNames }
            val displayName = formatUsbDisplayName(
                description = null,
                productName = runCatching { usb.productName }.getOrNull(),
                manufacturer = runCatching { usb.manufacturerName }.getOrNull(),
                uuid = null
            )
            val state: UsbStorageState
            val message: String
            when {
                hasMountedRemovableVolume -> {
                    // Already surfaced through StorageVolume above; skip duplicate entry.
                    continue
                }
                !hasPerm && wasDenied -> {
                    state = UsbStorageState.PERMISSION_DENIED
                    message = "USB permission was denied. Tap Grant Permission to try again."
                }
                !hasPerm -> {
                    state = UsbStorageState.DETECTED_NEEDS_PERMISSION
                    message = "USB storage detected. Grant USB permission to inspect this drive."
                }
                else -> {
                    state = UsbStorageState.UNSUPPORTED_FILESYSTEM
                    message = "Drive detected, but Android has not mounted it (unsupported filesystem or power limit). FAT32 and exFAT are recommended."
                }
            }
            result.add(
                UsbOtgDevice(
                    id = "usb:${usb.vendorId}:${usb.productId}:${usb.deviceName}",
                    displayName = displayName,
                    manufacturer = runCatching { usb.manufacturerName }.getOrNull(),
                    productName = runCatching { usb.productName }.getOrNull(),
                    vendorId = usb.vendorId,
                    productId = usb.productId,
                    state = state,
                    statusMessage = message,
                    isMassStorage = true,
                    usbDeviceName = usb.deviceName
                )
            )
        }

        return result
    }

    private fun findMatchingVolume(device: UsbOtgDevice): StorageVolume? {
        val volumes = runCatching { storageManager?.storageVolumes.orEmpty() }.getOrDefault(emptyList())
        if (!device.volumeUuid.isNullOrBlank()) {
            volumes.firstOrNull { it.uuid.equals(device.volumeUuid, ignoreCase = true) }?.let { return it }
        }
        return volumes.firstOrNull { it.isRemovable && !it.isPrimary }
    }

    private fun readVolumeStats(dir: File?): Pair<Long, Long> {
        if (dir == null || !dir.exists()) return 0L to 0L
        return runCatching {
            val stat = StatFs(dir.absolutePath)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
    }

    private fun isMassStorageDevice(device: UsbDevice): Boolean {
        if (device.deviceClass == UsbConstants.USB_CLASS_MASS_STORAGE) return true
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE) {
                return true
            }
        }
        return false
    }

    companion object {
        const val ACTION_USB_PERMISSION = "com.example.action.USB_OTG_PERMISSION"

        fun isExternalStorageTreeUriForUuid(treeUriString: String, uuid: String): Boolean {
            if (uuid.isBlank()) return false
            val decoded = runCatching { Uri.decode(treeUriString) }.getOrDefault(treeUriString)
            return decoded.contains("com.android.externalstorage.documents", ignoreCase = true) &&
                decoded.contains("/tree/${uuid}:", ignoreCase = true) ||
                (decoded.contains("com.android.externalstorage.documents", ignoreCase = true) &&
                    decoded.endsWith("/tree/${uuid}", ignoreCase = true))
        }

        fun formatUsbDisplayName(
            description: String?,
            productName: String?,
            manufacturer: String?,
            uuid: String?
        ): String {
            val cleanedDesc = description?.trim().orEmpty()
            if (cleanedDesc.isNotEmpty()) return cleanedDesc
            val combined = listOfNotNull(
                manufacturer?.trim()?.takeIf { it.isNotEmpty() },
                productName?.trim()?.takeIf { it.isNotEmpty() }
            ).joinToString(" ")
            if (combined.isNotEmpty()) return combined
            if (!uuid.isNullOrBlank()) return "USB Drive (${uuid.uppercase(Locale.ROOT)})"
            return "USB Storage"
        }

        fun mapVolumeStateToMessage(volumeState: String): Pair<UsbStorageState, String> = when (volumeState) {
            "unsupported" -> UsbStorageState.UNSUPPORTED_FILESYSTEM to
                "Unsupported filesystem detected. Format the drive as FAT32 or exFAT for Android support."
            Environment.MEDIA_UNMOUNTABLE -> UsbStorageState.UNSUPPORTED_FILESYSTEM to
                "Drive could not be mounted. It may be corrupted or use an unsupported filesystem."
            Environment.MEDIA_CHECKING -> UsbStorageState.DETECTED_NEEDS_PERMISSION to
                "Checking USB drive…"
            Environment.MEDIA_EJECTING -> UsbStorageState.DISCONNECTED to
                "Safely ejecting USB drive…"
            Environment.MEDIA_BAD_REMOVAL,
            Environment.MEDIA_REMOVED,
            Environment.MEDIA_UNMOUNTED -> UsbStorageState.DISCONNECTED to
                "USB drive disconnected."
            else -> UsbStorageState.ERROR to "Drive state: $volumeState"
        }
    }
}
