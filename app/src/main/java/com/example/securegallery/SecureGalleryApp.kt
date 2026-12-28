package com.example.securegallery

import android.app.Application
import android.graphics.Bitmap
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.securegallery.core.media.MediaStoreThumbnailFetcher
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
                // Fast OS-cached thumbnails for public MediaStore photos & videos (API 29+)
                add(MediaStoreThumbnailFetcher.Factory())
                // Fallback video frame decoder
                add(VideoFrameDecoder.Factory())
                // Vault encrypted thumbnails (decrypted strictly in memory; zero plaintext on disk)
                add(VaultThumbnailKeyer())
                add(VaultThumbnailFetcher.Factory(vaultCryptoManager))
            }
            .allowRgb565(true)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .bitmapFactoryMaxParallelism(4)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.30)
                    .build()
            }
            .diskCache {
                // Disk cache is used ONLY for public gallery thumbnails.
                // Vault requests explicitly set CachePolicy.DISABLED on diskCachePolicy.
                DiskCache.Builder()
                    .directory(cacheDir.resolve("public_image_cache"))
                    .maxSizeBytes(350L * 1024L * 1024L) // 350 MB
                    .build()
            }
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }
}
