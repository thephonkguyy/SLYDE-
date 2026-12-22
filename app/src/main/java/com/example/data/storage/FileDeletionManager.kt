package com.example.data.storage

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

enum class DeletionProviderKind(val label: String) {
    MEDIA_STORE_MEDIA("MediaStore"),
    MEDIA_STORE_FILE("MediaStore Files"),
    SAF_DOCUMENT("SAF Document"),
    LOCAL_FILE("Local File"),
    INSTALLED_APP("Installed App"),
    PRIVATE_VAULT("Private Vault"),
    PROTECTED_SYSTEM("Protected Location"),
    UNKNOWN("Unknown Provider")
}

enum class DeletionStatus {
    DELETED,
    ALREADY_MISSING,
    TRASHED,
    PENDING_CONSENT,
    NEEDS_PERMISSION,
    READ_ONLY,
    UNSUPPORTED_PROVIDER,
    PROTECTED_PATH,
    INSTALLED_APP_REQUIRES_UNINSTALL,
    CANCELLED,
    FAILED
}

data class FileDeletionOutcome(
    val item: FileItem,
    val providerKind: DeletionProviderKind,
    val status: DeletionStatus,
    val reason: String? = null,
    val requiredAction: String? = null,
    val canRetry: Boolean = false,
    val verifiedAbsent: Boolean = false,
    val resolvedUri: Uri? = null,
    val recoveredBytes: Long = 0L
) {
    val isVerifiedRemoved: Boolean
        get() = status == DeletionStatus.DELETED || status == DeletionStatus.ALREADY_MISSING

    val isFailure: Boolean
        get() = status in setOf(
            DeletionStatus.NEEDS_PERMISSION,
            DeletionStatus.READ_ONLY,
            DeletionStatus.UNSUPPORTED_PROVIDER,
            DeletionStatus.PROTECTED_PATH,
            DeletionStatus.INSTALLED_APP_REQUIRES_UNINSTALL,
            DeletionStatus.FAILED
        )

    val fileTypeLabel: String
        get() = item.extension.takeIf { it.isNotBlank() }?.uppercase() ?: item.category.label
}

data class PendingConsentBatch(
    val pendingIntent: PendingIntent,
    val items: List<FileItem>,
    val resolvedUrisByOriginal: Map<String, Uri>,
    val isTrashRequest: Boolean,
    val isRecoverableSingle: Boolean = false
)

data class DeletionBatchProgress(
    val totalCount: Int,
    val processedCount: Int,
    val deletedCount: Int,
    val failedCount: Int,
    val currentFileName: String
)

data class DeletionBatchResult(
    val outcomes: List<FileDeletionOutcome>,
    val pendingConsentBatches: List<PendingConsentBatch> = emptyList(),
    val totalRequested: Int = outcomes.size,
    val isCancelled: Boolean = false
) {
    val deletedOutcomes: List<FileDeletionOutcome>
        get() = outcomes.filter { it.status == DeletionStatus.DELETED }

    val alreadyMissingOutcomes: List<FileDeletionOutcome>
        get() = outcomes.filter { it.status == DeletionStatus.ALREADY_MISSING }

    val trashedOutcomes: List<FileDeletionOutcome>
        get() = outcomes.filter { it.status == DeletionStatus.TRASHED }

    val pendingConsentOutcomes: List<FileDeletionOutcome>
        get() = outcomes.filter { it.status == DeletionStatus.PENDING_CONSENT }

    val cancelledOutcomes: List<FileDeletionOutcome>
        get() = outcomes.filter { it.status == DeletionStatus.CANCELLED }

    val failedOutcomes: List<FileDeletionOutcome>
        get() = outcomes.filter { it.isFailure }

    val deletedCount: Int get() = deletedOutcomes.size
    val alreadyMissingCount: Int get() = alreadyMissingOutcomes.size
    val trashedCount: Int get() = trashedOutcomes.size
    val pendingConsentCount: Int get() = pendingConsentOutcomes.size
    val cancelledCount: Int get() = cancelledOutcomes.size
    val failedCount: Int get() = failedOutcomes.size

    val retryableFailedItems: List<FileItem>
        get() = failedOutcomes.filter { it.canRetry }.map { it.item }

    /** Counts only bytes from files confirmed deleted by the provider (excludes already-missing files). */
    val verifiedRecoveredBytes: Long
        get() = deletedOutcomes.sumOf { it.recoveredBytes } + trashedOutcomes.sumOf { it.recoveredBytes }

    val hasAnyVerifiedRemoval: Boolean
        get() = deletedCount > 0 || alreadyMissingCount > 0 || trashedCount > 0

    val summaryTitle: String
        get() = buildSummaryMessage(shortTitle = true)

    val summaryMessage: String
        get() = buildSummaryMessage(shortTitle = false)

    private fun buildSummaryMessage(shortTitle: Boolean): String {
        val removed = deletedCount
        val missing = alreadyMissingCount
        val trashed = trashedCount
        val failed = failedCount
        val cancelled = cancelledCount
        val needsPerm = failedOutcomes.count { it.status == DeletionStatus.NEEDS_PERMISSION }
        val protectedCount = failedOutcomes.count { it.status == DeletionStatus.PROTECTED_PATH }

        if (pendingConsentCount > 0 && shortTitle) {
            return "Awaiting Android permission for $pendingConsentCount ${pluralFile(pendingConsentCount)}."
        }

        // Pure success
        if (failed == 0 && cancelled == 0 && pendingConsentCount == 0) {
            return when {
                removed > 0 && missing == 0 && trashed == 0 ->
                    "$removed ${pluralFile(removed)} deleted successfully."
                trashed > 0 && removed == 0 && missing == 0 ->
                    "$trashed ${pluralFile(trashed)} moved to Trash."
                removed == 0 && trashed == 0 && missing > 0 ->
                    "$missing ${pluralFile(missing)} had already been removed and ${if (missing == 1) "was" else "were"} cleared from Pending."
                else -> buildString {
                    if (removed > 0) append("$removed ${pluralFile(removed)} deleted. ")
                    if (trashed > 0) append("$trashed moved to Trash. ")
                    if (missing > 0) append("$missing already removed.")
                }.trim()
            }
        }

        // Pure cancellation
        if (removed == 0 && trashed == 0 && missing == 0 && failed == 0 && cancelled > 0) {
            return "Deletion cancelled. $cancelled ${pluralFile(cancelled)} ${if (cancelled == 1) "remains" else "remain"} in Pending."
        }

        // Partial success or failure
        if (removed == 0 && trashed == 0 && missing == 0 && failed == 1 && cancelled == 0) {
            return "Unable to delete this file."
        }

        return buildString {
            if (removed > 0) append("$removed ${pluralFile(removed)} deleted. ")
            if (trashed > 0) append("$trashed moved to Trash. ")
            if (missing > 0) append("$missing already removed. ")
            if (cancelled > 0) append("$cancelled cancelled. ")
            if (failed > 0) {
                when {
                    needsPerm == failed ->
                        append("$failed ${pluralFile(failed)} ${if (failed == 1) "needs" else "need"} additional permission.")
                    protectedCount == failed ->
                        append("$failed protected ${pluralFile(failed)} cannot be deleted here.")
                    else ->
                        append("$failed ${pluralFile(failed)} could not be deleted.")
                }
            }
        }.trim().ifEmpty { "No files were modified." }
    }

    private fun pluralFile(count: Int): String = if (count == 1) "file" else "files"
}

