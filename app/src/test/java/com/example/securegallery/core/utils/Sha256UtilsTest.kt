package com.example.securegallery.core.utils

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class Sha256UtilsTest {

    @Test
    fun copyAndDigestMatchesKnownSha256() {
        val inputBytes = "hello secure gallery".toByteArray(Charsets.UTF_8)
        val output = ByteArrayOutputStream()

        val (count, digest) = Sha256Utils.copyAndDigest(
            ByteArrayInputStream(inputBytes),
            output
        )

        assertEquals(inputBytes.size.toLong(), count)
        assertArrayEquals(inputBytes, output.toByteArray())
        assertEquals(Sha256Utils.sha256Hex(inputBytes), digest)
    }
}

