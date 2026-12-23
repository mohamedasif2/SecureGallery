package com.example.securegallery.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.securegallery.core.database.dao.BinDao
import com.example.securegallery.core.database.dao.CustomAlbumDao
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.database.dao.VaultDao
import com.example.securegallery.core.database.entity.BinItemEntity
import com.example.securegallery.core.database.entity.CustomAlbumEntity
import com.example.securegallery.core.database.entity.CustomAlbumItemEntity
import com.example.securegallery.core.database.entity.IntruderLogEntity
import com.example.securegallery.core.database.entity.MediaItemEntity
import com.example.securegallery.core.database.entity.VaultAlbumEntity
import com.example.securegallery.core.database.entity.VaultItemEntity

@Database(
    entities = [
        MediaItemEntity::class,
        VaultAlbumEntity::class,
        VaultItemEntity::class,
        IntruderLogEntity::class,
        BinItemEntity::class,
        CustomAlbumEntity::class,
        CustomAlbumItemEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class GalleryDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun vaultDao(): VaultDao
    abstract fun binDao(): BinDao
    abstract fun customAlbumDao(): CustomAlbumDao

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

        /**
         * Adds 30-day Recycle Bin table.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS bin_items (
                        bin_id TEXT NOT NULL PRIMARY KEY,
                        original_media_id INTEGER NOT NULL,
                        original_album_name TEXT NOT NULL,
                        original_relative_path TEXT NOT NULL,
                        original_display_name TEXT NOT NULL,
                        mime_type TEXT NOT NULL,
                        is_video INTEGER NOT NULL,
                        duration_ms INTEGER,
                        width INTEGER NOT NULL,
                        height INTEGER NOT NULL,
                        size_bytes INTEGER NOT NULL,
                        sha256 TEXT NOT NULL,
                        original_date_taken INTEGER,
                        original_date_modified INTEGER NOT NULL,
                        effective_date INTEGER NOT NULL,
                        date_source TEXT NOT NULL,
                        latitude REAL,
                        longitude REAL,
                        stored_file_path TEXT NOT NULL,
                        deleted_at INTEGER NOT NULL,
                        expires_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bin_items_deleted_at ON bin_items(deleted_at)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bin_items_expires_at ON bin_items(expires_at)")
            }
        }

        /**
         * Adds Favorites flag on media_items plus user-created Custom Albums tables.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE media_items ADD COLUMN is_favorite INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_albums (
                        album_id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_album_items (
                        album_id TEXT NOT NULL,
                        media_id INTEGER NOT NULL,
                        added_at INTEGER NOT NULL,
                        PRIMARY KEY(album_id, media_id)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_album_items_album_id ON custom_album_items(album_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_album_items_media_id ON custom_album_items(media_id)")
            }
        }
    }
}

