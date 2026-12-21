package com.example.securegallery.core.media

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Pure-JVM parser that extracts capture timestamps from common Android filenames
 * (Camera, Pixel, WhatsApp, Screenshots, etc.) when MediaStore DATE_TAKEN and EXIF are missing.
 */
object FileNameDateParser {

    private const val MIN_VALID_YEAR = 1995
    private const val MAX_VALID_YEAR = 2100

    // Matches: IMG_20230415_143022, PXL_20230415_143022123, VID_20230415_143022, 20230415_143022
    private val COMPACT_DATE_TIME_REGEX = Regex(
        """(?<!\d)(\d{4})(\d{2})(\d{2})[_-](\d{2})(\d{2})(\d{2})(?:\d{1,3})?(?!\d)"""
    )

    // Matches: Screenshot_2023-04-15-14-30-22, 2023-04-15_14.30.22, 2023-04-15 14-30-22
    private val SEPARATED_DATE_TIME_REGEX = Regex(
        """(?<!\d)(\d{4})[-_.](\d{2})[-_.](\d{2})[-_ T](\d{2})[-_.:](\d{2})[-_.:](\d{2})(?!\d)"""
    )

    // Matches: IMG-20230415-WA0001, VID-20230415-WA0042, 20230415
    private val COMPACT_DATE_ONLY_REGEX = Regex(
        """(?<!\d)(\d{4})(\d{2})(\d{2})(?!\d)"""
    )

    // Matches: 2023-04-15, 2023_04_15
    private val SEPARATED_DATE_ONLY_REGEX = Regex(
        """(?<!\d)(\d{4})[-_](\d{2})[-_](\d{2})(?!\d)"""
    )

    // Matches 13-digit Unix epoch millis inside filename (e.g., 1681569022000.jpg)
    private val EPOCH_MILLIS_REGEX = Regex(
        """(?<!\d)(1[0-9]{12}|2[0-9]{12})(?!\d)"""
    )

    fun parseEpochMillis(
        displayName: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (displayName.isBlank()) return null

        // 1. Compact date + time (most common: Camera / Pixel / Samsung)
        COMPACT_DATE_TIME_REGEX.find(displayName)?.let { match ->
            toEpochMillis(match.groupValues, zoneId)?.let { return it }
        }

        // 2. Separated date + time (Screenshots, desktop transfers)
        SEPARATED_DATE_TIME_REGEX.find(displayName)?.let { match ->
            toEpochMillis(match.groupValues, zoneId)?.let { return it }
        }

        // 3. Date-only separated (2023-04-15)
        SEPARATED_DATE_ONLY_REGEX.find(displayName)?.let { match ->
            toDateOnlyEpochMillis(match.groupValues, zoneId)?.let { return it }
        }

        // 4. Date-only compact (WhatsApp: IMG-20230415-WA0001.jpg)
        COMPACT_DATE_ONLY_REGEX.find(displayName)?.let { match ->
            toDateOnlyEpochMillis(match.groupValues, zoneId)?.let { return it }
        }

        // 5. Unix epoch milliseconds
        EPOCH_MILLIS_REGEX.find(displayName)?.let { match ->
            val millis = match.groupValues[1].toLongOrNull() ?: return@let
            val year = Instant.ofEpochMilli(millis).atZone(zoneId).year
            if (year in MIN_VALID_YEAR..MAX_VALID_YEAR) {
                return millis
            }
        }

        return null
    }

    private fun toEpochMillis(groups: List<String>, zoneId: ZoneId): Long? {
        val year = groups[1].toIntOrNull() ?: return null
        val month = groups[2].toIntOrNull() ?: return null
        val day = groups[3].toIntOrNull() ?: return null
        val hour = groups[4].toIntOrNull() ?: return null
        val minute = groups[5].toIntOrNull() ?: return null
        val second = groups[6].toIntOrNull() ?: return null
        if (year !in MIN_VALID_YEAR..MAX_VALID_YEAR) return null

        return runCatching {
            LocalDateTime.of(year, month, day, hour, minute, second)
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    private fun toDateOnlyEpochMillis(groups: List<String>, zoneId: ZoneId): Long? {
        val year = groups[1].toIntOrNull() ?: return null
        val month = groups[2].toIntOrNull() ?: return null
        val day = groups[3].toIntOrNull() ?: return null
        if (year !in MIN_VALID_YEAR..MAX_VALID_YEAR) return null

        return runCatching {
            // Noon avoids timezone shifts pushing the date to the previous/next day
            LocalDate.of(year, month, day)
                .atTime(12, 0, 0)
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }
}
