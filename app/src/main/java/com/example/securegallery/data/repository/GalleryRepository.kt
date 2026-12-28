package com.example.securegallery.data.repository

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.example.securegallery.core.database.dao.CustomAlbumDao
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.database.entity.CustomAlbumEntity
import com.example.securegallery.core.database.entity.CustomAlbumItemEntity
import com.example.securegallery.core.database.entity.toDomain
import com.example.securegallery.data.worker.MediaSyncWorker
import com.example.securegallery.domain.model.AlbumSummary
import com.example.securegallery.domain.model.CustomAlbum
import com.example.securegallery.domain.model.MediaItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GalleryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaDao: MediaDao,
    private val customAlbumDao: CustomAlbumDao
) {

    private var observerRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val syncRunnable = Runnable {
        MediaSyncWorker.enqueue(context, replace = false)
    }

    private val mediaObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            // Fast debounce so newly taken photos or downloads appear almost immediately.
            mainHandler.removeCallbacks(syncRunnable)
            mainHandler.postDelayed(syncRunnable, 300L)
        }
    }

    fun startObservingMediaStore() {
        if (observerRegistered) return
        val resolver = context.contentResolver
        resolver.registerContentObserver(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            true,
            mediaObserver
        )
        resolver.registerContentObserver(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            true,
            mediaObserver
        )
        observerRegistered = true
    }

    fun stopObservingMediaStore() {
        if (!observerRegistered) return
        context.contentResolver.unregisterContentObserver(mediaObserver)
        mainHandler.removeCallbacks(syncRunnable)
        observerRegistered = false
    }

    fun triggerSync(replace: Boolean = false) {
        MediaSyncWorker.enqueue(context, replace = replace)
    }

    suspend fun rescanExifAndGps() {
        mediaDao.markAllImagesExifUnscanned()
        MediaSyncWorker.enqueue(context, replace = true)
    }

    fun pagedAllMedia(): Flow<PagingData<MediaItem>> = Pager(
        config = PagingConfig(
            pageSize = 120,
            initialLoadSize = 240,
            prefetchDistance = 180,
            enablePlaceholders = true,
            maxSize = 1200
        ),
        pagingSourceFactory = { mediaDao.pagingAllMedia() }
    ).flow.map { pagingData -> pagingData.map { it.toDomain() } }

    fun pagedAlbumMedia(bucketId: String): Flow<PagingData<MediaItem>> = Pager(
        config = PagingConfig(
            pageSize = 120,
            initialLoadSize = 240,
            prefetchDistance = 180,
            enablePlaceholders = true,
            maxSize = 1200
        ),
        pagingSourceFactory = { mediaDao.pagingByBucket(bucketId) }
    ).flow.map { pagingData -> pagingData.map { it.toDomain() } }

    fun observeAlbums(): Flow<List<AlbumSummary>> = mediaDao.observeAlbums().map { tuples ->
        tuples.map {
            AlbumSummary(
                bucketId = it.bucketId,
                bucketName = it.bucketName,
                itemCount = it.itemCount,
                coverUri = it.coverUri,
                latestDate = it.latestDate
            )
        }
    }

    fun observeAllMediaList(): Flow<List<MediaItem>> = mediaDao.observeAllMedia().map { list ->
        list.map { it.toDomain() }
    }

    fun observeTotalCount(): Flow<Int> = mediaDao.observeTotalCount()

    fun observePendingExifCount(): Flow<Int> = mediaDao.observePendingExifCount()

    suspend fun getMediaById(id: Long): MediaItem? = mediaDao.getById(id)?.toDomain()

    suspend fun getMediaByIds(ids: List<Long>): List<MediaItem> =
        mediaDao.getByIds(ids).map { it.toDomain() }

    suspend fun removeFromCache(ids: List<Long>) {
        if (ids.isNotEmpty()) {
            mediaDao.deleteByIds(ids)
            customAlbumDao.removeDeletedMediaFromAllAlbums(ids)
        }
    }

    // --- Favorites & Smart Categories ---
    fun observeFavorites(): Flow<List<MediaItem>> =
        mediaDao.observeFavorites().map { list -> list.map { it.toDomain() } }

    fun observeVideos(): Flow<List<MediaItem>> =
        mediaDao.observeVideos().map { list -> list.map { it.toDomain() } }

    fun observeScreenshots(): Flow<List<MediaItem>> =
        mediaDao.observeScreenshots().map { list -> list.map { it.toDomain() } }

    fun observeCameraMedia(): Flow<List<MediaItem>> =
        mediaDao.observeCameraMedia().map { list -> list.map { it.toDomain() } }

    fun observeDownloads(): Flow<List<MediaItem>> =
        mediaDao.observeDownloads().map { list -> list.map { it.toDomain() } }

    fun searchMedia(query: String): Flow<List<MediaItem>> =
        mediaDao.searchMedia(query).map { list -> list.map { it.toDomain() } }

    suspend fun toggleFavorite(id: Long, current: Boolean) {
        mediaDao.setFavorite(id, !current)
    }

    suspend fun setFavoriteBatch(ids: List<Long>, favorite: Boolean) {
        if (ids.isNotEmpty()) {
            mediaDao.setFavoriteBatch(ids, favorite)
        }
    }

    // --- User-Created Custom Albums ---
    fun observeCustomAlbums(): Flow<List<CustomAlbum>> =
        customAlbumDao.observeCustomAlbums().map { list -> list.map { it.toDomain() } }

    fun observeMediaInCustomAlbum(albumId: String): Flow<List<MediaItem>> =
        customAlbumDao.observeMediaInCustomAlbum(albumId).map { list -> list.map { it.toDomain() } }

    suspend fun createCustomAlbum(name: String): String {
        val albumId = UUID.randomUUID().toString()
        val cleanName = name.trim().ifEmpty { "New Album" }
        customAlbumDao.insertAlbum(
            CustomAlbumEntity(
                albumId = albumId,
                name = cleanName,
                createdAt = System.currentTimeMillis()
            )
        )
        return albumId
    }

    suspend fun renameCustomAlbum(albumId: String, newName: String) {
        val cleanName = newName.trim()
        if (cleanName.isNotEmpty()) {
            customAlbumDao.renameAlbum(albumId, cleanName)
        }
    }

    suspend fun deleteCustomAlbum(albumId: String) {
        customAlbumDao.clearAlbumItems(albumId)
        customAlbumDao.deleteAlbum(albumId)
    }

    suspend fun addMediaToCustomAlbum(albumId: String, mediaIds: List<Long>) {
        if (mediaIds.isEmpty()) return
        val now = System.currentTimeMillis()
        customAlbumDao.addMediaToAlbum(
            mediaIds.map { CustomAlbumItemEntity(albumId = albumId, mediaId = it, addedAt = now) }
        )
    }

    suspend fun removeMediaFromCustomAlbum(albumId: String, mediaIds: List<Long>) {
        if (mediaIds.isEmpty()) return
        customAlbumDao.removeMediaFromAlbum(albumId, mediaIds)
    }
}
