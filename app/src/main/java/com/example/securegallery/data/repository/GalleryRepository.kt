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
import com.example.securegallery.core.database.dao.MediaDao
import com.example.securegallery.core.database.entity.toDomain
import com.example.securegallery.data.worker.MediaSyncWorker
import com.example.securegallery.domain.model.AlbumSummary
import com.example.securegallery.domain.model.MediaItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GalleryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaDao: MediaDao
) {

    private var observerRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val syncRunnable = Runnable {
        MediaSyncWorker.enqueue(context, replace = false)
    }

    private val mediaObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            // Debounce burst changes (e.g. burst camera shots or bulk downloads)
            mainHandler.removeCallbacks(syncRunnable)
            mainHandler.postDelayed(syncRunnable, 1_000L)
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
            pageSize = 90,
            prefetchDistance = 120,
            enablePlaceholders = true,
            maxSize = 600
        ),
        pagingSourceFactory = { mediaDao.pagingAllMedia() }
    ).flow.map { pagingData -> pagingData.map { it.toDomain() } }

    fun pagedAlbumMedia(bucketId: String): Flow<PagingData<MediaItem>> = Pager(
        config = PagingConfig(
            pageSize = 90,
            prefetchDistance = 120,
            enablePlaceholders = true,
            maxSize = 600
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
        }
    }
}