/**
 * Abstraction over Android's MediaStore consent request APIs so unit tests
 * can verify batch creation, isolation of rejected URIs, and API-level fallbacks.
 */
interface MediaStoreConsentRequester {
    fun createDeleteRequest(resolver: ContentResolver, uris: List<Uri>): PendingIntent
    fun createTrashRequest(resolver: ContentResolver, uris: List<Uri>, trashed: Boolean): PendingIntent
}

object DefaultMediaStoreConsentRequester : MediaStoreConsentRequester {
    override fun createDeleteRequest(resolver: ContentResolver, uris: List<Uri>): PendingIntent {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            throw UnsupportedOperationException("MediaStore.createDeleteRequest requires Android 11+")
        }
        return MediaStore.createDeleteRequest(resolver, uris)
    }

    override fun createTrashRequest(resolver: ContentResolver, uris: List<Uri>, trashed: Boolean): PendingIntent {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            throw UnsupportedOperationException("MediaStore.createTrashRequest requires Android 11+")
        }
        return MediaStore.createTrashRequest(resolver, uris, trashed)
    }
}

/**
 * Centralized universal deletion engine that inspects every file's actual storage provider
 * and executes the safest Android-compatible deletion mechanism per item without letting
 * one incompatible/failing item block the rest of a mixed batch.
 */
