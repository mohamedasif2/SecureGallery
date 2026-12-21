package com.example.securegallery

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.securegallery.core.security.VaultCryptoManager
import com.example.securegallery.core.security.VaultThumbnailFetcher
import com.example.securegallery.core.security.VaultThumbnailKeyer
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class SecureGalleryApp : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var vaultCryptoManager: VaultCryptoManager

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                // Public video thumbnails
                add(VideoFrameDecoder.Factory())
                // Vault encrypted thumbnails (decrypted strictly in memory; zero plaintext on disk)
                add(VaultThumbnailKeyer())
                add(VaultThumbnailFetcher.Factory(vaultCryptoManager))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                // Disk cache is used ONLY for public gallery thumbnails.
                // Vault requests explicitly set CachePolicy.DISABLED on diskCachePolicy.
                DiskCache.Builder()
                    .directory(cacheDir.resolve("public_image_cache"))
                    .maxSizeBytes(250L * 1024L * 1024L) // 250 MB
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }
}

