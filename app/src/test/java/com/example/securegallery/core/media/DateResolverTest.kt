package com.example.securegallery.core.media

import com.example.securegallery.domain.model.DateSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class DateResolverTest {

    private val utc = ZoneOffset.UTC
    private val dateTaken = 1700000000000L
    private val exifDate = 1690000000000L
    private val modified = 1680000000000L

    @Test
    fun prefersDateTakenOverAllOthers() {
        val resolved = DateResolver.resolve(
            dateTakenMs = dateTaken,
            exifDateTimeOriginalMs = exifDate,
            displayName = "IMG_20230415_143022.jpg",
            dateModifiedMs = modified,
            zoneId = utc
        )
        assertEquals(DateSource.DATE_TAKEN, resolved.source)
        assertEquals(dateTaken, resolved.epochMillis)
    }

    @Test
    fun fallsBackToExifWhenDateTakenMissing() {
        val resolved = DateResolver.resolve(
            dateTakenMs = null,
            exifDateTimeOriginalMs = exifDate,
            displayName = "IMG_20230415_143022.jpg",
            dateModifiedMs = modified,
            zoneId = utc
        )
        assertEquals(DateSource.EXIF, resolved.source)
        assertEquals(exifDate, resolved.epochMillis)
    }

    @Test
    fun fallsBackToFilenameWhenDateTakenAndExifMissing() {
        val resolved = DateResolver.resolve(
            dateTakenMs = 0L,
            exifDateTimeOriginalMs = null,
            displayName = "IMG-20230415-WA0001.jpg",
            dateModifiedMs = modified,
            zoneId = utc
        )
        assertEquals(DateSource.FILENAME, resolved.source)
        assertEquals("2023-04-15T12:00:00Z", Instant.ofEpochMilli(resolved.epochMillis).toString())
    }

    @Test
    fun fallsBackToDateModifiedLast() {
        val resolved = DateResolver.resolve(
            dateTakenMs = null,
            exifDateTimeOriginalMs = null,
            displayName = "random_download.png",
            dateModifiedMs = modified,
            zoneId = utc
        )
        assertEquals(DateSource.DATE_MODIFIED, resolved.source)
        assertEquals(modified, resolved.epochMillis)
    }

    @Test
    fun parsesExifDateTimeOriginalWithOffset() {
        val ms = DateResolver.parseExifDateTimeOriginal(
            rawDateTime = "2023:04:15 14:30:22",
            rawOffset = "+05:30",
            fallbackZoneId = utc
        )
        assertNotNull(ms)
        assertEquals("2023-04-15T09:00:22Z", Instant.ofEpochMilli(ms!!).toString())
    }

    @Test
    fun ignoresZeroedExifDate() {
        assertNull(DateResolver.parseExifDateTimeOriginal("0000:00:00 00:00:00"))
        assertNull(DateResolver.parseExifDateTimeOriginal(null))
    }
}

