package com.example.securegallery

import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.securegallery.core.utils.AppPreferences
import com.example.securegallery.core.utils.AppThemeMode
import com.example.securegallery.core.utils.PermissionManager
import com.example.securegallery.data.repository.GalleryRepository
import com.example.securegallery.domain.model.MediaPermissionLevel
import com.example.securegallery.ui.components.PermissionRequestScreen
import com.example.securegallery.ui.navigation.GalleryNavHost
import com.example.securegallery.ui.theme.SecureGalleryTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Extends [FragmentActivity] as required by AndroidX [androidx.biometric.BiometricPrompt].
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var galleryRepository: GalleryRepository

    @Inject
    lateinit var appPreferences: AppPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val themeMode by appPreferences.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by appPreferences.dynamicColor.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            SecureGalleryTheme(darkTheme = darkTheme, dynamicColor = dynamicColor) {
                var permissionState by remember {
                    mutableStateOf(PermissionManager.checkState(this))
                }
                val lifecycleOwner = LocalLifecycleOwner.current

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    val previousLocation = permissionState.hasMediaLocation
                    val updated = PermissionManager.checkState(this)
                    permissionState = updated

                    if (updated.mediaLevel != MediaPermissionLevel.DENIED) {
                        galleryRepository.startObservingMediaStore()
                        if (!previousLocation && updated.hasMediaLocation) {
                            // Newly granted ACCESS_MEDIA_LOCATION: re-scan EXIF to pull GPS coordinates.
                            lifecycleScope.launch {
                                galleryRepository.rescanExifAndGps()
                            }
                        } else {
                            galleryRepository.triggerSync(replace = true)
                        }
                    }
                }

                // Refresh permission status when returning from system Settings.
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> {
                                val updated = PermissionManager.checkState(this@MainActivity)
                                permissionState = updated
                                if (updated.mediaLevel != MediaPermissionLevel.DENIED) {
                                    galleryRepository.startObservingMediaStore()
                                    galleryRepository.triggerSync(replace = false)
                                }
                            }
                            Lifecycle.Event.ON_DESTROY -> {
                                galleryRepository.stopObservingMediaStore()
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                LaunchedEffect(Unit) {
                    if (permissionState.mediaLevel != MediaPermissionLevel.DENIED) {
                        galleryRepository.startObservingMediaStore()
                        galleryRepository.triggerSync(replace = false)
                    }
                }

                if (permissionState.mediaLevel == MediaPermissionLevel.DENIED) {
                    PermissionRequestScreen(
                        onGrantClick = {
                            permissionLauncher.launch(PermissionManager.requiredPermissions())
                        }
                    )
                } else {
                    GalleryNavHost(
                        permissionState = permissionState,
                        onManageAccess = {
                            permissionLauncher.launch(PermissionManager.manageMediaAccessPermissions())
                        },
                        onMediaEdited = {
                            galleryRepository.triggerSync(replace = true)
                        }
                    )
                }
            }
        }
    }
}

