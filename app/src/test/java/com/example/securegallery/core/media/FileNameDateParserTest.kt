package com.example.securegallery.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class FileNameDateParserTest {

    private val utc = ZoneOffset.UTC

    @Test
    fun parsesCameraImgFilename() {
        val result = FileNameDateParser.parseEpochMillis("IMG_20230415_143022.jpg", utc)
        assertNotNull(result)
        assertEquals("2023-04-15T14:30:22Z", Instant.ofEpochMilli(result!!).toString())
    }

    @Test
    fun parsesPixelFilenameWithMillis() {
        val result = FileNameDateParser.parseEpochMillis("PXL_20240109_081530123.jpg", utc)
        assertNotNull(result)
        assertEquals("2024-01-09T08:15:30Z", Instant.ofEpochMilli(result!!).toString())
    }

    @Test
    fun parsesWhatsAppImageFilename() {
        val result = FileNameDateParser.parseEpochMillis("IMG-20230415-WA0001.jpg", utc)
        assertNotNull(result)
        assertEquals("2023-04-15T12:00:00Z", Instant.ofEpochMilli(result!!).toString())
    }

    @Test
    fun parsesWhatsAppVideoFilename() {
        val result = FileNameDateParser.parseEpochMillis("VID-20221231-WA0042.mp4", utc)
        assertNotNull(result)
        assertEquals("2022-12-31T12:00:00Z", Instant.ofEpochMilli(result!!).toString())
    }

    @Test
    fun parsesScreenshotFilename() {
        val result = FileNameDateParser.parseEpochMillis(
            "Screenshot_2023-04-15-14-30-22-123_com.android.chrome.jpg",
            utc
        )
        assertNotNull(result)
        assertEquals("2023-04-15T14:30:22Z", Instant.ofEpochMilli(result!!).toString())
    }

    @Test
    fun parsesUnixEpochMillisFilename() {
        val expected = 1681569022000L
        val result = FileNameDateParser.parseEpochMillis("photo_${expected}.jpg", utc)
        assertEquals(expected, result)
    }

    @Test
    fun rejectsInvalidDateOrRandomName() {
        assertNull(FileNameDateParser.parseEpochMillis("vacation_photo.jpg", utc))
        assertNull(FileNameDateParser.parseEpochMillis("IMG_20239999_123456.jpg", utc))
        assertNull(FileNameDateParser.parseEpochMillis("IMG_18900101_120000.jpg", utc))
        assertNull(FileNameDateParser.parseEpochMillis("", utc))
    }
}
