package com.example.securegallery.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.securegallery.domain.model.BinItem
import com.example.securegallery.domain.model.DateSource

@Entity(
    tableName = "bin_items",
    indices = [
        Index(value = ["deleted_at"]),
        Index(value = ["expires_at"])
    ]
)
data class BinItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "bin_id")
    val binId: String,
    @ColumnInfo(name = "original_media_id")
    val originalMediaId: Long,
    @ColumnInfo(name = "original_album_name")
    val originalAlbumName: String,
    @ColumnInfo(name = "original_relative_path")
    val originalRelativePath: String,
    @ColumnInfo(name = "original_display_name")
    val originalDisplayName: String,
    @ColumnInfo(name = "mime_type")
    val mimeType: String,
    @ColumnInfo(name = "is_video")
    val isVideo: Boolean,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long?,
    @ColumnInfo(name = "width")
    val width: Int,
    @ColumnInfo(name = "height")
    val height: Int,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,
    @ColumnInfo(name = "sha256")
    val sha256: String,
    @ColumnInfo(name = "original_date_taken")
    val originalDateTaken: Long?,
    @ColumnInfo(name = "original_date_modified")
    val originalDateModified: Long,
    @ColumnInfo(name = "effective_date")
    val effectiveDate: Long,
    @ColumnInfo(name = "date_source")
    val dateSource: String,
    @ColumnInfo(name = "latitude")
    val latitude: Double?,
    @ColumnInfo(name = "longitude")
    val longitude: Double?,
    @ColumnInfo(name = "stored_file_path")
    val storedFilePath: String,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long,
    @ColumnInfo(name = "expires_at")
    val expiresAt: Long
)

fun BinItemEntity.toDomain(): BinItem = BinItem(
    binId = binId,
    originalMediaId = originalMediaId,
    originalAlbumName = originalAlbumName,
    originalRelativePath = originalRelativePath,
    originalDisplayName = originalDisplayName,
    mimeType = mimeType,
    isVideo = isVideo,
    durationMs = durationMs,
    width = width,
    height = height,
    sizeBytes = sizeBytes,
    sha256 = sha256,
    originalDateTaken = originalDateTaken,
    originalDateModified = originalDateModified,
    effectiveDate = effectiveDate,
    dateSource = runCatching { DateSource.valueOf(dateSource) }.getOrDefault(DateSource.DATE_MODIFIED),
    latitude = latitude,
    longitude = longitude,
    storedFilePath = storedFilePath,
    deletedAt = deletedAt,
    expiresAt = expiresAt
)

