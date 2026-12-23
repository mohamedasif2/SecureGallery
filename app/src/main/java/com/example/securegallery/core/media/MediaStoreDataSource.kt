package com.example.securegallery.core.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import com.example.securegallery.core.database.entity.MediaItemEntity
import com.example.securegallery.domain.model.SystemTrashItem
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

    /**
     * Queries the shared Android 11+ system Trash (synced with Google Photos, Samsung Gallery, etc.).
     * Returns empty list on Android 10 (where app-private bin is used as fallback).
     */
    fun queryTrashedMedia(): List<SystemTrashItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val result = mutableListOf<SystemTrashItem>()
        result.addAll(queryTrashedCollection(isVideo = false))
        result.addAll(queryTrashedCollection(isVideo = true))
        return result.sortedByDescending { it.dateExpiresMs }
    }

    private fun queryTrashedCollection(isVideo: Boolean): List<SystemTrashItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_EXPIRES
        )
        if (isVideo) projection.add(MediaStore.Video.VideoColumns.DURATION)

        val queryArgs = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            putStringArray(
                android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS,
                arrayOf(MediaStore.MediaColumns.DATE_EXPIRES)
            )
            putInt(
                android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION,
                android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
            )
        }

        val items = mutableListOf<SystemTrashItem>()
        runCatching {
            context.contentResolver.query(
                collection,
                projection.toTypedArray(),
                queryArgs,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val expiresCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)
                val durationCol = if (isVideo) cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val expiresSec = if (expiresCol >= 0 && !cursor.isNull(expiresCol)) {
                        cursor.getLong(expiresCol)
                    } else {
                        (System.currentTimeMillis() / 1000L) + 30L * 24L * 60L * 60L
                    }
                    items.add(
                        SystemTrashItem(
                            id = id,
                            uri = uri.toString(),
                            displayName = cursor.getString(nameCol).orEmpty(),
                            mimeType = cursor.getString(mimeCol) ?: if (isVideo) "video/*" else "image/*",
                            isVideo = isVideo,
                            durationMs = if (durationCol >= 0 && !cursor.isNull(durationCol)) cursor.getLong(durationCol) else null,
                            sizeBytes = cursor.getLong(sizeCol),
                            dateExpiresMs = expiresSec * 1000L
                        )
                    )
                }
            }
        }
        return items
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

        val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val args = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_EXCLUDE)
                putStringArray(
                    android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS,
                    arrayOf(MediaStore.MediaColumns.DATE_MODIFIED)
                )
                putInt(
                    android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION,
                    android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                )
            }
            context.contentResolver.query(collection, projection.toTypedArray(), args, null)
        } else {
            context.contentResolver.query(collection, projection.toTypedArray(), null, null, sortOrder)
        }

        cursor?.use { cursor ->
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

