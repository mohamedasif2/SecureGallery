package com.example.securegallery.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.securegallery.core.database.entity.CustomAlbumEntity
import com.example.securegallery.core.database.entity.CustomAlbumItemEntity
import com.example.securegallery.core.database.entity.CustomAlbumSummaryTuple
import com.example.securegallery.core.database.entity.MediaItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomAlbumDao {

    @Query(
        """
        SELECT
            a.album_id,
            a.name,
            a.created_at,
            COUNT(m.id) AS item_count,
            (
                SELECT m2.uri FROM custom_album_items cai2
                INNER JOIN media_items m2 ON m2.id = cai2.media_id
                WHERE cai2.album_id = a.album_id
                ORDER BY m2.effective_date DESC, m2.id DESC
                LIMIT 1
            ) AS cover_uri
        FROM custom_albums a
        LEFT JOIN custom_album_items cai ON a.album_id = cai.album_id
        LEFT JOIN media_items m ON m.id = cai.media_id
        GROUP BY a.album_id
        ORDER BY a.created_at DESC
        """
    )
    fun observeCustomAlbums(): Flow<List<CustomAlbumSummaryTuple>>

    @Query(
        """
        SELECT m.* FROM media_items m
        INNER JOIN custom_album_items cai ON cai.media_id = m.id
        WHERE cai.album_id = :albumId
        ORDER BY m.effective_date DESC, m.id DESC
        """
    )
    fun observeMediaInCustomAlbum(albumId: String): Flow<List<MediaItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlbum(album: CustomAlbumEntity)

    @Query("UPDATE custom_albums SET name = :name WHERE album_id = :albumId")
    suspend fun renameAlbum(albumId: String, name: String)

    @Query("DELETE FROM custom_album_items WHERE album_id = :albumId")
    suspend fun clearAlbumItems(albumId: String)

    @Query("DELETE FROM custom_albums WHERE album_id = :albumId")
    suspend fun deleteAlbum(albumId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMediaToAlbum(items: List<CustomAlbumItemEntity>)

    @Query("DELETE FROM custom_album_items WHERE album_id = :albumId AND media_id IN (:mediaIds)")
    suspend fun removeMediaFromAlbum(albumId: String, mediaIds: List<Long>)

    @Query("DELETE FROM custom_album_items WHERE media_id IN (:mediaIds)")
    suspend fun removeDeletedMediaFromAllAlbums(mediaIds: List<Long>)
}
