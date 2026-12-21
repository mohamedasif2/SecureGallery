package com.example.securegallery.core.utils

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

object Sha256Utils {

    private const val BUFFER_SIZE = 64 * 1024

    /**
     * Copies bytes from [input] to [output] while computing the SHA-256 digest of the
     * transferred bytes in a single streaming pass (safe for multi-GB videos).
     *
     * @return Pair of (byteCount, lowercaseHexSha256).
     */
    fun copyAndDigest(input: InputStream, output: OutputStream): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        var totalBytes = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
            output.write(buffer, 0, read)
            totalBytes += read
        }
        output.flush()
        return totalBytes to digest.digest().toHexString()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).toHexString()
    }

    private fun ByteArray.toHexString(): String {
        val chars = CharArray(size * 2)
        val hex = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }
}

