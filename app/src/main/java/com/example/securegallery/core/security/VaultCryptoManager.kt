package com.example.securegallery.core.security

import android.content.Context
import com.example.securegallery.core.utils.Sha256Utils
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.config.TinkConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.streamingaead.StreamingAeadKeyTemplates
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.channels.SeekableByteChannel
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

data class EncryptedFileResult(
    val encryptedFile: File,
    val plaintextSizeBytes: Long,
    val sha256: String
)

/**
 * Hardware-backed Streaming AEAD vault encryption using Android Keystore + Google Tink
 * (`AES256_GCM_HKDF_4KB`). Encrypts/decrypts raw file bytes in 4 KB chunks so:
 * - Multi-GB videos never load fully into RAM.
 * - Original EXIF metadata stays intact byte-for-byte inside the encrypted file.
 * - `vaultId` is bound as Associated Data (AAD) to prevent ciphertext swapping.
 */
@Singleton
class VaultCryptoManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val vaultDir: File by lazy {
        File(context.filesDir, VAULT_DIRECTORY_NAME).apply {
            if (!exists()) mkdirs()
            // Belt-and-suspenders: ensure media scanners never index vault contents.
            val noMedia = File(this, ".nomedia")
            if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
        }
    }

    private val streamingAead: StreamingAead by lazy {
        TinkConfig.register()
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_PREF_NAME, KEYSET_PREF_FILE)
            .withMasterKeyUri(MASTER_KEY_URI)
            .withKeyTemplate(StreamingAeadKeyTemplates.AES256_GCM_HKDF_4KB)
            .build()
            .keysetHandle
        keysetHandle.getPrimitive(StreamingAead::class.java)
    }

    fun encryptedFileFor(vaultId: String): File {
        return File(vaultDir, "$vaultId.enc")
    }

    /**
     * Streams raw plaintext bytes from [source] directly into an encrypted `.enc` file
     * inside app-private storage while computing SHA-256 of the plaintext in one pass.
     */
    fun encryptToVault(vaultId: String, source: InputStream): EncryptedFileResult {
        val destFile = encryptedFileFor(vaultId)
        val tempFile = File(vaultDir, "$vaultId.enc.tmp")
        val aad = associatedDataFor(vaultId)

        try {
            val (plainSize, sha256) = FileOutputStream(tempFile).use { fos ->
                streamingAead.newEncryptingStream(fos, aad).use { encStream ->
                    Sha256Utils.copyAndDigest(source, encStream)
                }
            }

            if (plainSize <= 0L || !tempFile.exists() || tempFile.length() == 0L) {
                throw IllegalStateException("Encryption produced an empty file for $vaultId")
            }

            if (destFile.exists()) {
                destFile.delete()
            }
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }

            return EncryptedFileResult(
                encryptedFile = destFile,
                plaintextSizeBytes = plainSize,
                sha256 = sha256
            )
        } catch (t: Throwable) {
            tempFile.delete()
            destFile.delete()
            throw t
        }
    }

    /**
     * Opens a streaming decrypting [InputStream] over the encrypted vault file.
     * Caller is responsible for closing the stream.
     */
    fun openDecryptingStream(vaultId: String, encryptedFilePath: String? = null): InputStream {
        val file = encryptedFilePath?.let { File(it) } ?: encryptedFileFor(vaultId)
        val fis = FileInputStream(file)
        return try {
            streamingAead.newDecryptingStream(fis, associatedDataFor(vaultId))
        } catch (t: Throwable) {
            fis.close()
            throw t
        }
    }

    /**
     * Opens a random-access [SeekableByteChannel] over the encrypted vault file.
     * Used by Media3 ExoPlayer and in-memory video thumbnail extraction so large videos
     * can seek smoothly without ever writing decrypted bytes to disk.
     */
    fun openSeekableDecryptingChannel(
        vaultId: String,
        encryptedFilePath: String? = null
    ): SeekableByteChannel {
        val file = encryptedFilePath?.let { File(it) } ?: encryptedFileFor(vaultId)
        val fileChannel = FileInputStream(file).channel
        return try {
            streamingAead.newSeekableDecryptingChannel(fileChannel, associatedDataFor(vaultId))
        } catch (t: Throwable) {
            fileChannel.close()
            throw t
        }
    }

    /**
     * Decrypts an encrypted image strictly into memory for display/thumbnail decoding.
     * Never writes plaintext to disk or cache directories.
     */
    fun decryptToByteArray(
        vaultId: String,
        encryptedFilePath: String? = null,
        maxBytes: Int = MAX_IN_MEMORY_IMAGE_BYTES
    ): ByteArray {
        openDecryptingStream(vaultId, encryptedFilePath).use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IllegalStateException("Vault image exceeds in-memory limit ($maxBytes bytes)")
                }
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }
    }

    fun deleteEncryptedFile(vaultId: String, encryptedFilePath: String? = null): Boolean {
        val file = encryptedFilePath?.let { File(it) } ?: encryptedFileFor(vaultId)
        return if (file.exists()) file.delete() else true
    }

    private fun associatedDataFor(vaultId: String): ByteArray {
        return "secure_gallery_vault_v1:$vaultId".toByteArray(StandardCharsets.UTF_8)
    }

    companion object {
        private const val VAULT_DIRECTORY_NAME = "vault"
        private const val KEYSET_PREF_NAME = "vault_streaming_keyset"
        private const val KEYSET_PREF_FILE = "secure_gallery_tink_keyset"
        private const val MASTER_KEY_URI = "android-keystore://secure_gallery_vault_master_key"
        private const val MAX_IN_MEMORY_IMAGE_BYTES = 64 * 1024 * 1024 // 64 MB safety cap
    }
}

