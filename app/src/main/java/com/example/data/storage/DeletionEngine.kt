package com.example.data.storage

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.data.local.TrashItemDao
import com.example.data.local.TrashItemEntity
import com.example.model.DeletionPlan
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class DeletionExecutionResult(
    val deletedCount: Int,
    val trashedCount: Int,
    val failedCount: Int,
    val recoveredBytes: Long,
    val pendingMediaStoreIntent: PendingIntent? = null,
    val pendingMediaStoreItems: List<FileItem> = emptyList(),
    val pendingMoveToTrash: Boolean = false,
    val message: String,
    val batchResult: DeletionBatchResult? = null
)

class DeletionEngine(
    private val context: Context,
    private val trashDao: TrashItemDao,
    private val fileSystemRepo: FileSystemRepository,
    val deletionManager: FileDeletionManager = FileDeletionManager(context.applicationContext)
) {
    private val appTrashDir: File by lazy {
        File(context.filesDir, "app_trash").apply { mkdirs() }
    }

    fun buildDeletionPlan(items: List<FileItem>, preferTrash: Boolean): DeletionPlan {
        val safeItems = items.filterNot { StoragePrivacyPolicy.isProtectedLocation(it) }
        val supportsRTrash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        var trashableCount = 0
        var permanentCount = 0
        for (item in safeItems) {
            val canTrash = when (item.source) {
                FileSource.MEDIA_STORE_IMAGE, FileSource.MEDIA_STORE_VIDEO, FileSource.MEDIA_STORE_AUDIO -> supportsRTrash
                FileSource.LOCAL_FILE -> !item.isDirectory
                FileSource.MEDIA_STORE_FILE -> supportsRTrash
                FileSource.SAF_DOCUMENT -> false
            }
            if (preferTrash && canTrash) trashableCount++ else permanentCount++
        }
        return DeletionPlan(
            items = safeItems,
            moveToTrash = preferTrash,
            supportsTrashForAll = trashableCount == safeItems.size && safeItems.isNotEmpty(),
            permanentCount = permanentCount,
            trashableCount = trashableCount
        )
    }

    suspend fun executeDeletion(plan: DeletionPlan): DeletionExecutionResult = withContext(Dispatchers.IO) {
        if (plan.moveToTrash) {
            var deletedCount = 0
            var trashedCount = 0
            var failedCount = 0
            var recoveredBytes = 0L
            val nonLocalItems = mutableListOf<FileItem>()

            for (item in plan.items) {
                if (StoragePrivacyPolicy.isProtectedLocation(item)) {
                    failedCount++
                    continue
                }
                if (item.source == FileSource.LOCAL_FILE && !item.isDirectory && item.path != null) {
                    val file = File(item.path)
                    if (!file.exists()) {
                        failedCount++
                        continue
                    }
                    if (moveLocalFileToAppTrash(file, item)) {
                        trashedCount++
                        recoveredBytes += item.sizeBytes
                    } else {
                        failedCount++
                    }
                } else {
                    nonLocalItems.add(item)
                }
            }

            val batch = deletionManager.deleteBatch(nonLocalItems, moveToTrash = true)
            deletedCount += batch.deletedCount
            trashedCount += batch.trashedCount
            failedCount += batch.failedCount
            recoveredBytes += batch.verifiedRecoveredBytes
            val firstConsent = batch.pendingConsentBatches.firstOrNull()

            val summary = buildString {
                if (trashedCount > 0) append("Moved $trashedCount to Trash. ")
                if (deletedCount > 0) append("Permanently deleted $deletedCount. ")
                if (firstConsent != null) append("Awaiting Android approval for ${firstConsent.items.size} media item(s). ")
                if (failedCount > 0) append("$failedCount item(s) could not be removed.")
            }.trim().ifEmpty { batch.summaryMessage }

            return@withContext DeletionExecutionResult(
                deletedCount = deletedCount,
                trashedCount = trashedCount,
                failedCount = failedCount,
                recoveredBytes = recoveredBytes,
                pendingMediaStoreIntent = firstConsent?.pendingIntent,
                pendingMediaStoreItems = firstConsent?.items ?: emptyList(),
                pendingMoveToTrash = true,
                message = summary,
                batchResult = batch
            )
        }

        val batch = deletionManager.deleteBatch(plan.items, moveToTrash = false)
        val firstConsent = batch.pendingConsentBatches.firstOrNull()
        DeletionExecutionResult(
            deletedCount = batch.deletedCount,
            trashedCount = batch.trashedCount,
            failedCount = batch.failedCount,
            recoveredBytes = batch.verifiedRecoveredBytes,
            pendingMediaStoreIntent = firstConsent?.pendingIntent,
            pendingMediaStoreItems = firstConsent?.items ?: emptyList(),
            pendingMoveToTrash = false,
            message = batch.summaryMessage,
            batchResult = batch
        )
    }

    fun buildRestoreMediaStoreIntent(uris: List<Uri>): PendingIntent? {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            MediaStore.createTrashRequest(context.contentResolver, uris, false)
        }.getOrNull()
    }

    fun buildPermanentDeleteMediaStoreIntent(uris: List<Uri>): PendingIntent? {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            MediaStore.createDeleteRequest(context.contentResolver, uris)
        }.getOrNull()
    }

    private suspend fun moveLocalFileToAppTrash(file: File, item: FileItem): Boolean {
        return try {
            val id = UUID.randomUUID().toString()
            val storedFile = File(appTrashDir, "${id}_${file.name}")
            FileInputStream(file).use { input ->
                FileOutputStream(storedFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            if (!storedFile.exists() || storedFile.length() != file.length()) {
                storedFile.delete()
                return false
            }
            val originalDeleted = file.delete()
            if (!originalDeleted || file.exists()) {
                storedFile.delete()
                return false
            }
            trashDao.insert(
                TrashItemEntity(
                    id = id,
                    originalName = item.name,
                    originalPath = file.absolutePath,
                    trashFilePath = storedFile.absolutePath,
                    sizeBytes = item.sizeBytes,
                    mimeType = item.mimeType,
                    extension = item.extension,
                    categoryName = item.category.name,
                    originalModifiedMillis = item.lastModifiedMillis,
                    trashedAtMillis = System.currentTimeMillis()
                )
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun restoreAppTrashItem(entity: TrashItemEntity): Result<File> = withContext(Dispatchers.IO) {
        try {
            val trashFile = File(entity.trashFilePath)
            if (!trashFile.exists()) {
                trashDao.deleteById(entity.id)
                return@withContext Result.failure(IllegalStateException("Trash file is missing on disk"))
            }
            val originalFile = File(entity.originalPath)
            val targetDir = originalFile.parentFile ?: return@withContext Result.failure(IllegalStateException("Invalid original path"))
            if (!targetDir.exists()) targetDir.mkdirs()
            val destination = fileSystemRepo.resolveUniqueFile(targetDir, entity.originalName)
            FileInputStream(trashFile).use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            if (destination.exists() && destination.length() == trashFile.length()) {
                trashFile.delete()
                trashDao.deleteById(entity.id)
                Result.success(destination)
            } else {
                destination.delete()
                Result.failure(IllegalStateException("Failed to verify restored file"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun permanentlyDeleteAppTrashItem(entity: TrashItemEntity): Boolean = withContext(Dispatchers.IO) {
        val file = File(entity.trashFilePath)
        val deleted = !file.exists() || file.delete()
        if (deleted) {
            trashDao.deleteById(entity.id)
        }
        deleted
    }

    suspend fun emptyAppTrash(): Int = withContext(Dispatchers.IO) {
        val all = trashDao.getAll()
        var count = 0
        for (entity in all) {
            if (permanentlyDeleteAppTrashItem(entity)) count++
        }
        count
    }
}
