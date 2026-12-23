package com.example.securegallery.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.securegallery.domain.model.DateSource
import com.example.securegallery.domain.model.MediaItem

@Entity(
    tableName = "media_items",
    indices = [
        Index(value = ["effective_date"]),
        Index(value = ["bucket_id"]),
        Index(value = ["exif_scanned"]),
        Index(value = ["is_video"])
    ]
)
data class MediaItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long,
    @ColumnInfo(name = "uri")
    val uri: String,
    @ColumnInfo(name = "bucket_id")
    val bucketId: String,
    @ColumnInfo(name = "bucket_name")
    val bucketName: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "relative_path")
    val relativePath: String?,
    @ColumnInfo(name = "mime_type")
    val mimeType: String,
    @ColumnInfo(name = "is_video")
    val isVideo: Boolean,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long?,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,
    @ColumnInfo(name = "width")
    val width: Int,
    @ColumnInfo(name = "height")
    val height: Int,
    @ColumnInfo(name = "date_taken")
    val dateTaken: Long?,
    @ColumnInfo(name = "date_modified")
    val dateModified: Long,
    @ColumnInfo(name = "exif_date_original")
    val exifDateTimeOriginal: Long?,
    @ColumnInfo(name = "effective_date")
    val effectiveDate: Long,
    @ColumnInfo(name = "date_source")
    val dateSource: String,
    @ColumnInfo(name = "latitude")
    val latitude: Double?,
    @ColumnInfo(name = "longitude")
    val longitude: Double?,
    @ColumnInfo(name = "exif_scanned")
    val exifScanned: Boolean = false,
    @ColumnInfo(name = "is_favorite", defaultValue = "0")
    val isFavorite: Boolean = false
)

fun MediaItemEntity.toDomain(): MediaItem = MediaItem(
    id = id,
    uri = uri,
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
    dateTaken = dateTaken,
    dateModified = dateModified,
    exifDateTimeOriginal = exifDateTimeOriginal,
    effectiveDate = effectiveDate,
    dateSource = runCatching { DateSource.valueOf(dateSource) }.getOrDefault(DateSource.DATE_MODIFIED),
    latitude = latitude,
    longitude = longitude,
    exifScanned = exifScanned,
    isFavorite = isFavorite
)

