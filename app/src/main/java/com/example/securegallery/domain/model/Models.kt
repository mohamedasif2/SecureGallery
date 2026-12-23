package com.example.securegallery.domain.model

/**
 * Tracks which source produced [MediaItem.effectiveDate] following the strict fallback order:
 * DATE_TAKEN -> EXIF DateTimeOriginal -> Filename date -> DATE_MODIFIED.
 */
enum class DateSource(val label: String) {
    DATE_TAKEN("MediaStore DATE_TAKEN"),
    EXIF("EXIF DateTimeOriginal"),
    FILENAME("Filename"),
    DATE_MODIFIED("DATE_MODIFIED")
}

data class MediaItem(
    val id: Long,
    val uri: String,
    val bucketId: String,
    val bucketName: String,
    val displayName: String,
    val relativePath: String?,
    val mimeType: String,
    val isVideo: Boolean,
    val durationMs: Long?,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateTaken: Long?,
    val dateModified: Long,
    val exifDateTimeOriginal: Long?,
    val effectiveDate: Long,
    val dateSource: DateSource,
    val latitude: Double?,
    val longitude: Double?,
    val exifScanned: Boolean,
    val isFavorite: Boolean = false
)

enum class MediaSortOrder(val label: String) {
    DATE_DESC("Date (Newest)"),
    DATE_ASC("Date (Oldest)"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    SIZE_DESC("Size (Largest)"),
    TYPE("File Type")
}

data class CustomAlbum(
    val albumId: String,
    val name: String,
    val createdAt: Long,
    val itemCount: Int,
    val coverUri: String?
)

data class SystemTrashItem(
    val id: Long,
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val durationMs: Long?,
    val sizeBytes: Long,
    val dateExpiresMs: Long
)

data class AlbumSummary(
    val bucketId: String,
    val bucketName: String,
    val itemCount: Int,
    val coverUri: String,
    val latestDate: Long
)

data class VaultAlbum(
    val albumId: String,
    val displayName: String,
    val createdAt: Long,
    val itemCount: Int,
    val coverVaultId: String?
)

enum class VaultTier {
    REAL,
    DECOY
}

data class VaultItem(
    val vaultId: String,
    val vaultAlbumId: String,
    val vaultTier: VaultTier = VaultTier.REAL,
    val originalMediaId: Long,
    val originalAlbumName: String,
    val originalRelativePath: String,
    val originalDisplayName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val durationMs: Long?,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val sha256: String,
    val originalDateTaken: Long?,
    val originalDateModified: Long,
    val effectiveDate: Long,
    val dateSource: DateSource,
    val latitude: Double?,
    val longitude: Double?,
    val encryptedFilePath: String,
    val lockedAt: Long,
    val isIntruderLog: Boolean = false
)

data class IntruderLog(
    val id: String,
    val timestamp: Long,
    val attemptCount: Int,
    val authType: String,
    val encryptedPhotoPath: String?,
    val latitude: Double?,
    val longitude: Double?
)

data class BinItem(
    val binId: String,
    val originalMediaId: Long,
    val originalAlbumName: String,
    val originalRelativePath: String,
    val originalDisplayName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val durationMs: Long?,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val sha256: String,
    val originalDateTaken: Long?,
    val originalDateModified: Long,
    val effectiveDate: Long,
    val dateSource: DateSource,
    val latitude: Double?,
    val longitude: Double?,
    val storedFilePath: String,
    val deletedAt: Long,
    val expiresAt: Long
)

/**
 * Wraps a [VaultItem] request for Coil so our custom [VaultThumbnailFetcher] can
 * decrypt thumbnails directly in memory without ever writing plaintext to disk.
 */
data class VaultThumbnailRequest(
    val vaultId: String,
    val encryptedFilePath: String,
    val isVideo: Boolean,
    val mimeType: String
)

enum class MediaPermissionLevel {
    DENIED,
    PARTIAL, // Android 14+ "Select photos and videos"
    FULL
}

data class PermissionState(
    val mediaLevel: MediaPermissionLevel,
    val hasMediaLocation: Boolean
)

