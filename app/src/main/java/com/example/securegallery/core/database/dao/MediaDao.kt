package com.example.securegallery.core.database.dao

import androidx.paging.PagingSource
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.securegallery.core.database.entity.MediaItemEntity
import kotlinx.coroutines.flow.Flow

data class AlbumSummaryTuple(
    @ColumnInfo(name = "bucket_id") val bucketId: String,
    @ColumnInfo(name = "bucket_name") val bucketName: String,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "cover_uri") val coverUri: String,
    @ColumnInfo(name = "latest_date") val latestDate: Long
)

@Dao
interface MediaDao {

    @Query("SELECT * FROM media_items ORDER BY effective_date DESC, id DESC")
    fun pagingAllMedia(): PagingSource<Int, MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE bucket_id = :bucketId ORDER BY effective_date DESC, id DESC")
    fun pagingByBucket(bucketId: String): PagingSource<Int, MediaItemEntity>

    @Query("SELECT * FROM media_items ORDER BY effective_date DESC, id DESC")
    fun observeAllMedia(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE is_favorite = 1 ORDER BY effective_date DESC, id DESC")
    fun observeFavorites(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE is_video = 1 ORDER BY effective_date DESC, id DESC")
    fun observeVideos(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE LOWER(relative_path) LIKE '%screenshot%' OR LOWER(bucket_name) LIKE '%screenshot%' ORDER BY effective_date DESC, id DESC")
    fun observeScreenshots(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE LOWER(relative_path) LIKE '%dcim/camera%' OR LOWER(bucket_name) = 'camera' ORDER BY effective_date DESC, id DESC")
    fun observeCameraMedia(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE LOWER(relative_path) LIKE '%download%' OR LOWER(bucket_name) LIKE '%download%' ORDER BY effective_date DESC, id DESC")
    fun observeDownloads(): Flow<List<MediaItemEntity>>

    @Query(
        """
        SELECT * FROM media_items
        WHERE (:query = '' OR LOWER(display_name) LIKE '%' || LOWER(:query) || '%'
               OR LOWER(bucket_name) LIKE '%' || LOWER(:query) || '%'
               OR LOWER(mime_type) LIKE '%' || LOWER(:query) || '%')
        ORDER BY effective_date DESC, id DESC
        LIMIT 500
        """
    )
    fun searchMedia(query: String): Flow<List<MediaItemEntity>>

    @Query("UPDATE media_items SET is_favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE media_items SET is_favorite = :favorite WHERE id IN (:ids)")
    suspend fun setFavoriteBatch(ids: List<Long>, favorite: Boolean)

    @Query(
        """
        SELECT 
            m.bucket_id,
            m.bucket_name,
            COUNT(*) AS item_count,
            (
                SELECT m2.uri FROM media_items m2
                WHERE m2.bucket_id = m.bucket_id
                ORDER BY m2.effective_date DESC, m2.id DESC
                LIMIT 1
            ) AS cover_uri,
            MAX(m.effective_date) AS latest_date
        FROM media_items m
        GROUP BY m.bucket_id
        ORDER BY latest_date DESC
        """
    )
    fun observeAlbums(): Flow<List<AlbumSummaryTuple>>

    @Query("SELECT id FROM media_items")
    suspend fun getAllIds(): List<Long>

    @Query("SELECT * FROM media_items WHERE exif_scanned = 0 ORDER BY effective_date DESC LIMIT :limit")
    suspend fun getUnscannedExifBatch(limit: Int): List<MediaItemEntity>

    @Query("SELECT COUNT(*) FROM media_items WHERE exif_scanned = 0")
    fun observePendingExifCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM media_items")
    fun observeTotalCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(items: List<MediaItemEntity>)

    @Query(
        """
        UPDATE media_items SET
            uri = :uri,
            bucket_id = :bucketId,
            bucket_name = :bucketName,
            display_name = :displayName,
            relative_path = :relativePath,
            mime_type = :mimeType,
            size_bytes = :sizeBytes,
            date_modified = :dateModified
        WHERE id = :id
        """
    )
    suspend fun updateMutableFields(
        id: Long,
        uri: String,
        bucketId: String,
        bucketName: String,
        displayName: String,
        relativePath: String?,
        mimeType: String,
        sizeBytes: Long,
        dateModified: Long
    )

    @Query(
        """
        UPDATE media_items SET
            exif_date_original = :exifDateOriginal,
            effective_date = :effectiveDate,
            date_source = :dateSource,
            latitude = :latitude,
            longitude = :longitude,
            exif_scanned = 1
        WHERE id = :id
        """
    )
    suspend fun updateExifMetadata(
        id: Long,
        exifDateOriginal: Long?,
        effectiveDate: Long,
        dateSource: String,
        latitude: Double?,
        longitude: Double?
    )

    @Query("DELETE FROM media_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE media_items SET exif_scanned = 0 WHERE is_video = 0")
    suspend fun markAllImagesExifUnscanned()

    @Query("DELETE FROM media_items")
    suspend fun deleteAll()

    @Transaction
    suspend fun syncMediaSnapshot(items: List<MediaItemEntity>, deletedIds: List<Long>) {
        if (deletedIds.isNotEmpty()) {
            deletedIds.chunked(500).forEach { chunk ->
                deleteByIds(chunk)
            }
        }
        items.chunked(500).forEach { chunk ->
            insertIgnoreAll(chunk)
        }
    }
}
