package com.example.securegallery.core.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.securegallery.core.database.dao.VaultDao
import com.example.securegallery.core.database.entity.IntruderLogEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Quietly captures a single front-camera frame after 3 failed vault unlock attempts,
 * encrypts the JPEG bytes straight into the private vault via [VaultCryptoManager]
 * (zero plaintext written to disk or MediaStore), and stores an [IntruderLogEntity].
 */
@Singleton
class IntruderCameraCapture @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cryptoManager: VaultCryptoManager,
    private val vaultDao: VaultDao
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Best-effort silent capture. Always logs the failed attempt even if CAMERA permission
     * is denied or no front camera exists, so the user still sees when someone tried.
     */
    fun captureSilent(
        lifecycleOwner: LifecycleOwner,
        attemptCount: Int,
        authType: String
    ) {
        val logId = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()

        if (!hasCameraPermission()) {
            saveLogOnly(logId, timestamp, attemptCount, authType, encryptedPath = null)
            return
        }

        val mainExecutor = ContextCompat.getMainExecutor(context)
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)

        cameraProviderFuture.addListener({
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                val selector = CameraSelector.DEFAULT_FRONT_CAMERA
                if (!cameraProvider.hasCamera(selector)) {
                    saveLogOnly(logId, timestamp, attemptCount, authType, encryptedPath = null)
                    return@runCatching
                }

                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, imageCapture)

                imageCapture.takePicture(
                    mainExecutor,
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            val jpegBytes = extractJpegBytes(image)
                            image.close()
                            runCatching { cameraProvider.unbindAll() }

                            if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                                scope.launch {
                                    val encryptedPath = runCatching {
                                        cryptoManager.encryptToVault(
                                            vaultId = "intruder_$logId",
                                            source = ByteArrayInputStream(jpegBytes)
                                        ).encryptedFile.absolutePath
                                    }.getOrNull()
                                    vaultDao.insertIntruderLog(
                                        IntruderLogEntity(
                                            id = logId,
                                            timestamp = timestamp,
                                            attemptCount = attemptCount,
                                            authType = authType,
                                            encryptedPhotoPath = encryptedPath,
                                            latitude = null,
                                            longitude = null
                                        )
                                    )
                                }
                            } else {
                                saveLogOnly(logId, timestamp, attemptCount, authType, null)
                            }
                        }

                        override fun onError(exception: ImageCaptureException) {
                            runCatching { cameraProvider.unbindAll() }
                            saveLogOnly(logId, timestamp, attemptCount, authType, null)
                        }
                    }
                )
            }.onFailure {
                saveLogOnly(logId, timestamp, attemptCount, authType, encryptedPath = null)
            }
        }, mainExecutor)
    }

    private fun extractJpegBytes(image: ImageProxy): ByteArray? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return bytes
    }

    private fun saveLogOnly(
        logId: String,
        timestamp: Long,
        attemptCount: Int,
        authType: String,
        encryptedPath: String?
    ) {
        scope.launch {
            vaultDao.insertIntruderLog(
                IntruderLogEntity(
                    id = logId,
                    timestamp = timestamp,
                    attemptCount = attemptCount,
                    authType = authType,
                    encryptedPhotoPath = encryptedPath,
                    latitude = null,
                    longitude = null
                )
            )
        }
    }
}

