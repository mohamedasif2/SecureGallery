package com.example.securegallery.data.repository

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.securegallery.core.database.dao.BinDao
import com.example.securegallery.core.database.dao.CustomAlbumDao
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.database.entity.BinItemEntity
import com.example.securegallery.core.database.entity.toDomain
import com.example.securegallery.core.media.MediaStoreDataSource
import com.example.securegallery.core.utils.Sha256Utils
import com.example.securegallery.data.worker.MediaSyncWorker
import com.example.securegallery.domain.model.BinItem
import com.example.securegallery.domain.model.MediaItem
import com.example.securegallery.domain.model.SystemTrashItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class PendingBinResult(
    val stagedBinIds: List<String>,
    val stagedOriginalIds: List<Long>,
    val deleteIntentSender: IntentSender?,
    val deletedImmediately: Boolean
)

/**
 * 30-day Recycle Bin stored inside app-private `filesDir/bin/` (hidden from other apps
 * with `.nomedia`). Originals are only removed from MediaStore after staging succeeds,
 * and expired items are automatically purged after 30 days.
 */
@Singleton
class BinRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val binDao: BinDao,
    private val mediaDao: MediaDao,
    private val customAlbumDao: CustomAlbumDao,
    private val mediaStoreDataSource: MediaStoreDataSource
) {

    private val binDir: File by lazy {
        File(context.filesDir, BIN_DIRECTORY_NAME).apply {
            if (!exists()) mkdirs()
            val noMedia = File(this, ".nomedia")
            if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
        }
    }

    fun observeAllBinItems(): Flow<List<BinItem>> =
        binDao.observeAllBinItems().map { list -> list.map { it.toDomain() } }

    fun observeBinCount(): Flow<Int> = binDao.observeBinCount()

    /**
     * Reads the shared Android 11+ system Trash (Google Photos, Samsung Gallery, etc.).
     */
    suspend fun loadSystemTrashItems(): List<SystemTrashItem> = withContext(Dispatchers.IO) {
        mediaStoreDataSource.queryTrashedMedia()
    }

    /**
     * Creates a system restore request (untrash) for Android 11+ shared Bin items.
     */
    fun createSystemRestoreRequest(uris: List<Uri>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        return MediaStore.createTrashRequest(context.contentResolver, uris, false).intentSender
    }

    /**
     * Creates a permanent delete request for Android 11+ shared Bin items.
     */
    fun createSystemPermanentDeleteRequest(uris: List<Uri>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        return MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
    }

    suspend fun stageMoveToBin(
        items: List<MediaItem>,
        hasMediaLocationPermission: Boolean
    ): PendingBinResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext PendingBinResult(emptyList(), emptyList(), null, true)
        }

        val resolver = context.contentResolver
        val originalUris = items.map { Uri.parse(it.uri) }
        val originalIds = items.map { it.id }

        // On Android 11+ (API 30+), use the shared OS Trash so deleted items appear in
        // Google Photos Bin AND any other gallery app (and vice versa!).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Only pass URIs that still exist in MediaStore so createTrashRequest never throws.
            val existingPairs = originalUris.zip(originalIds).filter { (uri, _) ->
                runCatching {
                    resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)
                        ?.use { it.moveToFirst() } == true
                }.getOrDefault(false)
            }
            if (existingPairs.isEmpty()) {
                confirmMoveToBin(originalIds)
                return@withContext PendingBinResult(emptyList(), originalIds, null, true)
            }
            val pendingIntent = runCatching {
                MediaStore.createTrashRequest(resolver, existingPairs.map { it.first }, true)
            }.getOrNull() ?: return@withContext PendingBinResult(emptyList(), emptyList(), null, false)

            return@withContext PendingBinResult(
                stagedBinIds = emptyList(),
                stagedOriginalIds = existingPairs.map { it.second },
                deleteIntentSender = pendingIntent.intentSender,
                deletedImmediately = false
            )
        }

        // Android 10 (API 29) fallback: app-private 30-day Bin.
        val stagedBinIds = mutableListOf<String>()
        val stagedOriginalIds = mutableListOf<Long>()
        val now = System.currentTimeMillis()
        val expiresAt = now + RETENTION_MILLIS

        try {
            for (item in items) {
                val originalUri = Uri.parse(item.uri)
                val readUri = if (!item.isVideo && hasMediaLocationPermission) {
                    runCatching { MediaStore.setRequireOriginal(originalUri) }.getOrDefault(originalUri)
                } else {
                    originalUri
                }

                val binId = UUID.randomUUID().toString()
                val destFile = File(binDir, "$binId.bin")
                val (sizeBytes, sha256) = resolver.openInputStream(readUri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        Sha256Utils.copyAndDigest(input, output)
                    }
                } ?: throw IllegalStateException("Unable to read ${item.displayName}")

                val fallbackPath = if (item.isVideo) {
                    "${Environment.DIRECTORY_MOVIES}/Restored/"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/Restored/"
                }

                binDao.insertItem(
                    BinItemEntity(
                        binId = binId,
                        originalMediaId = item.id,
                        originalAlbumName = item.bucketName,
                        originalRelativePath = item.relativePath?.takeIf { it.isNotBlank() } ?: fallbackPath,
                        originalDisplayName = item.displayName,
                        mimeType = item.mimeType,
                        isVideo = item.isVideo,
                        durationMs = item.durationMs,
                        width = item.width,
                        height = item.height,
                        sizeBytes = sizeBytes,
                        sha256 = sha256,
                        originalDateTaken = item.dateTaken,
                        originalDateModified = item.dateModified,
                        effectiveDate = item.effectiveDate,
                        dateSource = item.dateSource.name,
                        latitude = item.latitude,
                        longitude = item.longitude,
                        storedFilePath = destFile.absolutePath,
                        deletedAt = now,
                        expiresAt = expiresAt
                    )
                )

                stagedBinIds.add(binId)
                stagedOriginalIds.add(item.id)
            }
        } catch (t: Throwable) {
            rollbackStagedBin(stagedBinIds)
            throw t
        }

        return@withContext try {
            for (uri in originalUris) {
                resolver.delete(uri, null, null)
            }
            mediaDao.deleteByIds(stagedOriginalIds)
            customAlbumDao.removeDeletedMediaFromAllAlbums(stagedOriginalIds)
            PendingBinResult(
                stagedBinIds = stagedBinIds,
                stagedOriginalIds = stagedOriginalIds,
                deleteIntentSender = null,
                deletedImmediately = true
            )
        } catch (rse: RecoverableSecurityException) {
            PendingBinResult(
                stagedBinIds = stagedBinIds,
                stagedOriginalIds = stagedOriginalIds,
                deleteIntentSender = rse.userAction.actionIntent.intentSender,
                deletedImmediately = false
            )
        }
    }

    suspend fun confirmMoveToBin(originalMediaIds: List<Long>) = withContext(Dispatchers.IO) {
        if (originalMediaIds.isNotEmpty()) {
            mediaDao.deleteByIds(originalMediaIds)
            customAlbumDao.removeDeletedMediaFromAllAlbums(originalMediaIds)
        }
    }

    suspend fun rollbackStagedBin(stagedBinIds: List<String>) = withContext(Dispatchers.IO) {
        if (stagedBinIds.isEmpty()) return@withContext
        val entities = binDao.getByIds(stagedBinIds)
        for (entity in entities) {
            runCatching { File(entity.storedFilePath).delete() }
        }
        binDao.deleteItems(stagedBinIds)
    }

    suspend fun restoreFromBin(items: List<BinItem>): Int = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var restoredCount = 0

        for (item in items) {
            val collection = if (item.isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, item.originalDisplayName)
                put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, item.originalRelativePath)
                item.originalDateTaken?.let { put(MediaStore.MediaColumns.DATE_TAKEN, it) }
                put(MediaStore.MediaColumns.DATE_MODIFIED, item.originalDateModified / 1000L)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val insertedUri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Failed to restore ${item.originalDisplayName}")

            try {
                val file = File(item.storedFilePath)
                val (restoredBytes, sha256) = FileInputStream(file).use { input ->
                    resolver.openOutputStream(insertedUri)?.use { output ->
                        Sha256Utils.copyAndDigest(input, output)
                    } ?: throw IllegalStateException("Unable to open output stream for $insertedUri")
                }

                if (sha256 != item.sha256 || restoredBytes != item.sizeBytes) {
                    throw IllegalStateException("Integrity check failed restoring ${item.originalDisplayName}")
                }

                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                    item.originalDateTaken?.let { put(MediaStore.MediaColumns.DATE_TAKEN, it) }
                    put(MediaStore.MediaColumns.DATE_MODIFIED, item.originalDateModified / 1000L)
                }
                resolver.update(insertedUri, publishValues, null, null)

                runCatching { file.delete() }
                binDao.deleteItem(item.binId)
                restoredCount++
            } catch (t: Throwable) {
                runCatching { resolver.delete(insertedUri, null, null) }
                throw t
            }
        }

        if (restoredCount > 0) {
            MediaSyncWorker.enqueue(context, replace = true)
        }
        restoredCount
    }

    suspend fun deletePermanently(items: List<BinItem>) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        for (item in items) {
            runCatching { File(item.storedFilePath).delete() }
        }
        binDao.deleteItems(items.map { it.binId })
    }

    suspend fun emptyBin() = withContext(Dispatchers.IO) {
        binDir.listFiles()?.forEach { file ->
            if (file.name != ".nomedia") runCatching { file.delete() }
        }
        binDao.deleteAll()
    }

    suspend fun purgeExpired(): Int = withContext(Dispatchers.IO) {
        val expired = binDao.getExpired(System.currentTimeMillis())
        if (expired.isEmpty()) return@withContext 0
        for (entity in expired) {
            runCatching { File(entity.storedFilePath).delete() }
        }
        binDao.deleteItems(expired.map { it.binId })
        expired.size
    }

    suspend fun getByIds(binIds: List<String>): List<BinItem> =
        binDao.getByIds(binIds).map { it.toDomain() }

    companion object {
        private const val BIN_DIRECTORY_NAME = "bin"
        const val RETENTION_DAYS = 30L
        const val RETENTION_MILLIS = RETENTION_DAYS * 24L * 60L * 60L * 1000L
    }
}

