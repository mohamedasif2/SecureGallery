package com.example.securegallery.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.securegallery.core.database.entity.IntruderLogEntity
import com.example.securegallery.core.database.entity.VaultAlbumEntity
import com.example.securegallery.core.database.entity.VaultAlbumSummaryTuple
import com.example.securegallery.core.database.entity.VaultItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {

    @Query(
        """
        SELECT 
            a.album_id,
            a.display_name,
            a.created_at,
            COUNT(v.vault_id) AS item_count,
            (
                SELECT v2.vault_id FROM vault_items v2
                WHERE v2.vault_album_id = a.album_id
                ORDER BY v2.effective_date DESC
                LIMIT 1
            ) AS cover_vault_id
        FROM vault_albums a
        LEFT JOIN vault_items v ON a.album_id = v.vault_album_id
        GROUP BY a.album_id
        ORDER BY a.created_at DESC
        """
    )
    fun observeVaultAlbums(): Flow<List<VaultAlbumSummaryTuple>>

    @Query("SELECT * FROM vault_albums WHERE album_id = :albumId LIMIT 1")
    suspend fun getAlbumById(albumId: String): VaultAlbumEntity?

    @Query("SELECT * FROM vault_albums ORDER BY created_at DESC LIMIT 1")
    suspend fun getDefaultOrFirstAlbum(): VaultAlbumEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlbum(album: VaultAlbumEntity)

    @Query("DELETE FROM vault_albums WHERE album_id = :albumId")
    suspend fun deleteAlbum(albumId: String)

    @Query("SELECT * FROM vault_items WHERE vault_album_id = :albumId ORDER BY effective_date DESC, locked_at DESC")
    fun observeItemsInAlbum(albumId: String): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items ORDER BY effective_date DESC, locked_at DESC")
    fun observeAllVaultItems(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE vault_tier = :tier AND is_intruder_log = 0 ORDER BY effective_date DESC, locked_at DESC")
    fun observeItemsByTier(tier: String): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE vault_id = :vaultId LIMIT 1")
    suspend fun getItemById(vaultId: String): VaultItemEntity?

    @Query("SELECT * FROM vault_items WHERE vault_id IN (:vaultIds)")
    suspend fun getItemsByIds(vaultIds: List<String>): List<VaultItemEntity>

    @Query("SELECT COUNT(*) FROM vault_items")
    fun observeVaultItemCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM vault_items WHERE vault_tier = :tier AND is_intruder_log = 0")
    fun observeVaultItemCountByTier(tier: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: VaultItemEntity)

    @Query("DELETE FROM vault_items WHERE vault_id = :vaultId")
    suspend fun deleteItem(vaultId: String)

    @Query("DELETE FROM vault_items WHERE vault_id IN (:vaultIds)")
    suspend fun deleteItems(vaultIds: List<String>)

    @Query("SELECT * FROM intruder_logs ORDER BY timestamp DESC")
    fun observeIntruderLogs(): Flow<List<IntruderLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIntruderLog(log: IntruderLogEntity)

    @Query("DELETE FROM intruder_logs WHERE id = :id")
    suspend fun deleteIntruderLog(id: String)

    @Query("DELETE FROM intruder_logs")
    suspend fun clearIntruderLogs()
}

