package com.example.securegallery.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.database.dao.VaultDao
import com.example.securegallery.core.database.entity.MediaItemEntity
import com.example.securegallery.core.database.entity.VaultAlbumEntity
import com.example.securegallery.core.database.entity.VaultItemEntity

@Database(
    entities = [
        MediaItemEntity::class,
        VaultAlbumEntity::class,
        VaultItemEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class GalleryDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun vaultDao(): VaultDao

    companion object {
        const val DATABASE_NAME = "secure_gallery.db"
    }
}

