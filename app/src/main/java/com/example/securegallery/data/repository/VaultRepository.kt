package com.example.securegallery.data.repository

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.database.dao.VaultDao
import com.example.securegallery.core.database.entity.VaultAlbumEntity
import com.example.securegallery.core.database.entity.VaultItemEntity
import com.example.securegallery.core.database.entity.toDomain
import com.example.securegallery.core.security.VaultCryptoManager
import com.example.securegallery.core.utils.Sha256Utils
import com.example.securegallery.data.worker.MediaSyncWorker
import com.example.securegallery.domain.model.IntruderLog
import com.example.securegallery.domain.model.MediaItem
import com.example.securegallery.domain.model.VaultAlbum
import com.example.securegallery.domain.model.VaultItem
import com.example.securegallery.domain.model.VaultTier
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class PendingLockResult(
    val stagedVaultIds: List<String>,
    val stagedOriginalIds: List<Long>,
    val deleteIntentSender: IntentSender?,
    val deletedImmediately: Boolean
)

/**
 * Coordinates truly secure album locking:
 * 1. Save original metadata (date, time, GPS, path, filename, MIME) in Room.
 * 2. Encrypt raw file bytes directly into private storage (`filesDir/vault/`) via Tink StreamingAead
 *    (zero re-encoding, so EXIF stays intact inside the encrypted blob).
 * 3. Only *after* encryption succeeds, request Scoped Storage deletion of the original.
 * 4. If user cancels deletion, roll back cleanly (remove `.enc` file + vault DB row).
 * 5. Unlock restores raw bytes to MediaStore with original path/name/timestamps and verifies SHA-256.
 */
