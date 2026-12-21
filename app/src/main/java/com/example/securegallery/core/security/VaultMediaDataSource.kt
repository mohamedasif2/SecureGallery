package com.example.securegallery.core.security

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import kotlin.math.min

/**
 * Custom Media3 [DataSource] that streams and seeks directly over a Tink-encrypted
 * vault file via [SeekableByteChannel]. Zero plaintext bytes are ever written to disk.
 *
 * URI format: `vault://<vaultId>`
 */
@OptIn(UnstableApi::class)
class VaultMediaDataSource(
    private val cryptoManager: VaultCryptoManager
) : BaseDataSource(/* isNetwork = */ false) {

    private var channel: SeekableByteChannel? = null
    private var uri: Uri? = null
    private var bytesRemaining: Long = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val vaultId = dataSpec.uri.host
            ?: dataSpec.uri.path?.trimStart('/')
            ?: throw IOException("Invalid vault URI: ${dataSpec.uri}")

        transferInitializing(dataSpec)

        val decryptChannel = cryptoManager.openSeekableDecryptingChannel(vaultId)
        val totalSize = decryptChannel.size()
        if (dataSpec.position > totalSize) {
            decryptChannel.close()
            throw IOException("Requested position ${dataSpec.position} exceeds size $totalSize")
        }

        decryptChannel.position(dataSpec.position)
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else {
            totalSize - dataSpec.position
        }

        channel = decryptChannel
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val activeChannel = channel ?: throw IOException("VaultMediaDataSource is not open")
        val bytesToRead = min(length.toLong(), bytesRemaining).toInt()
        val byteBuffer = ByteBuffer.wrap(buffer, offset, bytesToRead)
        val bytesRead = activeChannel.read(byteBuffer)

        if (bytesRead == -1) return C.RESULT_END_OF_INPUT
        bytesRemaining -= bytesRead
        bytesTransferred(bytesRead)
        return bytesRead
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try {
            channel?.close()
        } finally {
            channel = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    class Factory(
        private val cryptoManager: VaultCryptoManager
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = VaultMediaDataSource(cryptoManager)
    }

    companion object {
        fun buildUri(vaultId: String): Uri = Uri.parse("vault://$vaultId")
    }
}

