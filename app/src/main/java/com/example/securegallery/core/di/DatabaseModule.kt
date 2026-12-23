package com.example.securegallery.core.di

import android.content.Context
import androidx.room.Room
import com.example.securegallery.core.database.GalleryDatabase
import com.example.securegallery.core.database.dao.BinDao
import com.example.securegallery.core.database.dao.CustomAlbumDao
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.database.dao.VaultDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideGalleryDatabase(
        @ApplicationContext context: Context
    ): GalleryDatabase {
        return Room.databaseBuilder(
            context,
            GalleryDatabase::class.java,
            GalleryDatabase.DATABASE_NAME
        )
            .addMigrations(
                GalleryDatabase.MIGRATION_1_2,
                GalleryDatabase.MIGRATION_2_3,
                GalleryDatabase.MIGRATION_3_4
            )
            .fallbackToDestructiveMigration(dropAllTables = false)
            .build()
    }

    @Provides
    fun provideMediaDao(db: GalleryDatabase): MediaDao = db.mediaDao()

    @Provides
    fun provideVaultDao(db: GalleryDatabase): VaultDao = db.vaultDao()

    @Provides
    fun provideBinDao(db: GalleryDatabase): BinDao = db.binDao()

    @Provides
    fun provideCustomAlbumDao(db: GalleryDatabase): CustomAlbumDao = db.customAlbumDao()
}

