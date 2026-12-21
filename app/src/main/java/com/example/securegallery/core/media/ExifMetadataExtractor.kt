package com.example.securegallery.core.media

import android.content.ContentResolver
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import javax.inject.Inject
import javax.inject.Singleton

data class ExifMetadata(
    val dateTimeOriginalMs: Long?,
    val latitude: Double?,
    val longitude: Double?
)

/**
 * Reads EXIF DateTimeOriginal and GPS coordinates strictly in read-only mode.
 * Never edits, re-saves, or re-encodes the original file.
 */
@Singleton
class ExifMetadataExtractor @Inject constructor() {

    fun extract(
        contentResolver: ContentResolver,
        uri: Uri,
        isVideo: Boolean,
        hasMediaLocationPermission: Boolean
    ): ExifMetadata {
        // ExifInterface supports images; video containers do not carry standard image EXIF GPS tags.
        if (isVideo) {
            return ExifMetadata(dateTimeOriginalMs = null, latitude = null, longitude = null)
        }

        // On Android 10+, without setRequireOriginal(), Android silently strips GPS bytes from reads.
        val readUri = if (hasMediaLocationPermission) {
            runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri)
        } else {
            uri
        }

        return runCatching {
            contentResolver.openInputStream(readUri)?.use { inputStream ->
                val exif = ExifInterface(inputStream)
                val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                val rawOffset = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED)

                val dateMs = DateResolver.parseExifDateTimeOriginal(rawDate, rawOffset)
                val latLong = exif.latLong
                ExifMetadata(
                    dateTimeOriginalMs = dateMs,
                    latitude = latLong?.get(0),
                    longitude = latLong?.get(1)
                )
            } ?: ExifMetadata(null, null, null)
        }.getOrDefault(ExifMetadata(null, null, null))
    }
}

