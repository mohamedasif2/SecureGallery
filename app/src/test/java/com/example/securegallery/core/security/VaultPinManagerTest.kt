package com.example.securegallery.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPinManagerTest {

    @Test
    fun hashAndVerifyMatchesCorrectPin() {
        val salt = PinHasher.generateSalt()
        val stored = PinHasher.hashPin("4826", salt)

        assertTrue(PinHasher.verifyPin("4826", stored))
        assertFalse(PinHasher.verifyPin("4827", stored))
        assertFalse(PinHasher.verifyPin("0000", stored))
    }

    @Test
    fun differentSaltsProduceDifferentHashes() {
        val h1 = PinHasher.hashPin("1234", PinHasher.generateSalt())
        val h2 = PinHasher.hashPin("1234", PinHasher.generateSalt())

        assertNotEquals(h1, h2)
        assertTrue(PinHasher.verifyPin("1234", h1))
        assertTrue(PinHasher.verifyPin("1234", h2))
    }

    @Test
    fun malformedStoredHashReturnsFalse() {
        assertFalse(PinHasher.verifyPin("1234", "invalid"))
        assertFalse(PinHasher.verifyPin("1234", ""))
        assertFalse(PinHasher.verifyPin("1234", "not:base64!!!"))
    }
}

