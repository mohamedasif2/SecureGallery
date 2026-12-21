package com.example.securegallery.core.media

import com.example.securegallery.domain.model.DateSource
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class ResolvedDate(
    val epochMillis: Long,
    val source: DateSource
)

/**
 * Resolves the true capture date strictly following:
 * 1. MediaStore DATE_TAKEN
 * 2. EXIF DateTimeOriginal
 * 3. Date parsed from filename
 * 4. MediaStore DATE_MODIFIED
 */
object DateResolver {

    // Reject obviously invalid dates (e.g., 0 or negative epoch values)
    private const val MIN_VALID_EPOCH_MS = 788918400000L // 1995-01-01T00:00:00Z

    private val EXIF_DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    fun resolve(
        dateTakenMs: Long?,
        exifDateTimeOriginalMs: Long?,
        displayName: String,
        dateModifiedMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ResolvedDate {
        if (dateTakenMs != null && dateTakenMs >= MIN_VALID_EPOCH_MS) {
            return ResolvedDate(dateTakenMs, DateSource.DATE_TAKEN)
        }
        if (exifDateTimeOriginalMs != null && exifDateTimeOriginalMs >= MIN_VALID_EPOCH_MS) {
            return ResolvedDate(exifDateTimeOriginalMs, DateSource.EXIF)
        }
        FileNameDateParser.parseEpochMillis(displayName, zoneId)?.let { filenameMs ->
            if (filenameMs >= MIN_VALID_EPOCH_MS) {
                return ResolvedDate(filenameMs, DateSource.FILENAME)
            }
        }
        val safeModified = if (dateModifiedMs > 0L) dateModifiedMs else System.currentTimeMillis()
        return ResolvedDate(safeModified, DateSource.DATE_MODIFIED)
    }

    /**
     * Parses EXIF DateTimeOriginal (e.g. "2023:04:15 14:30:22") with optional
     * OffsetTimeOriginal (e.g. "+05:30" or "Z").
     */
    fun parseExifDateTimeOriginal(
        rawDateTime: String?,
        rawOffset: String? = null,
        fallbackZoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val cleaned = rawDateTime?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("0000") }
            ?: return null

        val localDateTime = runCatching {
            LocalDateTime.parse(cleaned, EXIF_DATE_TIME_FORMAT)
        }.getOrNull() ?: return null

        val offset = rawOffset?.trim()?.takeIf { it.isNotEmpty() }?.let { offsetStr ->
            runCatching { ZoneOffset.of(offsetStr) }.getOrNull()
        }

        val epochMs = if (offset != null) {
            OffsetDateTime.of(localDateTime, offset).toInstant().toEpochMilli()
        } else {
            localDateTime.atZone(fallbackZoneId).toInstant().toEpochMilli()
        }

        return epochMs.takeIf { it >= MIN_VALID_EPOCH_MS }
    }
}

