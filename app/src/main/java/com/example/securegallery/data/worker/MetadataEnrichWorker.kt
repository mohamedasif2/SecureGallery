package com.example.securegallery.data.worker

import android.content.Context
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.media.DateResolver
import com.example.securegallery.core.media.ExifMetadataExtractor
import com.example.securegallery.core.utils.PermissionManager
import com.example.securegallery.domain.model.MediaPermissionLevel
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Processes photos in Room that haven't been EXIF-scanned yet in small batches so
 * GPS coordinates and EXIF DateTimeOriginal are cached locally for instant scrolling & sorting.
 */
@HiltWorker
class MetadataEnrichWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val mediaDao: MediaDao,
    private val exifMetadataExtractor: ExifMetadataExtractor
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val permissionState = PermissionManager.checkState(applicationContext)
        if (permissionState.mediaLevel == MediaPermissionLevel.DENIED) {
            return@withContext Result.success()
        }

        val resolver = applicationContext.contentResolver
        try {
            while (!isStopped) {
                val batch = mediaDao.getUnscannedExifBatch(BATCH_SIZE)
                if (batch.isEmpty()) break

                for (item in batch) {
                    if (isStopped) break
                    val metadata = exifMetadataExtractor.extract(
                        contentResolver = resolver,
                        uri = Uri.parse(item.uri),
                        isVideo = item.isVideo,
                        hasMediaLocationPermission = permissionState.hasMediaLocation
                    )

                    val resolved = DateResolver.resolve(
                        dateTakenMs = item.dateTaken,
                        exifDateTimeOriginalMs = metadata.dateTimeOriginalMs,
                        displayName = item.displayName,
                        dateModifiedMs = item.dateModified
                    )

                    mediaDao.updateExifMetadata(
                        id = item.id,
                        exifDateOriginal = metadata.dateTimeOriginalMs,
                        effectiveDate = resolved.epochMillis,
                        dateSource = resolved.source.name,
                        latitude = metadata.latitude,
                        longitude = metadata.longitude
                    )
                }
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "media_exif_enrich_work"
        private const val BATCH_SIZE = 150

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<MetadataEnrichWorker>().build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}

