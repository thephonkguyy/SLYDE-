package com.example.data.storage

import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.notifications.SlydeNotificationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.roundToLong

sealed interface TransferDestination {
    val label: String

    data class LocalDirectory(
        val path: String,
        override val label: String
    ) : TransferDestination

    data class SafDirectory(
        val treeUri: Uri,
        override val label: String
    ) : TransferDestination
}

data class TransferRequest(
    val items: List<FileItem>,
    val destination: TransferDestination,
    val move: Boolean,
    val sourceLabel: String = "Current folder"
)

enum class TransferStatus {
    IDLE,
    PREPARING,
    TRANSFERRING,
    COMPLETED,
    CANCELLED,
    FAILED
}

data class TransferProgressState(
    val status: TransferStatus = TransferStatus.IDLE,
    val isMove: Boolean = false,
    val sourceLabel: String = "",
    val destinationLabel: String = "",
    val currentFileName: String = "",
    val currentFileIndex: Int = 0,
    val totalFileCount: Int = 0,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSecond: Long = 0L,
    val etaSeconds: Long = -1L,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val errorMessage: String? = null,
    val canRetry: Boolean = false,
    val lastRequest: TransferRequest? = null
) {
    val isActive: Boolean
        get() = status == TransferStatus.PREPARING || status == TransferStatus.TRANSFERRING
    val progressFraction: Float
        get() = if (totalBytes > 0L) {
            (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else if (totalFileCount > 0) {
            (currentFileIndex.toFloat() / totalFileCount.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

object TransferMath {
    const val STREAM_BUFFER_BYTES = 128 * 1024 // 128 KB streaming buffer

    fun computeTransferSpeedEma(previousEmaBps: Double, sampleBytes: Long, elapsedMs: Long): Double {
        if (elapsedMs <= 0L || sampleBytes <= 0L) return previousEmaBps.coerceAtLeast(0.0)
        val instant = (sampleBytes.toDouble() * 1000.0) / elapsedMs.toDouble()
        return if (previousEmaBps <= 0.0) instant else previousEmaBps * 0.7 + instant * 0.3
    }

    fun estimateEtaSeconds(remainingBytes: Long, speedBytesPerSecond: Long): Long {
        if (remainingBytes <= 0L) return 0L
        if (speedBytesPerSecond <= 0L) return -1L
        return (remainingBytes.toDouble() / speedBytesPerSecond.toDouble()).roundToLong().coerceAtLeast(1L)
    }

    fun resolveUniqueName(existingNames: Set<String>, desiredName: String): String {
        if (desiredName !in existingNames) return desiredName
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = "$base ($index)$ext"
            if (candidate !in existingNames) return candidate
            index++
        }
    }

    fun isDescendantPath(sourcePath: String, targetDirPath: String): Boolean {
        val normSrc = runCatching { File(sourcePath).canonicalPath }.getOrElse { sourcePath.trimEnd('/') }
        val normTarget = runCatching { File(targetDirPath).canonicalPath }.getOrElse { targetDirPath.trimEnd('/') }
        return normTarget == normSrc || normTarget.startsWith("$normSrc/")
    }
}

class FileTransferManager(
    context: Context,
    private val notificationManager: SlydeNotificationManager? = null
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(TransferProgressState())
    val state: StateFlow<TransferProgressState> = _state.asStateFlow()

    fun startTransfer(
        request: TransferRequest,
        knownFreeSpaceBytes: Long? = null,
        onFinished: (TransferProgressState) -> Unit = {}
    ) {
        if (request.items.isEmpty()) return
        activeJob?.cancel()
        activeJob = scope.launch {
            val finalState = executeTransfer(request, knownFreeSpaceBytes)
            _state.value = finalState
            onFinished(finalState)
        }
    }

    fun cancelTransfer() {
        activeJob?.cancel()
    }

    fun retryLastTransfer(onFinished: (TransferProgressState) -> Unit = {}) {
        val last = _state.value.lastRequest ?: return
        startTransfer(last, knownFreeSpaceBytes = null, onFinished = onFinished)
    }

    fun dismissStatus() {
        if (!_state.value.isActive) {
            _state.value = TransferProgressState()
        }
    }

    suspend fun executeTransfer(
        request: TransferRequest,
        knownFreeSpaceBytes: Long? = null
    ): TransferProgressState {
        val verb = if (request.move) "Moving" else "Copying"
        val startState = TransferProgressState(
            status = TransferStatus.PREPARING,
            isMove = request.move,
            sourceLabel = request.sourceLabel,
            destinationLabel = request.destination.label,
            totalFileCount = request.items.size,
            lastRequest = request
        )
        _state.value = startState

        val failures = mutableListOf<String>()
        var completed = 0
        var bytesTransferred = 0L
        var emaSpeed = 0.0
        var lastEmitTime = System.currentTimeMillis()
        var lastNotifTime = 0L
        var sampleBytes = 0L
        var sampleStartTime = lastEmitTime

        try {
            // 1. Validate destination & estimate total bytes / file count
            val localDestDir = when (val d = request.destination) {
                is TransferDestination.LocalDirectory -> {
                    val dir = File(d.path)
                    if (!dir.exists() && !dir.mkdirs()) {
                        return startState.copy(
                            status = TransferStatus.FAILED,
                            errorMessage = "Could not create destination folder: ${d.label}",
                            canRetry = true
                        )
                    }
                    if (!dir.canWrite()) {
                        return startState.copy(
                            status = TransferStatus.FAILED,
                            errorMessage = "Destination folder is read-only: ${d.label}",
                            canRetry = true
                        )
                    }
                    dir
                }
                is TransferDestination.SafDirectory -> null
            }

            val safDestDir = when (val d = request.destination) {
                is TransferDestination.SafDirectory -> {
                    DocumentFile.fromTreeUri(appContext, d.treeUri)?.takeIf { it.exists() && it.isDirectory }
                        ?: return startState.copy(
                            status = TransferStatus.FAILED,
                            errorMessage = "USB / destination folder is disconnected or unavailable.",
                            canRetry = true
                        )
                }
                is TransferDestination.LocalDirectory -> null
            }

            if (safDestDir != null && !safDestDir.canWrite()) {
                return startState.copy(
                    status = TransferStatus.FAILED,
                    errorMessage = "Destination drive is read-only or write permission was not granted.",
                    canRetry = true
                )
            }

            // Compute total bytes & file count without loading file contents
            val plan = buildTransferPlan(request.items)
            val totalBytes = plan.totalBytes
            val totalFiles = plan.fileCount.coerceAtLeast(request.items.size)

            // Free space guard (for local destinations or known USB volume free space)
            val availableBytes = when {
                localDestDir != null -> {
                    runCatching { StatFs(localDestDir.absolutePath).availableBytes }.getOrNull()
                        ?.takeIf { it > 0L }
                        ?: runCatching { localDestDir.usableSpace }.getOrNull()?.takeIf { it > 0L }
                }
                else -> knownFreeSpaceBytes?.takeIf { it > 0L }
            }
            if (!request.move && availableBytes != null && totalBytes > 0L && totalBytes > availableBytes) {
                val need = FileFormatUtils.formatBytes(totalBytes)
                val avail = FileFormatUtils.formatBytes(availableBytes)
                return startState.copy(
                    status = TransferStatus.FAILED,
                    errorMessage = "Not enough space on ${request.destination.label} (need $need, available $avail).",
                    canRetry = false
                )
            }

            val buffer = ByteArray(TransferMath.STREAM_BUFFER_BYTES)
            var currentIndex = 0

            val emitProgress: suspend (String, Boolean) -> Unit = { fileName, force ->
                val now = System.currentTimeMillis()
                val elapsed = now - sampleStartTime
                if (elapsed >= 250L || force) {
                    emaSpeed = TransferMath.computeTransferSpeedEma(emaSpeed, sampleBytes, elapsed)
                    sampleBytes = 0L
                    sampleStartTime = now
                }
                if (force || now - lastEmitTime >= 100L) {
                    lastEmitTime = now
                    val speedLong = emaSpeed.roundToLong()
                    val eta = TransferMath.estimateEtaSeconds((totalBytes - bytesTransferred).coerceAtLeast(0L), speedLong)
                    _state.value = _state.value.copy(
                        status = TransferStatus.TRANSFERRING,
                        currentFileName = fileName,
                        currentFileIndex = currentIndex.coerceAtMost(totalFiles),
                        totalFileCount = totalFiles,
                        bytesTransferred = bytesTransferred,
                        totalBytes = totalBytes,
                        speedBytesPerSecond = speedLong,
                        etaSeconds = eta,
                        completedCount = completed,
                        failedCount = failures.size
                    )
                }
                if (force || now - lastNotifTime >= 450L) {
                    lastNotifTime = now
                    val pct = if (totalBytes > 0L) ((bytesTransferred * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                    val msg = "$fileName • ${FileFormatUtils.formatBytes(bytesTransferred)} / ${FileFormatUtils.formatBytes(totalBytes)}"
                    notificationManager?.notifyFileOperationProgress(
                        title = "$verb to ${request.destination.label}",
                        message = msg,
                        current = pct,
                        max = 100
                    )
                }
            }

            // Helper: stream copy one input -> output with cancellation + progress
            suspend fun streamCopy(
                fileName: String,
                inputProvider: () -> InputStream?,
                outputProvider: () -> OutputStream?,
                cleanupOnFailure: () -> Unit
            ) {
                var success = false
                try {
                    val input = inputProvider() ?: throw IOException("Could not open source file: $fileName")
                    input.use { ins ->
                        val output = outputProvider() ?: throw IOException("Could not create destination file: $fileName")
                        output.use { outs ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = ins.read(buffer)
                                if (read < 0) break
                                if (read == 0) continue
                                outs.write(buffer, 0, read)
                                bytesTransferred += read
                                sampleBytes += read
                                emitProgress(fileName, false)
                            }
                            outs.flush()
                        }
                    }
                    success = true
                } finally {
                    if (!success) {
                        runCatching { cleanupOnFailure() }
                    }
                }
            }

            suspend fun transferFileToLocal(
                sourceName: String,
                sourceMime: String,
                destDir: File,
                inputProvider: () -> InputStream?,
                deleteSource: () -> Boolean
            ) {
                currentIndex++
                emitProgress(sourceName, true)
                val existing = destDir.list()?.toSet().orEmpty()
                val uniqueName = TransferMath.resolveUniqueName(existing, sourceName)
                val targetFile = File(destDir, uniqueName)
                streamCopy(
                    fileName = sourceName,
                    inputProvider = inputProvider,
                    outputProvider = { targetFile.outputStream() },
                    cleanupOnFailure = { if (targetFile.exists()) targetFile.delete() }
                )
                if (request.move) {
                    if (!deleteSource()) {
                        failures.add("Copied $sourceName, but could not remove original.")
                    }
                }
                completed++
                emitProgress(sourceName, true)
            }

            suspend fun transferFileToSaf(
                sourceName: String,
                sourceMime: String,
                destDir: DocumentFile,
                inputProvider: () -> InputStream?,
                deleteSource: () -> Boolean
            ) {
                currentIndex++
                emitProgress(sourceName, true)
                val existing = destDir.listFiles().mapNotNull { it.name }.toSet()
                val uniqueName = TransferMath.resolveUniqueName(existing, sourceName)
                val safeMime = sourceMime.ifBlank { "application/octet-stream" }
                val created = destDir.createFile(safeMime, uniqueName)
                    ?: throw IOException("Could not create '$uniqueName' on ${request.destination.label}.")
                streamCopy(
                    fileName = sourceName,
                    inputProvider = inputProvider,
                    outputProvider = { appContext.contentResolver.openOutputStream(created.uri, "w") },
                    cleanupOnFailure = { created.delete() }
                )
                if (request.move) {
                    if (!deleteSource()) {
                        failures.add("Copied $sourceName, but could not remove original.")
                    }
                }
                completed++
                emitProgress(sourceName, true)
            }

            suspend fun transferLocalDirToLocal(srcDir: File, destParent: File) {
                currentCoroutineContext().ensureActive()
                if (TransferMath.isDescendantPath(srcDir.absolutePath, destParent.absolutePath)) {
                    throw IOException("Cannot $verb a folder into itself (${srcDir.name}).")
                }
                val existing = destParent.list()?.toSet().orEmpty()
                val targetDir = File(destParent, TransferMath.resolveUniqueName(existing, srcDir.name))
                if (!targetDir.mkdirs() && !targetDir.isDirectory) {
                    throw IOException("Could not create folder ${srcDir.name}.")
                }
                for (child in srcDir.listFiles().orEmpty()) {
                    currentCoroutineContext().ensureActive()
                    if (child.isDirectory) {
                        transferLocalDirToLocal(child, targetDir)
                    } else {
                        val mime = FileFormatUtils.resolveMimeType(child.name)
                        transferFileToLocal(
                            sourceName = child.name,
                            sourceMime = mime,
                            destDir = targetDir,
                            inputProvider = { child.inputStream() },
                            deleteSource = { child.delete() }
                        )
                    }
                }
                if (request.move && srcDir.listFiles().isNullOrEmpty()) {
                    srcDir.delete()
                }
            }

            suspend fun transferLocalDirToSaf(srcDir: File, destParent: DocumentFile) {
                currentCoroutineContext().ensureActive()
                val existing = destParent.listFiles().mapNotNull { it.name }.toSet()
                val targetDir = destParent.createDirectory(TransferMath.resolveUniqueName(existing, srcDir.name))
                    ?: throw IOException("Could not create folder '${srcDir.name}' on ${request.destination.label}.")
                for (child in srcDir.listFiles().orEmpty()) {
                    currentCoroutineContext().ensureActive()
                    if (child.isDirectory) {
                        transferLocalDirToSaf(child, targetDir)
                    } else {
                        val mime = FileFormatUtils.resolveMimeType(child.name)
                        transferFileToSaf(
                            sourceName = child.name,
                            sourceMime = mime,
                            destDir = targetDir,
                            inputProvider = { child.inputStream() },
                            deleteSource = { child.delete() }
                        )
                    }
                }
                if (request.move && srcDir.listFiles().isNullOrEmpty()) {
                    srcDir.delete()
                }
            }

            suspend fun transferSafDirToLocal(srcDir: DocumentFile, destParent: File) {
                currentCoroutineContext().ensureActive()
                val dirName = srcDir.name ?: "Folder"
                val existing = destParent.list()?.toSet().orEmpty()
                val targetDir = File(destParent, TransferMath.resolveUniqueName(existing, dirName))
                if (!targetDir.mkdirs() && !targetDir.isDirectory) {
                    throw IOException("Could not create folder $dirName.")
                }
                for (child in srcDir.listFiles()) {
                    currentCoroutineContext().ensureActive()
                    if (child.isDirectory) {
                        transferSafDirToLocal(child, targetDir)
                    } else {
                        val name = child.name ?: "file"
                        val mime = child.type ?: FileFormatUtils.resolveMimeType(name)
                        transferFileToLocal(
                            sourceName = name,
                            sourceMime = mime,
                            destDir = targetDir,
                            inputProvider = { appContext.contentResolver.openInputStream(child.uri) },
                            deleteSource = { child.delete() }
                        )
                    }
                }
                if (request.move && srcDir.listFiles().isEmpty()) {
                    srcDir.delete()
                }
            }

            suspend fun transferSafDirToSaf(srcDir: DocumentFile, destParent: DocumentFile) {
                currentCoroutineContext().ensureActive()
                if (srcDir.uri == destParent.uri ||
                    destParent.uri.toString().startsWith("${srcDir.uri}/")
                ) {
                    throw IOException("Cannot $verb a folder into itself (${srcDir.name ?: "Folder"}).")
                }
                val dirName = srcDir.name ?: "Folder"
                val existing = destParent.listFiles().mapNotNull { it.name }.toSet()
                val targetDir = destParent.createDirectory(TransferMath.resolveUniqueName(existing, dirName))
                    ?: throw IOException("Could not create folder '$dirName' on ${request.destination.label}.")
                for (child in srcDir.listFiles()) {
                    currentCoroutineContext().ensureActive()
                    if (child.isDirectory) {
                        transferSafDirToSaf(child, targetDir)
                    } else {
                        val name = child.name ?: "file"
                        val mime = child.type ?: FileFormatUtils.resolveMimeType(name)
                        transferFileToSaf(
                            sourceName = name,
                            sourceMime = mime,
                            destDir = targetDir,
                            inputProvider = { appContext.contentResolver.openInputStream(child.uri) },
                            deleteSource = { child.delete() }
                        )
                    }
                }
                if (request.move && srcDir.listFiles().isEmpty()) {
                    srcDir.delete()
                }
            }

            // 2. Execute each requested item
            for (item in request.items) {
                currentCoroutineContext().ensureActive()
                try {
                    val isSafSource = item.source == FileSource.SAF_DOCUMENT
                    if (item.isDirectory) {
                        if (isSafSource) {
                            val srcDoc = DocumentFile.fromSingleUri(appContext, item.uri)
                                ?.takeIf { it.isDirectory }
                                ?: DocumentFile.fromTreeUri(appContext, item.uri)
                                ?: throw IOException("Source folder '${item.name}' is unavailable.")
                            if (localDestDir != null) transferSafDirToLocal(srcDoc, localDestDir)
                            else {
                                val safeSafDest = safDestDir ?: throw IOException("Destination folder is unavailable.")
                                transferSafDirToSaf(srcDoc, safeSafDest)
                            }
                        } else {
                            val srcPath = item.path ?: throw IOException("Source path missing for '${item.name}'.")
                            val srcFile = File(srcPath)
                            if (!srcFile.exists()) throw IOException("Source folder '${item.name}' no longer exists.")
                            if (localDestDir != null) transferLocalDirToLocal(srcFile, localDestDir)
                            else {
                                val safeSafDest = safDestDir ?: throw IOException("Destination folder is unavailable.")
                                transferLocalDirToSaf(srcFile, safeSafDest)
                            }
                        }
                    } else {
                        val inputProvider: () -> InputStream? = {
                            if (isSafSource || item.path == null) {
                                appContext.contentResolver.openInputStream(item.uri)
                            } else {
                                val f = File(item.path)
                                if (f.exists() && f.canRead()) f.inputStream()
                                else appContext.contentResolver.openInputStream(item.uri)
                            }
                        }
                        val deleteSource: () -> Boolean = {
                            if (isSafSource) {
                                DocumentFile.fromSingleUri(appContext, item.uri)?.delete() == true
                            } else {
                                val f = item.path?.let(::File)
                                val deletedLocal = f?.exists() == true && f.delete()
                                if (deletedLocal) true
                                else runCatching { appContext.contentResolver.delete(item.uri, null, null) > 0 }
                                    .getOrDefault(false)
                            }
                        }
                        if (localDestDir != null) {
                            val srcFile = item.path?.let(::File)
                            if (request.move && srcFile != null && srcFile.exists() &&
                                srcFile.parentFile?.absolutePath == localDestDir.absolutePath
                            ) {
                                // Already in destination folder
                                completed++
                            } else {
                                transferFileToLocal(item.name, item.mimeType, localDestDir, inputProvider, deleteSource)
                            }
                        } else {
                            val safeSafDest = safDestDir ?: throw IOException("Destination folder is unavailable.")
                            transferFileToSaf(item.name, item.mimeType, safeSafDest, inputProvider, deleteSource)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    failures.add("${item.name}: ${e.message ?: "Transfer failed"}")
                }
            }

            val finalStatus = when {
                failures.isEmpty() -> TransferStatus.COMPLETED
                completed > 0 -> TransferStatus.COMPLETED
                else -> TransferStatus.FAILED
            }
            val doneVerb = if (request.move) "Moved" else "Copied"
            val summaryTitle = if (finalStatus == TransferStatus.FAILED) {
                "Transfer failed"
            } else {
                "$doneVerb $completed ${if (completed == 1) "item" else "items"}"
            }
            val summaryMsg = when {
                failures.isEmpty() -> "Saved to ${request.destination.label} (${FileFormatUtils.formatBytes(bytesTransferred)})."
                else -> failures.first()
            }
            notificationManager?.notifyFileOperationComplete(
                title = summaryTitle,
                message = summaryMsg,
                failed = finalStatus == TransferStatus.FAILED
            )
            return TransferProgressState(
                status = finalStatus,
                isMove = request.move,
                sourceLabel = request.sourceLabel,
                destinationLabel = request.destination.label,
                currentFileIndex = completed,
                totalFileCount = totalFiles,
                bytesTransferred = bytesTransferred,
                totalBytes = totalBytes.coerceAtLeast(bytesTransferred),
                speedBytesPerSecond = emaSpeed.roundToLong(),
                etaSeconds = 0L,
                completedCount = completed,
                failedCount = failures.size,
                errorMessage = failures.firstOrNull(),
                canRetry = failures.isNotEmpty(),
                lastRequest = request
            )
        } catch (_: CancellationException) {
            notificationManager?.notifyFileOperationComplete(
                title = "Transfer cancelled",
                message = "$completed ${if (completed == 1) "item" else "items"} completed before cancelling.",
                failed = false
            )
            return TransferProgressState(
                status = TransferStatus.CANCELLED,
                isMove = request.move,
                sourceLabel = request.sourceLabel,
                destinationLabel = request.destination.label,
                currentFileIndex = completed,
                totalFileCount = request.items.size,
                bytesTransferred = bytesTransferred,
                totalBytes = _state.value.totalBytes,
                completedCount = completed,
                failedCount = failures.size,
                errorMessage = "Transfer cancelled by user.",
                canRetry = true,
                lastRequest = request
            )
        }
    }

    private data class TransferPlan(val fileCount: Int, val totalBytes: Long)

    private fun buildTransferPlan(items: List<FileItem>): TransferPlan {
        var count = 0
        var bytes = 0L
        for (item in items) {
            if (!item.isDirectory) {
                count++
                bytes += item.sizeBytes.coerceAtLeast(0L)
            } else if (item.source == FileSource.SAF_DOCUMENT) {
                val doc = DocumentFile.fromSingleUri(appContext, item.uri)?.takeIf { it.isDirectory }
                    ?: DocumentFile.fromTreeUri(appContext, item.uri)
                if (doc != null) {
                    val sub = countDocumentTree(doc)
                    count += sub.fileCount
                    bytes += sub.totalBytes
                }
            } else if (item.path != null) {
                val sub = countLocalTree(File(item.path))
                count += sub.fileCount
                bytes += sub.totalBytes
            }
        }
        return TransferPlan(count, bytes)
    }

    private fun countLocalTree(dir: File): TransferPlan {
        var count = 0
        var bytes = 0L
        val children = dir.listFiles() ?: return TransferPlan(0, 0L)
        for (child in children) {
            if (child.isDirectory) {
                val sub = countLocalTree(child)
                count += sub.fileCount
                bytes += sub.totalBytes
            } else {
                count++
                bytes += child.length().coerceAtLeast(0L)
            }
        }
        return TransferPlan(count, bytes)
    }

    private fun countDocumentTree(dir: DocumentFile): TransferPlan {
        var count = 0
        var bytes = 0L
        val children = runCatching { dir.listFiles() }.getOrElse { return TransferPlan(0, 0L) }
        for (child in children) {
            if (child.isDirectory) {
                val sub = countDocumentTree(child)
                count += sub.fileCount
                bytes += sub.totalBytes
            } else {
                count++
                bytes += child.length().coerceAtLeast(0L)
            }
        }
        return TransferPlan(count, bytes)
    }
}
