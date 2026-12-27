package com.example.securegallery.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.securegallery.core.security.FlagSecureEffect
import com.example.securegallery.core.security.VaultMediaDataSource
import com.example.securegallery.core.security.findActivity
import com.example.securegallery.domain.model.VaultItem
import com.example.securegallery.domain.model.VaultThumbnailRequest
import com.example.securegallery.ui.components.MediaMetadataSheet
import com.example.securegallery.ui.components.VideoPlayerView
import com.example.securegallery.ui.components.ZoomableImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultViewerScreen(
    vaultId: String,
    onBack: () -> Unit,
    viewModel: VaultViewModel = hiltViewModel()
) {
    // Keep screenshots & Recents blocked while inspecting locked media.
    FlagSecureEffect(enabled = true)

    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var item by remember(vaultId) { mutableStateOf<VaultItem?>(null) }
    var showChrome by remember { mutableStateOf(true) }
    var showMetadataSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Exit viewer immediately when the Activity goes to background so user must re-authenticate.
    DisposableEffect(context) {
        val activity = context.findActivity() as? androidx.activity.ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) {
                onBack()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(vaultId) {
        item = viewModel.getVaultItemById(vaultId)
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val vaultDataSourceFactory = remember(viewModel.vaultCryptoManager) {
        VaultMediaDataSource.Factory(viewModel.vaultCryptoManager)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { showChrome = !showChrome },
        contentAlignment = Alignment.Center
    ) {
        val current = item
        if (current == null) {
            CircularProgressIndicator(color = Color.White)
        } else if (current.isVideo) {
            // Seekable streaming decryption straight from Tink channel — zero plaintext on disk.
            VideoPlayerView(
                uri = VaultMediaDataSource.buildUri(current.vaultId),
                customDataSourceFactory = vaultDataSourceFactory,
                autoPlay = true
            )
        } else {
            val request = remember(current.vaultId, current.encryptedFilePath) {
                VaultThumbnailRequest(
                    vaultId = current.vaultId,
                    encryptedFilePath = current.encryptedFilePath,
                    isVideo = false,
                    mimeType = current.mimeType
                )
            }
            ZoomableImage(
                model = request,
                contentDescription = current.originalDisplayName,
                disableDiskCache = true
            )
        }

        if (showChrome) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = item?.originalDisplayName ?: "Vault",
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                item?.let { current ->
                    IconButton(onClick = { showMetadataSheet = true }) {
                        Icon(Icons.Rounded.Info, contentDescription = "Details", tint = Color.White)
                    }
                    if (uiState.isRestoring) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .size(22.dp)
                        )
                    } else {
                        IconButton(
                            onClick = {
                                viewModel.restoreSingleItem(current) {
                                    onBack()
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = "Unlock & restore", tint = Color.White)
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete permanently", tint = Color.White)
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        )
    }

    val current = item
    if (showDeleteConfirm && current != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete permanently?") },
            text = { Text("\"${current.originalDisplayName}\" will be permanently erased from the Vault. This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteSingleVaultItem(current) {
                            onBack()
                        }
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showMetadataSheet && current != null) {
        MediaMetadataSheet(
            displayName = current.originalDisplayName,
            albumOrPath = current.originalRelativePath,
            mimeType = current.mimeType,
            width = current.width,
            height = current.height,
            sizeBytes = current.sizeBytes,
            effectiveDate = current.effectiveDate,
            dateSourceLabel = current.dateSource.label,
            dateTaken = current.originalDateTaken,
            exifDateOriginal = null,
            dateModified = current.originalDateModified,
            latitude = current.latitude,
            longitude = current.longitude,
            onDismiss = { showMetadataSheet = false }
        )
    }
}