class FileDeletionManager(
    private val context: Context,
    private val consentRequester: MediaStoreConsentRequester = DefaultMediaStoreConsentRequester,
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val hasAllFilesAccessProvider: () -> Boolean = {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()
    }
) {
    private val resolver: ContentResolver get() = context.contentResolver

    fun classifyProvider(item: FileItem): DeletionProviderKind {
        val uri = item.uri
        val scheme = uri.scheme?.lowercase()
        val authority = uri.authority?.lowercase().orEmpty()

        // Installed app package URI (never delete as a file)
        if (scheme == "package") {
            return DeletionProviderKind.INSTALLED_APP
        }

        // Private Vault internal storage can NEVER be deleted through Trash
        if (StoragePrivacyPolicy.isVaultInternalPath(item.path, uri.toString())) {
            return DeletionProviderKind.PRIVATE_VAULT
        }

        // System / Android/data / Android/obb protection
        if (StoragePrivacyPolicy.isProtectedLocation(item)) {
            return DeletionProviderKind.PROTECTED_SYSTEM
        }

        if (authority == MediaStore.AUTHORITY || item.source in MEDIA_STORE_SOURCES) {
            val isTypedMedia = item.source == FileSource.MEDIA_STORE_IMAGE ||
                item.source == FileSource.MEDIA_STORE_VIDEO ||
                item.source == FileSource.MEDIA_STORE_AUDIO ||
                isTypedMediaStoreUri(uri)
            return if (isTypedMedia) {
                DeletionProviderKind.MEDIA_STORE_MEDIA
            } else {
                DeletionProviderKind.MEDIA_STORE_FILE
            }
        }

        if (item.source == FileSource.SAF_DOCUMENT || isDocumentProviderUri(uri)) {
            return DeletionProviderKind.SAF_DOCUMENT
        }

        if (item.source == FileSource.LOCAL_FILE || scheme == "file" || (!item.path.isNullOrBlank() && scheme != "content")) {
            return DeletionProviderKind.LOCAL_FILE
        }

        if (scheme == "content") {
            return DeletionProviderKind.SAF_DOCUMENT
        }

        return DeletionProviderKind.UNKNOWN
    }

    /**
     * Checks whether the given item currently exists according to its real storage provider.
     * For SAF URIs, never guesses a filesystem path.
     */
    suspend fun verifyItemExists(item: FileItem, resolvedUri: Uri? = null): Boolean = withContext(Dispatchers.IO) {
        val targetUri = resolvedUri ?: item.uri
        val scheme = targetUri.scheme?.lowercase()
        val authority = targetUri.authority?.lowercase().orEmpty()

        if (scheme == "package") {
            val pkg = targetUri.schemeSpecificPart
            return@withContext !pkg.isNullOrBlank() && isPackageInstalled(pkg)
        }

        if (authority == MediaStore.AUTHORITY || item.source in MEDIA_STORE_SOURCES) {
            val rowState = queryMediaStoreRowState(targetUri)
            when (rowState) {
                MediaStoreRowState.EXISTS_ACTIVE -> return@withContext true
                MediaStoreRowState.EXISTS_TRASHED -> return@withContext true
                MediaStoreRowState.NOT_FOUND -> {
                    // Confirm disk path isn't still lingering as a writable/visible file
                    if (item.path != null && !item.isTrashed) {
                        val fileExists = runCatching { File(item.path).exists() }.getOrDefault(false)
                        if (fileExists) return@withContext true
                    }
                    return@withContext false
                }
                MediaStoreRowState.UNKNOWN -> {
                    // Fall through to descriptor/file check
                }
            }
        }

        if (item.source == FileSource.SAF_DOCUMENT || isDocumentProviderUri(targetUri)) {
            return@withContext safDocumentExists(targetUri)
        }

        if (item.path != null && scheme != "content") {
            return@withContext runCatching { File(item.path).exists() }.getOrDefault(false)
        }

        // Generic content:// check
        val queryExists = try {
            resolver.query(
                targetUri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor -> cursor.moveToFirst() } ?: false
        } catch (e: FileNotFoundException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException verifying existence for $targetUri: ${e.message}")
            // Cannot prove absence if access is denied — report true to prevent false deletion claims
            return@withContext true
        } catch (e: Exception) {
            Log.w(TAG, "Error querying existence for $targetUri: ${e.message}")
            false
        }
        if (queryExists) return@withContext true

        val afdExists = try {
            resolver.openAssetFileDescriptor(targetUri, "r")?.use { true } ?: false
        } catch (e: FileNotFoundException) {
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException opening descriptor for $targetUri: ${e.message}")
            return@withContext true
        } catch (e: Exception) {
            Log.w(TAG, "Error opening descriptor for $targetUri: ${e.message}")
            false
        }
        if (afdExists) return@withContext true

        if (item.path != null) {
            return@withContext runCatching { File(item.path).exists() }.getOrDefault(false)
        }
        false
    }

    /**
     * Executes deletion across a heterogeneous batch of files.
     * Groups compatible MediaStore items for system consent while executing direct/SAF/local
     * deletions independently so one failure never aborts the remaining files.
     */
    suspend fun deleteBatch(
        items: List<FileItem>,
        moveToTrash: Boolean = false,
        onProgress: ((DeletionBatchProgress) -> Unit)? = null
    ): DeletionBatchResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext DeletionBatchResult(outcomes = emptyList())
        }

        // Deduplicate by URI string preserving selection order
        val uniqueItems = items.distinctBy { it.uri.toString() }
        val total = uniqueItems.size
        val outcomes = mutableListOf<FileDeletionOutcome>()
        val consentBatches = mutableListOf<PendingConsentBatch>()
        val mediaStoreConsentCandidates = mutableListOf<Pair<FileItem, Uri>>()
        val resolvedUrisByOriginal = mutableMapOf<String, Uri>()

        var processed = 0
        var deletedSoFar = 0
        var failedSoFar = 0

        fun emitProgress(fileName: String) {
            onProgress?.invoke(
                DeletionBatchProgress(
                    totalCount = total,
                    processedCount = processed,
                    deletedCount = deletedSoFar,
                    failedCount = failedSoFar,
                    currentFileName = fileName
                )
            )
        }

        for (item in uniqueItems) {
            emitProgress(item.name)
            val providerKind = classifyProvider(item)

            when (providerKind) {
                DeletionProviderKind.PRIVATE_VAULT -> {
                    failedSoFar++
                    outcomes.add(
                        FileDeletionOutcome(
                            item = item,
                            providerKind = providerKind,
                            status = DeletionStatus.PROTECTED_PATH,
                            reason = "Private Vault files cannot be deleted from Trash.",
                            requiredAction = "Open Private Vault and authenticate to manage this file.",
                            canRetry = false
                        )
                    )
                }

                DeletionProviderKind.PROTECTED_SYSTEM -> {
                    failedSoFar++
                    outcomes.add(
                        FileDeletionOutcome(
                            item = item,
                            providerKind = providerKind,
                            status = DeletionStatus.PROTECTED_PATH,
                            reason = "Protected Android system or app-private directory.",
                            requiredAction = "Android restricts deleting files inside protected system folders.",
                            canRetry = false
                        )
                    )
                }

                DeletionProviderKind.INSTALLED_APP -> {
                    failedSoFar++
                    outcomes.add(
                        FileDeletionOutcome(
                            item = item,
                            providerKind = providerKind,
                            status = DeletionStatus.INSTALLED_APP_REQUIRES_UNINSTALL,
                            reason = "This entry is an installed application, not a regular file.",
                            requiredAction = "Use Android's official uninstall dialog to remove this app.",
                            canRetry = false
                        )
                    )
                }

                DeletionProviderKind.LOCAL_FILE -> {
                    val outcome = deleteLocalFile(item, moveToTrash)
                    if (outcome.isVerifiedRemoved || outcome.status == DeletionStatus.TRASHED) {
                        deletedSoFar++
                    } else if (outcome.status == DeletionStatus.PENDING_CONSENT && outcome.resolvedUri != null) {
                        mediaStoreConsentCandidates.add(item to outcome.resolvedUri)
                        resolvedUrisByOriginal[item.uri.toString()] = outcome.resolvedUri
                    } else if (outcome.isFailure) {
                        failedSoFar++
                    }
                    if (outcome.status != DeletionStatus.PENDING_CONSENT) {
                        outcomes.add(outcome)
                    }
                }

                DeletionProviderKind.SAF_DOCUMENT -> {
                    val outcome = deleteSafDocument(item)
                    if (outcome.isVerifiedRemoved) deletedSoFar++ else if (outcome.isFailure) failedSoFar++
                    outcomes.add(outcome)
                }

                DeletionProviderKind.MEDIA_STORE_MEDIA,
                DeletionProviderKind.MEDIA_STORE_FILE -> {
                    val outcome = handleMediaStoreItem(item, providerKind, moveToTrash)
                    when (outcome.status) {
                        DeletionStatus.PENDING_CONSENT -> {
                            val targetUri = outcome.resolvedUri ?: item.uri
                            mediaStoreConsentCandidates.add(item to targetUri)
                            resolvedUrisByOriginal[item.uri.toString()] = targetUri
                        }
                        DeletionStatus.DELETED, DeletionStatus.ALREADY_MISSING, DeletionStatus.TRASHED -> {
                            deletedSoFar++
                            outcomes.add(outcome)
                        }
                        else -> {
                            failedSoFar++
                            outcomes.add(outcome)
                        }
                    }
                }

                DeletionProviderKind.UNKNOWN -> {
                    failedSoFar++
                    outcomes.add(
                        FileDeletionOutcome(
                            item = item,
                            providerKind = providerKind,
                            status = DeletionStatus.UNSUPPORTED_PROVIDER,
                            reason = "Unsupported storage URI scheme (${item.uri.scheme ?: "none"}).",
                            requiredAction = "Delete this item from the app that created it.",
                            canRetry = false
                        )
                    )
                }
            }

            processed++
            emitProgress(item.name)
        }

        // Build MediaStore consent request(s) for Android 11+ candidates, isolating any URI rejected by the OS
        if (mediaStoreConsentCandidates.isNotEmpty()) {
            val (pendingBatch, fallbackOutcomes) = buildIsolatedMediaStoreConsent(
                candidates = mediaStoreConsentCandidates,
                moveToTrash = moveToTrash
            )
            if (pendingBatch != null) {
                consentBatches.add(pendingBatch)
                val queuedKeys = pendingBatch.items.map { it.uri.toString() }.toSet()
                for ((item, resolvedUri) in mediaStoreConsentCandidates) {
                    if (item.uri.toString() in queuedKeys) {
                        outcomes.add(
                            FileDeletionOutcome(
                                item = item,
                                providerKind = if (isTypedMediaStoreUri(resolvedUri)) {
                                    DeletionProviderKind.MEDIA_STORE_MEDIA
                                } else {
                                    DeletionProviderKind.MEDIA_STORE_FILE
                                },
                                status = DeletionStatus.PENDING_CONSENT,
                                resolvedUri = resolvedUri
                            )
                        )
                    }
                }
            }
            for (fb in fallbackOutcomes) {
                if (fb.isVerifiedRemoved) deletedSoFar++ else if (fb.isFailure) failedSoFar++
                outcomes.add(fb)
            }
        }

        // Preserve original request order in outcomes
        val orderMap = uniqueItems.withIndex().associate { it.value.uri.toString() to it.index }
        val sortedOutcomes = outcomes.sortedBy { orderMap[it.item.uri.toString()] ?: Int.MAX_VALUE }

        DeletionBatchResult(
            outcomes = sortedOutcomes,
            pendingConsentBatches = consentBatches,
            totalRequested = total
        )
    }

    /**
     * Re-verifies every item belonging to a completed Android system consent batch.
     * Never trusts RESULT_OK blindly — checks actual existence via the storage provider.
     */
    suspend fun verifyConsentBatchResult(
        batch: PendingConsentBatch,
        approved: Boolean
    ): List<FileDeletionOutcome> = withContext(Dispatchers.IO) {
        val results = mutableListOf<FileDeletionOutcome>()
        for (item in batch.items) {
            val resolvedUri = batch.resolvedUrisByOriginal[item.uri.toString()] ?: item.uri
            val providerKind = if (isTypedMediaStoreUri(resolvedUri)) {
                DeletionProviderKind.MEDIA_STORE_MEDIA
            } else {
                DeletionProviderKind.MEDIA_STORE_FILE
            }

            if (!approved) {
                results.add(
                    FileDeletionOutcome(
                        item = item,
                        providerKind = providerKind,
                        status = DeletionStatus.CANCELLED,
                        reason = "Deletion approval was cancelled.",
                        requiredAction = "Tap Retry and approve Android's confirmation dialog.",
                        canRetry = true,
                        resolvedUri = resolvedUri
                    )
                )
                continue
            }

            if (batch.isTrashRequest) {
                val state = queryMediaStoreRowState(resolvedUri)
                if (state == MediaStoreRowState.EXISTS_TRASHED || state == MediaStoreRowState.NOT_FOUND) {
                    results.add(
                        FileDeletionOutcome(
                            item = item,
                            providerKind = providerKind,
                            status = if (state == MediaStoreRowState.NOT_FOUND) DeletionStatus.DELETED else DeletionStatus.TRASHED,
                            verifiedAbsent = state == MediaStoreRowState.NOT_FOUND,
                            resolvedUri = resolvedUri,
                            recoveredBytes = item.sizeBytes
                        )
                    )
                } else {
                    results.add(
                        FileDeletionOutcome(
                            item = item,
                            providerKind = providerKind,
                            status = DeletionStatus.FAILED,
                            reason = "File was not moved to Trash by Android.",
                            requiredAction = "Retry or remove it from its source app.",
                            canRetry = true,
                            resolvedUri = resolvedUri
                        )
                    )
                }
            } else {
                val stillExists = verifyItemExists(item, resolvedUri)
                if (!stillExists) {
                    results.add(
                        FileDeletionOutcome(
                            item = item,
                            providerKind = providerKind,
                            status = DeletionStatus.DELETED,
                            verifiedAbsent = true,
                            resolvedUri = resolvedUri,
                            recoveredBytes = item.sizeBytes
                        )
                    )
                } else {
                    results.add(
                        FileDeletionOutcome(
                            item = item,
                            providerKind = providerKind,
                            status = DeletionStatus.FAILED,
                            reason = "File still exists after Android approval.",
                            requiredAction = "Retry deletion or check if another app holds a lock on the file.",
                            canRetry = true,
                            resolvedUri = resolvedUri
                        )
                    )
                }
            }
        }
        results
    }

    fun buildUninstallIntent(item: FileItem): Intent? {
        if (item.uri.scheme?.lowercase() != "package") return null
        return Intent(Intent.ACTION_DELETE, item.uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private suspend fun deleteLocalFile(item: FileItem, moveToTrash: Boolean): FileDeletionOutcome {
        val path = item.path
        if (path.isNullOrBlank()) {
            // Fall back to URI-based MediaStore/SAF if path is absent
            return if (item.uri.scheme == "content") {
                if (item.uri.authority == MediaStore.AUTHORITY) {
                    handleMediaStoreItem(item, DeletionProviderKind.MEDIA_STORE_FILE, moveToTrash)
                } else {
                    deleteSafDocument(item)
                }
            } else {
                FileDeletionOutcome(
                    item = item,
                    providerKind = DeletionProviderKind.LOCAL_FILE,
                    status = DeletionStatus.FAILED,
                    reason = "File path is missing.",
                    canRetry = false
                )
            }
        }

        val file = File(path)
        if (!file.exists()) {
            return FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.LOCAL_FILE,
                status = DeletionStatus.ALREADY_MISSING,
                reason = "File was already deleted or moved externally.",
                verifiedAbsent = true
            )
        }

        // Ordinary APK files on disk are deleted as normal files via their provider
        val parentWritable = file.parentFile?.canWrite() ?: false
        val fileWritable = file.canWrite()

        if (!fileWritable && !parentWritable && !hasAllFilesAccessProvider()) {
            // Attempt MediaStore fallback before declaring read-only
            val indexedUri = lookupMediaStoreUriForPath(path, item.category)
            if (indexedUri != null) {
                return handleMediaStoreItem(
                    item.copy(uri = indexedUri),
                    if (isTypedMediaStoreUri(indexedUri)) DeletionProviderKind.MEDIA_STORE_MEDIA else DeletionProviderKind.MEDIA_STORE_FILE,
                    moveToTrash
                )
            }
            return FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.LOCAL_FILE,
                status = DeletionStatus.READ_ONLY,
                reason = "File or folder is read-only.",
                requiredAction = "Grant All Files Access or delete from a file manager with write permission.",
                canRetry = true
            )
        }

        val deleted = try {
            if (file.isDirectory) file.deleteRecursively() else file.delete()
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException deleting local file $path: ${e.message}")
            false
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting local file $path: ${e.message}")
            false
        }

        if (deleted && !file.exists()) {
            return FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.LOCAL_FILE,
                status = DeletionStatus.DELETED,
                verifiedAbsent = true,
                recoveredBytes = item.sizeBytes
            )
        }

        // Scoped Storage fallback: if direct File.delete() failed, check if MediaStore owns this file
        val indexedUri = lookupMediaStoreUriForPath(path, item.category)
        if (indexedUri != null) {
            val msOutcome = handleMediaStoreItem(
                item.copy(uri = indexedUri),
                if (isTypedMediaStoreUri(indexedUri)) DeletionProviderKind.MEDIA_STORE_MEDIA else DeletionProviderKind.MEDIA_STORE_FILE,
                moveToTrash
            )
            if (msOutcome.status != DeletionStatus.FAILED) {
                return msOutcome.copy(item = item)
            }
        }

        return FileDeletionOutcome(
            item = item,
            providerKind = DeletionProviderKind.LOCAL_FILE,
            status = if (!fileWritable) DeletionStatus.READ_ONLY else DeletionStatus.NEEDS_PERMISSION,
            reason = if (!fileWritable) {
                "File is marked read-only or protected by Android Scoped Storage."
            } else {
                "Android denied direct deletion of this file."
            },
            requiredAction = "Grant All Files Access in Settings or remove the file from its source folder.",
            canRetry = true
        )
    }

    private fun deleteSafDocument(item: FileItem): FileDeletionOutcome {
        val uri = item.uri
        if (!safDocumentExists(uri)) {
            return FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.SAF_DOCUMENT,
                status = DeletionStatus.ALREADY_MISSING,
                reason = "Document was already deleted or moved externally.",
                verifiedAbsent = true
            )
        }

        // Check provider flags if exposed (COLUMN_FLAGS)
        val flags = queryDocumentFlags(uri)
        if (flags != null && (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) == 0) {
            return FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.SAF_DOCUMENT,
                status = DeletionStatus.READ_ONLY,
                reason = "Storage provider reports this document does not support deletion.",
                requiredAction = "Delete this item directly in its owning app or cloud/provider interface.",
                canRetry = false
            )
        }

        // Attempt deletion via DocumentFile first (handles single & tree URIs safely)
        var lastError: Throwable? = null
        val docDeleted = try {
            val docFile = DocumentFile.fromSingleUri(context, uri)
            when {
                docFile == null -> false
                !docFile.exists() -> {
                    return FileDeletionOutcome(
                        item = item,
                        providerKind = DeletionProviderKind.SAF_DOCUMENT,
                        status = DeletionStatus.ALREADY_MISSING,
                        reason = "Document no longer exists.",
                        verifiedAbsent = true
                    )
                }
                else -> docFile.delete()
            }
        } catch (e: SecurityException) {
            lastError = e
            Log.w(TAG, "SecurityException in DocumentFile.delete() for $uri: ${e.message}")
            false
        } catch (e: UnsupportedOperationException) {
            lastError = e
            Log.w(TAG, "UnsupportedOperationException in DocumentFile.delete() for $uri: ${e.message}")
            false
        } catch (e: Exception) {
            lastError = e
            Log.w(TAG, "Exception in DocumentFile.delete() for $uri: ${e.message}")
            false
        }

        if (docDeleted && !safDocumentExists(uri)) {
            return FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.SAF_DOCUMENT,
                status = DeletionStatus.DELETED,
                verifiedAbsent = true,
                recoveredBytes = item.sizeBytes
            )
        }

        // Secondary fallback via DocumentsContract.deleteDocument if DocumentFile returned false without fatal error
        if (lastError == null) {
            val contractDeleted = try {
                DocumentsContract.deleteDocument(resolver, uri)
            } catch (e: SecurityException) {
                lastError = e
                Log.w(TAG, "SecurityException in DocumentsContract.deleteDocument() for $uri: ${e.message}")
                false
            } catch (e: UnsupportedOperationException) {
                lastError = e
                Log.w(TAG, "UnsupportedOperationException in DocumentsContract.deleteDocument() for $uri: ${e.message}")
                false
            } catch (e: FileNotFoundException) {
                return FileDeletionOutcome(
                    item = item,
                    providerKind = DeletionProviderKind.SAF_DOCUMENT,
                    status = DeletionStatus.ALREADY_MISSING,
                    reason = "Document no longer exists.",
                    verifiedAbsent = true
                )
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Exception in DocumentsContract.deleteDocument() for $uri: ${e.message}")
                false
            }
            if (contractDeleted && !safDocumentExists(uri)) {
                return FileDeletionOutcome(
                    item = item,
                    providerKind = DeletionProviderKind.SAF_DOCUMENT,
                    status = DeletionStatus.DELETED,
                    verifiedAbsent = true,
                    recoveredBytes = item.sizeBytes
                )
            }
        }

        return when (lastError) {
            is SecurityException -> FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.SAF_DOCUMENT,
                status = DeletionStatus.NEEDS_PERMISSION,
                reason = "Write permission for this folder/document was revoked or denied.",
                requiredAction = "Re-select the parent folder via Android's folder picker to grant write access.",
                canRetry = true
            )
            is UnsupportedOperationException -> FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.SAF_DOCUMENT,
                status = DeletionStatus.UNSUPPORTED_PROVIDER,
                reason = "This storage provider does not allow deleting documents.",
                requiredAction = "Delete the file inside the provider's own app.",
                canRetry = false
            )
            else -> FileDeletionOutcome(
                item = item,
                providerKind = DeletionProviderKind.SAF_DOCUMENT,
                status = DeletionStatus.NEEDS_PERMISSION,
                reason = lastError?.message ?: "Provider declined to delete this document.",
                requiredAction = "Re-grant folder access or remove the file from its source app.",
                canRetry = true
            )
        }
    }

    private suspend fun handleMediaStoreItem(
        item: FileItem,
        initialKind: DeletionProviderKind,
        moveToTrash: Boolean
    ): FileDeletionOutcome {
        // First promote generic MediaStore.Files URIs that are actually Images, Video, or Audio
        val resolvedUri = resolveTypedMediaStoreUri(item)
        val effectiveKind = if (isTypedMediaStoreUri(resolvedUri)) {
            DeletionProviderKind.MEDIA_STORE_MEDIA
        } else {
            initialKind
        }

        // Verify existence before attempting deletion or building a consent batch
        val rowState = queryMediaStoreRowState(resolvedUri)
        if (rowState == MediaStoreRowState.NOT_FOUND) {
            val fileStillOnDisk = item.path?.let { runCatching { File(it).exists() }.getOrDefault(false) } ?: false
            if (!fileStillOnDisk) {
                return FileDeletionOutcome(
                    item = item,
                    providerKind = effectiveKind,
                    status = DeletionStatus.ALREADY_MISSING,
                    reason = "File was already deleted or moved externally.",
                    verifiedAbsent = true,
                    resolvedUri = resolvedUri
                )
            }
        }

        val sdk = sdkIntProvider()

        // Android 11+ (R): typed media items (Image/Video/Audio) MUST go through createDeleteRequest/createTrashRequest
        // unless direct delete succeeds (e.g. app-owned or All Files Access).
        if (sdk >= Build.VERSION_CODES.R && effectiveKind == DeletionProviderKind.MEDIA_STORE_MEDIA) {
            // Try direct ContentResolver.delete ONLY when we are permanently deleting and app owns/has All Files Access
            if (!moveToTrash && hasAllFilesAccessProvider()) {
                val direct = tryDirectMediaStoreDelete(item, resolvedUri, effectiveKind)
                if (direct.isVerifiedRemoved) return direct
            }
            return FileDeletionOutcome(
                item = item,
                providerKind = effectiveKind,
                status = DeletionStatus.PENDING_CONSENT,
                resolvedUri = resolvedUri
            )
        }

        // For non-media MediaStore.Files (APKs, PDFs, DOCX, ZIPs, generic downloads):
        // Try ContentResolver.delete first (works when app-owned, on API < 30, or with MANAGE_EXTERNAL_STORAGE).
        val directResult = tryDirectMediaStoreDelete(item, resolvedUri, effectiveKind)
        if (directResult.isVerifiedRemoved || directResult.status == DeletionStatus.PENDING_CONSENT) {
            return directResult
        }

        // On Android 11+, if direct delete failed on a MediaStore.Files item (e.g. APK/DOCX/ZIP in Downloads owned by another app),
        // queue it for isolated consent testing (Android accepts Downloads/media URIs on some versions, rejects others)
        // or try writable File.delete() fallback before reporting NEEDS_PERMISSION.
        if (sdk >= Build.VERSION_CODES.R) {
            if (item.path != null && hasAllFilesAccessProvider()) {
                val file = File(item.path)
                val fileDeleted = runCatching { file.delete() }.getOrDefault(false)
                if (fileDeleted && !file.exists()) {
                    // Clean up stale MediaStore row best-effort
                    runCatching { resolver.delete(resolvedUri, null, null) }
                    return FileDeletionOutcome(
                        item = item,
                        providerKind = effectiveKind,
                        status = DeletionStatus.DELETED,
                        verifiedAbsent = true,
                        resolvedUri = resolvedUri,
                        recoveredBytes = item.sizeBytes
                    )
                }
            }
            return FileDeletionOutcome(
                item = item,
                providerKind = effectiveKind,
                status = DeletionStatus.PENDING_CONSENT,
                resolvedUri = resolvedUri
            )
        }

        return directResult
    }

    private suspend fun tryDirectMediaStoreDelete(
        item: FileItem,
        targetUri: Uri,
        providerKind: DeletionProviderKind
    ): FileDeletionOutcome {
        return try {
            val rows = resolver.delete(targetUri, null, null)
            if (rows > 0 || !verifyItemExists(item, targetUri)) {
                FileDeletionOutcome(
                    item = item,
                    providerKind = providerKind,
                    status = DeletionStatus.DELETED,
                    verifiedAbsent = true,
                    resolvedUri = targetUri,
                    recoveredBytes = item.sizeBytes
                )
            } else {
                FileDeletionOutcome(
                    item = item,
                    providerKind = providerKind,
                    status = DeletionStatus.NEEDS_PERMISSION,
                    reason = "Android did not allow removing this ${item.extension.uppercase().ifBlank { "file" }} directly.",
                    requiredAction = "Grant All Files Access or delete this file from its folder/Files app.",
                    canRetry = true,
                    resolvedUri = targetUri
                )
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                FileDeletionOutcome(
                    item = item,
                    providerKind = providerKind,
                    status = DeletionStatus.PENDING_CONSENT,
                    resolvedUri = targetUri,
                    reason = e.message
                )
            } else {
                Log.w(TAG, "SecurityException deleting MediaStore item $targetUri: ${e.message}")
                FileDeletionOutcome(
                    item = item,
                    providerKind = providerKind,
                    status = DeletionStatus.NEEDS_PERMISSION,
                    reason = "Scoped Storage blocked direct deletion of this file.",
                    requiredAction = "Approve Android deletion permission or grant All Files Access.",
                    canRetry = true,
                    resolvedUri = targetUri
                )
            }
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "IllegalArgumentException deleting MediaStore item $targetUri: ${e.message}")
            FileDeletionOutcome(
                item = item,
                providerKind = providerKind,
                status = DeletionStatus.UNSUPPORTED_PROVIDER,
                reason = "MediaStore rejected this item's URI format.",
                requiredAction = "Try refreshing storage or removing this item in the Files app.",
                canRetry = false,
                resolvedUri = targetUri
            )
        } catch (e: Exception) {
            Log.w(TAG, "Exception deleting MediaStore item $targetUri: ${e.message}")
            FileDeletionOutcome(
                item = item,
                providerKind = providerKind,
                status = DeletionStatus.FAILED,
                reason = e.message ?: "Unexpected MediaStore deletion error.",
                requiredAction = "Tap Retry to try deleting again.",
                canRetry = true,
                resolvedUri = targetUri
            )
        }
    }

    /**
     * Attempts to create a single MediaStore system consent PendingIntent for all candidates.
     * If Android rejects the batch (very common with mixed MediaStore.Files URIs like APKs/ZIPs/PDFs
     * combined with Audio/Images/Video), isolates each URI individually so valid items still succeed!
     */
    private suspend fun buildIsolatedMediaStoreConsent(
        candidates: List<Pair<FileItem, Uri>>,
        moveToTrash: Boolean
    ): Pair<PendingConsentBatch?, List<FileDeletionOutcome>> {
        if (candidates.isEmpty()) return null to emptyList()
        if (sdkIntProvider() < Build.VERSION_CODES.R) {
            return null to candidates.map { (item, uri) ->
                FileDeletionOutcome(
                    item = item,
                    providerKind = DeletionProviderKind.MEDIA_STORE_FILE,
                    status = DeletionStatus.NEEDS_PERMISSION,
                    reason = "Android 11+ is required for batch MediaStore approval dialogs.",
                    requiredAction = "Grant storage permission and retry.",
                    canRetry = true,
                    resolvedUri = uri
                )
            }
        }

        val accepted = mutableListOf<Pair<FileItem, Uri>>()
        val rejectedOutcomes = mutableListOf<FileDeletionOutcome>()

        // Split typed media URIs from generic MediaStore.Files URIs right away —
        // Android's createDeleteRequest often rejects non-media File URIs when mixed in.
        val typedMedia = candidates.filter { isTypedMediaStoreUri(it.second) }
        val genericFiles = candidates.filterNot { isTypedMediaStoreUri(it.second) }

        // Test generic MediaStore.Files URIs individually first so they never poison typed media URIs
        for ((item, uri) in genericFiles) {
            val singleIntent = tryCreateConsentIntent(listOf(uri), moveToTrash)
            if (singleIntent != null) {
                accepted.add(item to uri)
            } else {
                // Fallback: try direct File.delete() if directly writable
                val localFallback = tryWritableLocalFallback(item, uri)
                rejectedOutcomes.add(localFallback)
            }
        }

        // Now handle typed media URIs: fast path as a single batch
        if (typedMedia.isNotEmpty()) {
            val allTypedAndAccepted = accepted + typedMedia
            val batchIntent = tryCreateConsentIntent(allTypedAndAccepted.map { it.second }, moveToTrash)
            if (batchIntent != null) {
                val uriMap = allTypedAndAccepted.associate { it.first.uri.toString() to it.second }
                return PendingConsentBatch(
                    pendingIntent = batchIntent,
                    items = allTypedAndAccepted.map { it.first },
                    resolvedUrisByOriginal = uriMap,
                    isTrashRequest = moveToTrash
                ) to rejectedOutcomes
            }

            // Combined batch rejected — isolate typed media individually
            val validTyped = mutableListOf<Pair<FileItem, Uri>>()
            for ((item, uri) in typedMedia) {
                if (tryCreateConsentIntent(listOf(uri), moveToTrash) != null) {
                    validTyped.add(item to uri)
                } else {
                    rejectedOutcomes.add(tryWritableLocalFallback(item, uri))
                }
            }
            accepted.addAll(validTyped)
        }

        if (accepted.isEmpty()) {
            return null to rejectedOutcomes
        }

        // Build final combined intent from verified-accepted URIs
        val finalIntent = tryCreateConsentIntent(accepted.map { it.second }, moveToTrash)
        if (finalIntent != null) {
            val uriMap = accepted.associate { it.first.uri.toString() to it.second }
            return PendingConsentBatch(
                pendingIntent = finalIntent,
                items = accepted.map { it.first },
                resolvedUrisByOriginal = uriMap,
                isTrashRequest = moveToTrash
            ) to rejectedOutcomes
        }

        // If even the filtered combined request failed, fall back to launching the first valid item's request
        // and leave the rest cleanly marked retryable so nothing is silently lost.
        val first = accepted.first()
        val firstIntent = tryCreateConsentIntent(listOf(first.second), moveToTrash)
        if (firstIntent != null) {
            accepted.drop(1).forEach { (item, uri) ->
                rejectedOutcomes.add(
                    FileDeletionOutcome(
                        item = item,
                        providerKind = if (isTypedMediaStoreUri(uri)) DeletionProviderKind.MEDIA_STORE_MEDIA else DeletionProviderKind.MEDIA_STORE_FILE,
                        status = DeletionStatus.NEEDS_PERMISSION,
                        reason = "Android requires separate approval for this file.",
                        requiredAction = "Tap Retry Failed after completing the current approval dialog.",
                        canRetry = true,
                        resolvedUri = uri
                    )
                )
            }
            return PendingConsentBatch(
                pendingIntent = firstIntent,
                items = listOf(first.first),
                resolvedUrisByOriginal = mapOf(first.first.uri.toString() to first.second),
                isTrashRequest = moveToTrash
            ) to rejectedOutcomes
        }

        accepted.forEach { (item, uri) ->
            rejectedOutcomes.add(tryWritableLocalFallback(item, uri))
        }
        return null to rejectedOutcomes
    }

    private fun tryCreateConsentIntent(uris: List<Uri>, moveToTrash: Boolean): PendingIntent? {
        if (uris.isEmpty()) return null
        return try {
            if (moveToTrash) {
                consentRequester.createTrashRequest(resolver, uris, true)
            } else {
                consentRequester.createDeleteRequest(resolver, uris)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Consent request rejected for ${uris.size} URI(s) (moveToTrash=$moveToTrash): ${e.message}")
            if (moveToTrash) {
                try {
                    consentRequester.createDeleteRequest(resolver, uris)
                } catch (fallbackEx: Exception) {
                    Log.w(TAG, "Fallback delete consent rejected for ${uris.size} URI(s): ${fallbackEx.message}")
                    null
                }
            } else {
                null
            }
        }
    }

    private suspend fun tryWritableLocalFallback(item: FileItem, targetUri: Uri): FileDeletionOutcome {
        val kind = if (isTypedMediaStoreUri(targetUri)) DeletionProviderKind.MEDIA_STORE_MEDIA else DeletionProviderKind.MEDIA_STORE_FILE
        val path = item.path
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (!file.exists()) {
                return FileDeletionOutcome(
                    item = item,
                    providerKind = kind,
                    status = DeletionStatus.ALREADY_MISSING,
                    reason = "File was already deleted or moved externally.",
                    verifiedAbsent = true,
                    resolvedUri = targetUri
                )
            }
            if (file.canWrite() || hasAllFilesAccessProvider()) {
                val removed = runCatching { file.delete() }.getOrDefault(false)
                if (removed && !file.exists()) {
                    runCatching { resolver.delete(targetUri, null, null) }
                    return FileDeletionOutcome(
                        item = item,
                        providerKind = kind,
                        status = DeletionStatus.DELETED,
                        verifiedAbsent = true,
                        resolvedUri = targetUri,
                        recoveredBytes = item.sizeBytes
                    )
                }
            }
        }
        val isApk = item.extension.equals("apk", ignoreCase = true) || item.category == FileCategory.APK
        val reason = when {
            isApk -> "Android does not include APK files in MediaStore batch deletion approval."
            kind == DeletionProviderKind.MEDIA_STORE_FILE -> "Android Scoped Storage requires folder access or All Files Access to delete this ${item.extension.uppercase().ifBlank { "non-media" }} file."
            else -> "Android declined to create a deletion approval dialog for this file."
        }
        val action = if (isApk || kind == DeletionProviderKind.MEDIA_STORE_FILE) {
            "Grant All Files Access in Settings, select its folder via SAF, or delete it from the Files app."
        } else {
            "Retry deletion or remove this file from its source app."
        }
        return FileDeletionOutcome(
            item = item,
            providerKind = kind,
            status = DeletionStatus.NEEDS_PERMISSION,
            reason = reason,
            requiredAction = action,
            canRetry = true,
            resolvedUri = targetUri
        )
    }

    /**
     * Resolves a generic `content://media/.../file/<id>` URI to its typed collection URI
     * (`Images.Media`, `Video.Media`, `Audio.Media`, or `Downloads` on API 29+) when possible.
     */
    private fun resolveTypedMediaStoreUri(item: FileItem): Uri {
        val uri = item.uri
        if (isTypedMediaStoreUri(uri)) return uri
        if (uri.authority != MediaStore.AUTHORITY) return uri

        val rowId = item.mediaStoreId ?: runCatching { ContentUris.parseId(uri) }.getOrNull() ?: return uri
        val mediaType = queryMediaTypeForFileUri(uri)
        return when (mediaType) {
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE ->
                ContentUris.withAppendedId(imagesCollection(), rowId)
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO ->
                ContentUris.withAppendedId(videoCollection(), rowId)
            MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO ->
                ContentUris.withAppendedId(audioCollection(), rowId)
            else -> {
                // Fallback to declared category ONLY if row exists in that typed collection
                val candidate = when (item.category) {
                    FileCategory.IMAGE -> ContentUris.withAppendedId(imagesCollection(), rowId)
                    FileCategory.VIDEO -> ContentUris.withAppendedId(videoCollection(), rowId)
                    FileCategory.AUDIO -> ContentUris.withAppendedId(audioCollection(), rowId)
                    else -> null
                }
                if (candidate != null && queryMediaStoreRowState(candidate) != MediaStoreRowState.NOT_FOUND) {
                    candidate
                } else {
                    uri
                }
            }
        }
    }

    private fun queryMediaTypeForFileUri(uri: Uri): Int? {
        return try {
            resolver.query(
                uri,
                arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val col = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
                if (col >= 0) cursor.getInt(col) else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query MEDIA_TYPE for $uri: ${e.message}")
            null
        }
    }

    private fun lookupMediaStoreUriForPath(path: String, category: FileCategory): Uri? {
        val collection = when (category) {
            FileCategory.IMAGE -> imagesCollection()
            FileCategory.VIDEO -> videoCollection()
            FileCategory.AUDIO -> audioCollection()
            else -> filesCollection()
        }
        return try {
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DATA} = ?",
                arrayOf(path),
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                if (idCol >= 0) ContentUris.withAppendedId(collection, cursor.getLong(idCol)) else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to look up MediaStore URI for $path: ${e.message}")
            null
        }
    }

    private enum class MediaStoreRowState {
        EXISTS_ACTIVE,
        EXISTS_TRASHED,
        NOT_FOUND,
        UNKNOWN
    }

    private fun queryMediaStoreRowState(uri: Uri): MediaStoreRowState {
        val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_TRASHED)
        } else {
            arrayOf(MediaStore.MediaColumns._ID)
        }
        return try {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use MediaStoreRowState.NOT_FOUND
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val trashedCol = cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                    if (trashedCol >= 0 && cursor.getInt(trashedCol) == 1) {
                        return@use MediaStoreRowState.EXISTS_TRASHED
                    }
                }
                MediaStoreRowState.EXISTS_ACTIVE
            } ?: MediaStoreRowState.NOT_FOUND
        } catch (e: FileNotFoundException) {
            MediaStoreRowState.NOT_FOUND
        } catch (e: IllegalArgumentException) {
            MediaStoreRowState.NOT_FOUND
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException querying MediaStore row state for $uri: ${e.message}")
            MediaStoreRowState.UNKNOWN
        } catch (e: Exception) {
            Log.w(TAG, "Error querying MediaStore row state for $uri: ${e.message}")
            MediaStoreRowState.UNKNOWN
        }
    }

    private fun safDocumentExists(uri: Uri): Boolean {
        return try {
            val docExists = resolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )?.use { cursor -> cursor.moveToFirst() }
            if (docExists != null) return docExists
            DocumentFile.fromSingleUri(context, uri)?.exists() ?: false
        } catch (e: FileNotFoundException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException checking SAF existence for $uri: ${e.message}")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Error checking SAF existence for $uri: ${e.message}")
            false
        }
    }

    private fun queryDocumentFlags(uri: Uri): Int? {
        return try {
            resolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val col = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                if (col >= 0) cursor.getInt(col) else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query document flags for $uri: ${e.message}")
            null
        }
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun isTypedMediaStoreUri(uri: Uri): Boolean {
        if (uri.authority != MediaStore.AUTHORITY) return false
        val segs = uri.pathSegments.map { it.lowercase() }
        return segs.contains("images") || segs.contains("video") || segs.contains("audio")
    }

    private fun isDocumentProviderUri(uri: Uri): Boolean {
        return try {
            DocumentsContract.isDocumentUri(context, uri) ||
                DocumentsContract.isTreeUri(uri) ||
                uri.authority?.contains("documents", ignoreCase = true) == true
        } catch (e: Exception) {
            Log.w(TAG, "Error checking document URI status for $uri: ${e.message}")
            false
        }
    }

    private fun imagesCollection(): Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }

    private fun videoCollection(): Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }

    private fun audioCollection(): Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    private fun filesCollection(): Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Files.getContentUri("external")
    }

    companion object {
        private const val TAG = "FileDeletionManager"
        private val MEDIA_STORE_SOURCES = setOf(
            FileSource.MEDIA_STORE_IMAGE,
            FileSource.MEDIA_STORE_VIDEO,
            FileSource.MEDIA_STORE_AUDIO,
            FileSource.MEDIA_STORE_FILE
        )

        /**
         * Merges an initial batch result with verified outcomes returned from Android's consent dialog.
         */
        fun mergeConsentOutcomes(
            previous: DeletionBatchResult,
            batchItems: List<FileItem>,
            verifiedConsentOutcomes: List<FileDeletionOutcome>,
            remainingBatches: List<PendingConsentBatch>
        ): DeletionBatchResult {
            val replacedKeys = batchItems.map { it.uri.toString() }.toSet()
            val kept = previous.outcomes.filterNot { it.item.uri.toString() in replacedKeys }
            val merged = kept + verifiedConsentOutcomes
            return DeletionBatchResult(
                outcomes = merged,
                pendingConsentBatches = remainingBatches,
                totalRequested = previous.totalRequested,
                isCancelled = verifiedConsentOutcomes.all { it.status == DeletionStatus.CANCELLED } &&
                    kept.none { it.isVerifiedRemoved || it.status == DeletionStatus.TRASHED }
            )
        }

        fun formatProviderBadge(outcome: FileDeletionOutcome): String {
            return "${outcome.fileTypeLabel} • ${outcome.providerKind.label}"
        }
    }
}
