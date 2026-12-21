package com.example.securegallery.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.securegallery.domain.model.DateSource
import com.example.securegallery.domain.model.IntruderLog
import com.example.securegallery.domain.model.VaultAlbum
import com.example.securegallery.domain.model.VaultItem
import com.example.securegallery.domain.model.VaultTier

@Entity(tableName = "vault_albums")
data class VaultAlbumEntity(
    @PrimaryKey
    @ColumnInfo(name = "album_id")
    val albumId: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

@Entity(
    tableName = "vault_items",
    indices = [
        Index(value = ["vault_album_id"]),
        Index(value = ["effective_date"]),
        Index(value = ["vault_tier"])
    ]
)
data class VaultItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "vault_id")
    val vaultId: String,
    @ColumnInfo(name = "vault_album_id")
    val vaultAlbumId: String,
    @ColumnInfo(name = "vault_tier", defaultValue = "'REAL'")
    val vaultTier: String = VaultTier.REAL.name,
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
    @ColumnInfo(name = "encrypted_file_path")
    val encryptedFilePath: String,
    @ColumnInfo(name = "locked_at")
    val lockedAt: Long,
    @ColumnInfo(name = "is_intruder_log", defaultValue = "0")
    val isIntruderLog: Boolean = false
)

@Entity(
    tableName = "intruder_logs",
    indices = [
        Index(value = ["timestamp"])
    ]
)
data class IntruderLogEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "timestamp")
    val timestamp: Long,
    @ColumnInfo(name = "attempt_count")
    val attemptCount: Int,
    @ColumnInfo(name = "auth_type")
    val authType: String,
    @ColumnInfo(name = "encrypted_photo_path")
    val encryptedPhotoPath: String?,
    @ColumnInfo(name = "latitude")
    val latitude: Double?,
    @ColumnInfo(name = "longitude")
    val longitude: Double?
)

data class VaultAlbumSummaryTuple(
    @ColumnInfo(name = "album_id") val albumId: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "cover_vault_id") val coverVaultId: String?
)

fun VaultAlbumSummaryTuple.toDomain(): VaultAlbum = VaultAlbum(
    albumId = albumId,
    displayName = displayName,
    createdAt = createdAt,
    itemCount = itemCount,
    coverVaultId = coverVaultId
)

fun VaultItemEntity.toDomain(): VaultItem = VaultItem(
    vaultId = vaultId,
    vaultAlbumId = vaultAlbumId,
    vaultTier = runCatching { VaultTier.valueOf(vaultTier) }.getOrDefault(VaultTier.REAL),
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
    encryptedFilePath = encryptedFilePath,
    lockedAt = lockedAt,
    isIntruderLog = isIntruderLog
)

fun IntruderLogEntity.toDomain(): IntruderLog = IntruderLog(
    id = id,
    timestamp = timestamp,
    attemptCount = attemptCount,
    authType = authType,
    encryptedPhotoPath = encryptedPhotoPath,
    latitude = latitude,
    longitude = longitude
)

