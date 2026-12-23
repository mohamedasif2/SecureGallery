package com.example.securegallery.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.securegallery.core.database.entity.BinItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BinDao {

    @Query("SELECT * FROM bin_items ORDER BY deleted_at DESC")
    fun observeAllBinItems(): Flow<List<BinItemEntity>>

    @Query("SELECT COUNT(*) FROM bin_items")
    fun observeBinCount(): Flow<Int>

    @Query("SELECT * FROM bin_items WHERE bin_id = :binId LIMIT 1")
    suspend fun getById(binId: String): BinItemEntity?

    @Query("SELECT * FROM bin_items WHERE bin_id IN (:binIds)")
    suspend fun getByIds(binIds: List<String>): List<BinItemEntity>

    @Query("SELECT * FROM bin_items WHERE expires_at <= :nowMs")
    suspend fun getExpired(nowMs: Long): List<BinItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: BinItemEntity)

    @Query("DELETE FROM bin_items WHERE bin_id = :binId")
    suspend fun deleteItem(binId: String)

    @Query("DELETE FROM bin_items WHERE bin_id IN (:binIds)")
    suspend fun deleteItems(binIds: List<String>)

    @Query("DELETE FROM bin_items")
    suspend fun deleteAll()
}

