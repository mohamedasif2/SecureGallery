package com.example.securegallery.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.database.dao.VaultDao
import com.example.securegallery.core.database.entity.IntruderLogEntity
import com.example.securegallery.core.database.entity.MediaItemEntity
import com.example.securegallery.core.database.entity.VaultAlbumEntity
import com.example.securegallery.core.database.entity.VaultItemEntity

@Database(
    entities = [
        MediaItemEntity::class,
        VaultAlbumEntity::class,
        VaultItemEntity::class,
        IntruderLogEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class GalleryDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun vaultDao(): VaultDao

    companion object {
        const val DATABASE_NAME = "secure_gallery.db"

        /**
         * Adds Decoy Vault tier support and encrypted Intruder Logs without losing existing data.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE vault_items ADD COLUMN vault_tier TEXT NOT NULL DEFAULT 'REAL'"
                )
                db.execSQL(
                    "ALTER TABLE vault_items ADD COLUMN is_intruder_log INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_vault_items_vault_tier ON vault_items(vault_tier)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS intruder_logs (
                        id TEXT NOT NULL PRIMARY KEY,
                        timestamp INTEGER NOT NULL,
                        attempt_count INTEGER NOT NULL,
                        auth_type TEXT NOT NULL,
                        encrypted_photo_path TEXT,
                        latitude REAL,
                        longitude REAL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_intruder_logs_timestamp ON intruder_logs(timestamp)"
                )
            }
        }
    }
}

