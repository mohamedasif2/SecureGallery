package com.example.securegallery.core.security

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

sealed interface PinCheckResult {
    data object UnlockedReal : PinCheckResult
    data object UnlockedDecoy : PinCheckResult
    data class Invalid(
        val failedAttempts: Int,
        val triggerIntruderCapture: Boolean
    ) : PinCheckResult
}

/**
 * Pure-JVM salted PBKDF2-HMAC-SHA256 PIN hasher for unit testing and secure storage.
 * Plaintext PINs are never persisted to disk.
 */
object PinHasher {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    fun generateSalt(): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        return salt
    }

    fun hashPin(pin: String, salt: ByteArray): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = factory.generateSecret(spec).encoded
        spec.clearPassword()
        val saltB64 = Base64.getEncoder().encodeToString(salt)
        val hashB64 = Base64.getEncoder().encodeToString(derived)
        return "$saltB64:$hashB64"
    }

    fun verifyPin(pin: String, stored: String): Boolean {
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = runCatching { Base64.getDecoder().decode(parts[0]) }.getOrNull() ?: return false
        val expectedHash = runCatching { Base64.getDecoder().decode(parts[1]) }.getOrNull() ?: return false

        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val actualHash = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return MessageDigest.isEqual(expectedHash, actualHash)
    }
}

/**
 * Manages optional dual PINs (Real + Decoy), intruder selfie toggle, and failed-attempt tracking.
 * When no Real PIN is configured yet, users continue unlocking with BiometricPrompt / device PIN.
 */
@Singleton
class VaultPinManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun hasRealPin(): Boolean = prefs.getString(KEY_REAL_PIN_HASH, null) != null

    fun hasDecoyPin(): Boolean = prefs.getString(KEY_DECOY_PIN_HASH, null) != null

    fun isIntruderSelfieEnabled(): Boolean = prefs.getBoolean(KEY_INTRUDER_ENABLED, true)

    fun setIntruderSelfieEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_INTRUDER_ENABLED, enabled).apply()
    }

    fun getFailedAttempts(): Int = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)

    fun setRealPin(pin: String) {
        require(pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }) {
            "PIN must be $MIN_PIN_LENGTH–$MAX_PIN_LENGTH digits."
        }
        val decoyHash = prefs.getString(KEY_DECOY_PIN_HASH, null)
        require(decoyHash == null || !PinHasher.verifyPin(pin, decoyHash)) {
            "Real PIN cannot match your Decoy PIN."
        }
        val hash = PinHasher.hashPin(pin, PinHasher.generateSalt())
        prefs.edit()
            .putString(KEY_REAL_PIN_HASH, hash)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .apply()
    }

    fun setDecoyPin(pin: String) {
        require(pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }) {
            "PIN must be $MIN_PIN_LENGTH–$MAX_PIN_LENGTH digits."
        }
        val realHash = prefs.getString(KEY_REAL_PIN_HASH, null)
        require(realHash == null || !PinHasher.verifyPin(pin, realHash)) {
            "Decoy PIN must be different from your Real PIN."
        }
        val hash = PinHasher.hashPin(pin, PinHasher.generateSalt())
        prefs.edit().putString(KEY_DECOY_PIN_HASH, hash).apply()
    }

    fun clearDecoyPin() {
        prefs.edit().remove(KEY_DECOY_PIN_HASH).apply()
    }

    fun clearRealPin() {
        prefs.edit()
            .remove(KEY_REAL_PIN_HASH)
            .remove(KEY_DECOY_PIN_HASH)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .apply()
    }

    fun resetFailedAttempts() {
        prefs.edit().putInt(KEY_FAILED_ATTEMPTS, 0).apply()
    }

    /**
     * Records a failed biometric/credential attempt and returns whether intruder selfie should fire.
     */
    fun recordFailedAttempt(): Pair<Int, Boolean> {
        val next = getFailedAttempts() + 1
        prefs.edit().putInt(KEY_FAILED_ATTEMPTS, next).apply()
        val shouldCapture = isIntruderSelfieEnabled() && next >= INTRUDER_THRESHOLD && next % INTRUDER_THRESHOLD == 0
        return next to shouldCapture
    }

    fun verifyPin(pin: String): PinCheckResult {
        val realHash = prefs.getString(KEY_REAL_PIN_HASH, null)
        if (realHash != null && PinHasher.verifyPin(pin, realHash)) {
            resetFailedAttempts()
            return PinCheckResult.UnlockedReal
        }

        val decoyHash = prefs.getString(KEY_DECOY_PIN_HASH, null)
        if (decoyHash != null && PinHasher.verifyPin(pin, decoyHash)) {
            resetFailedAttempts()
            return PinCheckResult.UnlockedDecoy
        }

        val (count, shouldCapture) = recordFailedAttempt()
        return PinCheckResult.Invalid(
            failedAttempts = count,
            triggerIntruderCapture = shouldCapture
        )
    }

    companion object {
        private const val PREFS_NAME = "secure_gallery_vault_pin_prefs"
        private const val KEY_REAL_PIN_HASH = "real_pin_hash"
        private const val KEY_DECOY_PIN_HASH = "decoy_pin_hash"
        private const val KEY_INTRUDER_ENABLED = "intruder_selfie_enabled"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 8
        const val INTRUDER_THRESHOLD = 3
    }
}

