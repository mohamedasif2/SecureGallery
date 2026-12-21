package com.example.securegallery.core.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.example.securegallery.core.database.entity.MediaItemEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Read-only wrapper around Android MediaStore for images and videos.
 * Never edits, re-saves, or compresses original media files.
 */
@Singleton
class MediaStoreDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun queryAllMedia(): List<MediaItemEntity> {
        val result = ArrayList<MediaItemEntity>(1024)
        result.addAll(queryCollection(isVideo = false))
        result.addAll(queryCollection(isVideo = true))
        return result
    }

    private fun queryCollection(isVideo: Boolean): List<MediaItemEntity> {
        val collection: Uri = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_MODIFIED
        )
        if (isVideo) {
            projection.add(MediaStore.Video.VideoColumns.DURATION)
        }

        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        val items = mutableListOf<MediaItemEntity>()

        context.contentResolver.query(
            collection,
            projection.toTypedArray(),
            null,
            null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val relPathCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val dateTakenCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val dateModifiedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val durationCol = if (isVideo) {
                cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val contentUri = ContentUris.withAppendedId(collection, id)
                val displayName = cursor.getString(nameCol).orEmpty()
                val bucketId = cursor.getString(bucketIdCol) ?: "unknown"
                val bucketName = cursor.getString(bucketNameCol)?.takeIf { it.isNotBlank() } ?: "Other"
                val relativePath = cursor.getString(relPathCol)
                val mimeType = cursor.getString(mimeCol) ?: if (isVideo) "video/*" else "image/*"
                val sizeBytes = cursor.getLong(sizeCol)
                val width = cursor.getInt(widthCol)
                val height = cursor.getInt(heightCol)

                val rawDateTaken = if (!cursor.isNull(dateTakenCol)) cursor.getLong(dateTakenCol) else null
                val validDateTaken = rawDateTaken?.takeIf { it > 0L }
                // MediaStore DATE_MODIFIED is stored in seconds; convert to milliseconds.
                val dateModifiedMs = cursor.getLong(dateModifiedCol) * 1000L
                val durationMs = if (durationCol >= 0 && !cursor.isNull(durationCol)) {
                    cursor.getLong(durationCol)
                } else {
                    null
                }

                // Initial fast resolution (DATE_TAKEN -> Filename -> DATE_MODIFIED).
                // MetadataEnrichWorker refines this with EXIF DateTimeOriginal + GPS.
                val resolved = DateResolver.resolve(
                    dateTakenMs = validDateTaken,
                    exifDateTimeOriginalMs = null,
                    displayName = displayName,
                    dateModifiedMs = dateModifiedMs
                )

                items.add(
                    MediaItemEntity(
                        id = id,
                        uri = contentUri.toString(),
                        bucketId = bucketId,
                        bucketName = bucketName,
                        displayName = displayName,
                        relativePath = relativePath,
                        mimeType = mimeType,
                        isVideo = isVideo,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                        width = width,
                        height = height,
                        dateTaken = validDateTaken,
                        dateModified = dateModifiedMs,
                        exifDateTimeOriginal = null,
                        effectiveDate = resolved.epochMillis,
                        dateSource = resolved.source.name,
                        latitude = null,
                        longitude = null,
                        exifScanned = isVideo // Videos skip ExifInterface scan
                    )
                )
            }
        }

        return items
    }
}

