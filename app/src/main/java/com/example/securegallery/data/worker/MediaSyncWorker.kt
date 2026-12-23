package com.example.securegallery.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.securegallery.core.database.dao.CustomAlbumDao
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.media.MediaStoreDataSource
import com.example.securegallery.core.utils.PermissionManager
import com.example.securegallery.data.repository.BinRepository
import com.example.securegallery.domain.model.MediaPermissionLevel
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Fast initial index from MediaStore into Room using DATE_TAKEN -> Filename -> DATE_MODIFIED.
 * Once committed, triggers [MetadataEnrichWorker] to parse EXIF DateTimeOriginal & GPS in batches.
 */
@HiltWorker
class MediaSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val mediaStoreDataSource: MediaStoreDataSource,
    private val mediaDao: MediaDao,
    private val customAlbumDao: CustomAlbumDao,
    private val binRepository: BinRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val permissionState = PermissionManager.checkState(applicationContext)
        if (permissionState.mediaLevel == MediaPermissionLevel.DENIED) {
            return@withContext Result.success()
        }

        try {
            // Auto-purge bin items older than 30 days.
            binRepository.purgeExpired()

            val currentMedia = mediaStoreDataSource.queryAllMedia()
            val currentIds = currentMedia.mapTo(HashSet(currentMedia.size)) { it.id }
            val existingIds = mediaDao.getAllIds()
            val deletedIds = existingIds.filterNot { it in currentIds }

            mediaDao.syncMediaSnapshot(items = currentMedia, deletedIds = deletedIds)
            if (deletedIds.isNotEmpty()) {
                deletedIds.chunked(500).forEach { chunk ->
                    customAlbumDao.removeDeletedMediaFromAllAlbums(chunk)
                }
            }

            // Propagate renames / album moves for existing items without resetting EXIF flags.
            val existingSet = existingIds.toHashSet()
            for (item in currentMedia) {
                if (item.id in existingSet) {
                    mediaDao.updateMutableFields(
                        id = item.id,
                        uri = item.uri,
                        bucketId = item.bucketId,
                        bucketName = item.bucketName,
                        displayName = item.displayName,
                        relativePath = item.relativePath,
                        mimeType = item.mimeType,
                        sizeBytes = item.sizeBytes,
                        dateModified = item.dateModified
                    )
                }
            }

            // Queue batched EXIF/GPS enrichment without blocking the initial grid render.
            MetadataEnrichWorker.enqueue(applicationContext)
            Result.success()
        } catch (e: SecurityException) {
            Result.failure()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "media_store_sync_work"

        fun enqueue(context: Context, replace: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<MediaSyncWorker>().build()
            val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, policy, request)
        }
    }
}

