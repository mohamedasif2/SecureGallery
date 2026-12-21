package com.example.securegallery.core.security

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import androidx.exifinterface.media.ExifInterface
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.pxOrElse
import com.example.securegallery.domain.model.VaultThumbnailRequest
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import kotlin.math.max

/**
 * Stable memory-cache key for encrypted vault items.
 */
class VaultThumbnailKeyer : Keyer<VaultThumbnailRequest> {
    override fun key(data: VaultThumbnailRequest, options: Options): String {
        val w = options.size.width.pxOrElse { 0 }
        val h = options.size.height.pxOrElse { 0 }
        return "vault:${data.vaultId}:${w}x${h}"
    }
}

/**
 * Custom Coil [Fetcher] that decrypts vault thumbnails strictly in memory.
 * Never writes plaintext thumbnails to cacheDir, filesDir, or MediaStore.
 */
class VaultThumbnailFetcher(
    private val request: VaultThumbnailRequest,
    private val options: Options,
    private val cryptoManager: VaultCryptoManager
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val targetWidth = options.size.width.pxOrElse { 512 }.coerceAtLeast(1)
        val targetHeight = options.size.height.pxOrElse { 512 }.coerceAtLeast(1)

        val bitmap = if (request.isVideo) {
            decodeVideoFrameInMemory(targetWidth, targetHeight)
        } else {
            decodeImageInMemory(targetWidth, targetHeight)
        } ?: return null

        return DrawableResult(
            drawable = BitmapDrawable(options.context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.MEMORY
        )
    }

    private fun decodeImageInMemory(targetWidth: Int, targetHeight: Int): Bitmap? {
        val plainBytes = cryptoManager.decryptToByteArray(
            vaultId = request.vaultId,
            encryptedFilePath = request.encryptedFilePath
        )

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(plainBytes, 0, plainBytes.size, bounds)

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds, targetWidth, targetHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeByteArray(plainBytes, 0, plainBytes.size, decodeOptions)
            ?: return null

        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(plainBytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        return rotateIfNeeded(bitmap, orientation)
    }

    private fun rotateIfNeeded(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }

    private fun decodeVideoFrameInMemory(targetWidth: Int, targetHeight: Int): Bitmap? {
        val channel = cryptoManager.openSeekableDecryptingChannel(
            vaultId = request.vaultId,
            encryptedFilePath = request.encryptedFilePath
        )
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(ChannelMediaDataSource(channel))
            retriever.getScaledFrameAtTime(
                0L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                targetWidth,
                targetHeight
            ) ?: retriever.frameAtTime
        } finally {
            runCatching { retriever.release() }
            runCatching { channel.close() }
        }
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val height = options.outHeight
        val width = options.outWidth
        if (height <= 0 || width <= 0) return 1

        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return max(1, inSampleSize)
    }

    class Factory(
        private val cryptoManager: VaultCryptoManager
    ) : Fetcher.Factory<VaultThumbnailRequest> {
        override fun create(
            data: VaultThumbnailRequest,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = VaultThumbnailFetcher(data, options, cryptoManager)
    }
}

/**
 * Bridges Tink's [SeekableByteChannel] to Android's [MediaDataSource] for
 * zero-disk-footprint video frame extraction.
 */
private class ChannelMediaDataSource(
    private val channel: SeekableByteChannel
) : MediaDataSource() {

    private val lock = Any()

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        synchronized(lock) {
            if (position >= channel.size()) return -1
            channel.position(position)
            val byteBuffer = ByteBuffer.wrap(buffer, offset, size)
            var totalRead = 0
            while (byteBuffer.hasRemaining()) {
                val read = channel.read(byteBuffer)
                if (read == -1) break
                totalRead += read
            }
            return if (totalRead == 0) -1 else totalRead
        }
    }

    override fun getSize(): Long {
        synchronized(lock) {
            return channel.size()
        }
    }

    override fun close() {
        synchronized(lock) {
            channel.close()
        }
    }
}