@Singleton
class VaultRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vaultDao: VaultDao,
    private val mediaDao: MediaDao,
    private val cryptoManager: VaultCryptoManager
) {

    fun observeVaultAlbums(): Flow<List<VaultAlbum>> =
        vaultDao.observeVaultAlbums().map { list -> list.map { it.toDomain() } }

    fun observeVaultItems(albumId: String): Flow<List<VaultItem>> =
        vaultDao.observeItemsInAlbum(albumId).map { list -> list.map { it.toDomain() } }

    fun observeAllVaultItems(): Flow<List<VaultItem>> =
        vaultDao.observeAllVaultItems().map { list -> list.map { it.toDomain() } }

    fun observeVaultItemsByTier(tier: VaultTier): Flow<List<VaultItem>> =
        vaultDao.observeItemsByTier(tier.name).map { list -> list.map { it.toDomain() } }

    fun observeVaultItemCount(): Flow<Int> = vaultDao.observeVaultItemCount()

    fun observeIntruderLogs(): Flow<List<IntruderLog>> =
        vaultDao.observeIntruderLogs().map { list -> list.map { it.toDomain() } }

    suspend fun deleteIntruderLog(log: IntruderLog) = withContext(Dispatchers.IO) {
        log.encryptedPhotoPath?.let { path ->
            cryptoManager.deleteEncryptedFile("intruder_${log.id}", path)
        }
        vaultDao.deleteIntruderLog(log.id)
    }

    suspend fun clearAllIntruderLogs(logs: List<IntruderLog>) = withContext(Dispatchers.IO) {
        for (log in logs) {
            log.encryptedPhotoPath?.let { path ->
                cryptoManager.deleteEncryptedFile("intruder_${log.id}", path)
            }
        }
        vaultDao.clearIntruderLogs()
    }

    suspend fun ensureDefaultAlbum(): VaultAlbumEntity = withContext(Dispatchers.IO) {
        val existing = vaultDao.getAlbumById(DEFAULT_ALBUM_ID)
        if (existing != null) return@withContext existing

        val defaultAlbum = VaultAlbumEntity(
            albumId = DEFAULT_ALBUM_ID,
            displayName = "Private Vault",
            createdAt = System.currentTimeMillis()
        )
        vaultDao.insertAlbum(defaultAlbum)
        defaultAlbum
    }

    suspend fun createVaultAlbum(name: String): String = withContext(Dispatchers.IO) {
        val albumId = UUID.randomUUID().toString()
        vaultDao.insertAlbum(
            VaultAlbumEntity(
                albumId = albumId,
                displayName = name.trim().ifEmpty { "Locked Album" },
                createdAt = System.currentTimeMillis()
            )
        )
        albumId
    }

    /**
     * Stages items into the encrypted vault, then prepares the OS-required delete request
     * to remove originals from the public gallery.
     */
    suspend fun stageLockItems(
        items: List<MediaItem>,
        targetVaultAlbumId: String? = null,
        hasMediaLocationPermission: Boolean,
        vaultTier: VaultTier = VaultTier.REAL
    ): PendingLockResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext PendingLockResult(emptyList(), emptyList(), null, true)
        }

        val albumId = targetVaultAlbumId ?: ensureDefaultAlbum().albumId
        val resolver = context.contentResolver
        val stagedVaultIds = mutableListOf<String>()
        val stagedOriginalIds = mutableListOf<Long>()
        val originalUris = mutableListOf<Uri>()

        try {
            for (item in items) {
                val originalUri = Uri.parse(item.uri)
                // Preserve GPS bytes inside the encrypted raw file when permission is granted.
                val readUri = if (!item.isVideo && hasMediaLocationPermission) {
                    runCatching { MediaStore.setRequireOriginal(originalUri) }.getOrDefault(originalUri)
                } else {
                    originalUri
                }

                val vaultId = UUID.randomUUID().toString()
                val encryptedResult = resolver.openInputStream(readUri)?.use { inputStream ->
                    cryptoManager.encryptToVault(vaultId, inputStream)
                } ?: throw IllegalStateException("Unable to open input stream for ${item.displayName}")

                val fallbackPath = if (item.isVideo) {
                    "${Environment.DIRECTORY_MOVIES}/Restored/"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/Restored/"
                }

                val entity = VaultItemEntity(
                    vaultId = vaultId,
                    vaultAlbumId = albumId,
                    vaultTier = vaultTier.name,
                    originalMediaId = item.id,
                    originalAlbumName = item.bucketName,
                    originalRelativePath = item.relativePath?.takeIf { it.isNotBlank() } ?: fallbackPath,
                    originalDisplayName = item.displayName,
                    mimeType = item.mimeType,
                    isVideo = item.isVideo,
                    durationMs = item.durationMs,
                    width = item.width,
                    height = item.height,
                    sizeBytes = encryptedResult.plaintextSizeBytes,
                    sha256 = encryptedResult.sha256,
                    originalDateTaken = item.dateTaken,
                    originalDateModified = item.dateModified,
                    effectiveDate = item.effectiveDate,
                    dateSource = item.dateSource.name,
                    latitude = item.latitude,
                    longitude = item.longitude,
                    encryptedFilePath = encryptedResult.encryptedFile.absolutePath,
                    lockedAt = System.currentTimeMillis()
                )

                vaultDao.insertItem(entity)
                stagedVaultIds.add(vaultId)
                stagedOriginalIds.add(item.id)
                originalUris.add(originalUri)
            }
        } catch (t: Throwable) {
            rollbackStagedLock(stagedVaultIds)
            throw t
        }

        // Now ask MediaStore to delete the originals safely.
        return@withContext if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val existingUris = originalUris.filter { uri ->
                runCatching {
                    resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)
                        ?.use { it.moveToFirst() } == true
                }.getOrDefault(false)
            }
            if (existingUris.isEmpty()) {
                confirmLockCompleted(stagedOriginalIds)
                return@withContext PendingLockResult(
                    stagedVaultIds = stagedVaultIds,
                    stagedOriginalIds = stagedOriginalIds,
                    deleteIntentSender = null,
                    deletedImmediately = true
                )
            }
            val pendingIntent = runCatching {
                MediaStore.createDeleteRequest(resolver, existingUris)
            }.getOrNull()
            if (pendingIntent == null) {
                rollbackStagedLock(stagedVaultIds)
                throw IllegalStateException("Could not request removal of original file.")
            }
            PendingLockResult(
                stagedVaultIds = stagedVaultIds,
                stagedOriginalIds = stagedOriginalIds,
                deleteIntentSender = pendingIntent.intentSender,
                deletedImmediately = false
            )
        } else {
            try {
                for (uri in originalUris) {
                    resolver.delete(uri, null, null)
                }
                mediaDao.deleteByIds(stagedOriginalIds)
                PendingLockResult(
                    stagedVaultIds = stagedVaultIds,
                    stagedOriginalIds = stagedOriginalIds,
                    deleteIntentSender = null,
                    deletedImmediately = true
                )
            } catch (rse: RecoverableSecurityException) {
                PendingLockResult(
                    stagedVaultIds = stagedVaultIds,
                    stagedOriginalIds = stagedOriginalIds,
                    deleteIntentSender = rse.userAction.actionIntent.intentSender,
                    deletedImmediately = false
                )
            }
        }
    }

    /**
     * Call after the user confirms the OS delete dialog for [PendingLockResult].
     */
    suspend fun confirmLockCompleted(originalMediaIds: List<Long>) = withContext(Dispatchers.IO) {
        if (originalMediaIds.isNotEmpty()) {
            mediaDao.deleteByIds(originalMediaIds)
        }
    }

    /**
     * Call if the user cancels the OS delete dialog so originals stay in gallery and no
     * duplicate encrypted copies remain in the vault.
     */
    suspend fun rollbackStagedLock(stagedVaultIds: List<String>) = withContext(Dispatchers.IO) {
        if (stagedVaultIds.isEmpty()) return@withContext
        val entities = vaultDao.getItemsByIds(stagedVaultIds)
        for (entity in entities) {
            cryptoManager.deleteEncryptedFile(entity.vaultId, entity.encryptedFilePath)
        }
        vaultDao.deleteItems(stagedVaultIds)
    }

    /**
     * Decrypts and restores locked items to the public gallery with original filename,
     * relative path, MIME type, and timestamp metadata. Verifies SHA-256 before deleting
     * the encrypted vault copy.
     */
    suspend fun unlockAndRestore(items: List<VaultItem>): Int = withContext(Dispatchers.IO) {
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
                ?: throw IllegalStateException("Failed to create MediaStore entry for ${item.originalDisplayName}")

            try {
                val (restoredBytes, sha256) = cryptoManager.openDecryptingStream(
                    vaultId = item.vaultId,
                    encryptedFilePath = item.encryptedFilePath
                ).use { decryptStream ->
                    resolver.openOutputStream(insertedUri)?.use { outputStream ->
                        Sha256Utils.copyAndDigest(decryptStream, outputStream)
                    } ?: throw IllegalStateException("Failed to open output stream for $insertedUri")
                }

                if (sha256 != item.sha256 || restoredBytes != item.sizeBytes) {
                    throw IllegalStateException("Integrity check failed while restoring ${item.originalDisplayName}")
                }

                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                    item.originalDateTaken?.let { put(MediaStore.MediaColumns.DATE_TAKEN, it) }
                    put(MediaStore.MediaColumns.DATE_MODIFIED, item.originalDateModified / 1000L)
                }
                resolver.update(insertedUri, publishValues, null, null)

                // Remove vault copy only after verified restore.
                cryptoManager.deleteEncryptedFile(item.vaultId, item.encryptedFilePath)
                vaultDao.deleteItem(item.vaultId)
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

    suspend fun getVaultItemById(vaultId: String): VaultItem? =
        vaultDao.getItemById(vaultId)?.toDomain()

    suspend fun getVaultItemsByIds(vaultIds: List<String>): List<VaultItem> =
        vaultDao.getItemsByIds(vaultIds).map { it.toDomain() }

    /**
     * Permanently deletes encrypted vault items from disk and Room.
     */
    suspend fun deleteVaultItems(items: List<VaultItem>): Int = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext 0
        for (item in items) {
            cryptoManager.deleteEncryptedFile(item.vaultId, item.encryptedFilePath)
        }
        vaultDao.deleteItems(items.map { it.vaultId })
        items.size
    }

    companion object {
        const val DEFAULT_ALBUM_ID = "default_private_vault"
    }
}

