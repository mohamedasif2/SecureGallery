package com.example.securegallery.core.media

import android.content.ContentResolver
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.util.Size as AndroidSize
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.pxOrElse

/**
 * Fast-path Coil [Fetcher] for public MediaStore grid thumbnails on Android 10+ (API 29+).
 *
 * Uses [ContentResolver.loadThumbnail] to pull OS-cached, hardware-accelerated thumbnails
 * instead of opening and decoding full 5–12 MB camera JPEGs or video files during fast scrolling.
 * Automatically skips requests larger than [MAX_THUMBNAIL_PX] so the full-screen viewer
 * always loads the crisp full-resolution original.
 */
class MediaStoreThumbnailFetcher(
    private val uri: Uri,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null

        val targetW = options.size.width.pxOrElse { return null }
        val targetH = options.size.height.pxOrElse { return null }
        if (targetW > MAX_THUMBNAIL_PX || targetH > MAX_THUMBNAIL_PX) return null

        val size = AndroidSize(targetW.coerceAtLeast(1), targetH.coerceAtLeast(1))
        val bitmap = runCatching {
            options.context.contentResolver.loadThumbnail(uri, size, null)
        }.getOrNull() ?: return null

        return DrawableResult(
            drawable = BitmapDrawable(options.context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK
        )
    }

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != ContentResolver.SCHEME_CONTENT) return null
            if (data.authority != "media") return null
            val targetW = options.size.width.pxOrElse { return null }
            val targetH = options.size.height.pxOrElse { return null }
            if (targetW > MAX_THUMBNAIL_PX || targetH > MAX_THUMBNAIL_PX) return null
            return MediaStoreThumbnailFetcher(data, options)
        }
    }

    companion object {
        const val MAX_THUMBNAIL_PX = 512
    }
}
