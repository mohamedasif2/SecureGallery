package com.example.securegallery.ui.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.securegallery.core.security.AuthResult
import com.example.securegallery.core.security.BiometricAuthManager
import com.example.securegallery.core.security.FlagSecureEffect
import com.example.securegallery.core.security.findActivity
import com.example.securegallery.domain.model.VaultThumbnailRequest
import com.example.securegallery.ui.components.MediaGridTile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    onOpenVaultItem: (String) -> Unit,
    viewModel: VaultViewModel = hiltViewModel()
) {
    // Block screenshots, screen recording, and Recent-Apps preview thumbnails for the entire Vault.
    FlagSecureEffect(enabled = true)

    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val items by viewModel.allVaultItems.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var promptedThisVisit by remember { mutableStateOf(false) }

    fun requestAuthentication() {
        val activity = context.findActivity() as? FragmentActivity ?: run {
            viewModel.onAuthError("Biometric prompt requires a FragmentActivity host.")
            return
        }
        BiometricAuthManager.authenticate(activity) { result ->
            when (result) {
                AuthResult.Success -> viewModel.onAuthSuccess()
                AuthResult.Cancelled -> viewModel.onAuthError("Authentication cancelled.")
                is AuthResult.Error -> viewModel.onAuthError(result.message)
            }
        }
    }

    // Prompt biometric / PIN every time the Vault is opened while locked.
    LaunchedEffect(uiState.isUnlocked) {
        if (!uiState.isUnlocked && !promptedThisVisit) {
            promptedThisVisit = true
            requestAuthentication()
        }
    }

    // Automatically re-lock when the Activity goes to background (home button, app switcher, screen off).
    // Observe Activity lifecycle rather than NavBackStackEntry so navigating to VaultViewer stays unlocked.
    DisposableEffect(context) {
        val activity = context.findActivity() as? androidx.activity.ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) {
                promptedThisVisit = false
                viewModel.lockVault()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose {
            activity?.lifecycle?.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    if (!uiState.isUnlocked) {
        VaultLockedGate(
            errorMessage = uiState.authError,
            onUnlockClick = { requestAuthentication() }
        )
        return
    }

    val selectionMode = uiState.selectedVaultIds.isNotEmpty()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (selectionMode) {
                        Text("${uiState.selectedVaultIds.size} selected")
                    } else {
                        Column {
                            Text("Private Vault", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${items.size} encrypted item(s) • AES-256-GCM",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (selectionMode) {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                        }
                    }
                },
                actions = {
                    if (selectionMode) {
                        if (uiState.isRestoring) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 16.dp)
                                    .size(22.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            IconButton(onClick = viewModel::restoreSelectedItems) {
                                Icon(
                                    Icons.Rounded.LockOpen,
                                    contentDescription = "Unlock & restore to gallery"
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = {
                                promptedThisVisit = true
                                viewModel.lockVault()
                            }
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Lock Vault now")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Your vault is empty",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Long-press any photo or video in the gallery and tap the lock icon to move and encrypt it here.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                items(items = items, key = { it.vaultId }) { item ->
                    val thumbnailRequest = remember(item.vaultId, item.encryptedFilePath) {
                        VaultThumbnailRequest(
                            vaultId = item.vaultId,
                            encryptedFilePath = item.encryptedFilePath,
                            isVideo = item.isVideo,
                            mimeType = item.mimeType
                        )
                    }

                    MediaGridTile(
                        model = thumbnailRequest,
                        isVideo = item.isVideo,
                        durationMs = item.durationMs,
                        hasLocation = item.latitude != null && item.longitude != null,
                        isSelected = item.vaultId in uiState.selectedVaultIds,
                        selectionMode = selectionMode,
                        disableDiskCache = true, // NEVER write plaintext vault thumbnails to disk!
                        onClick = {
                            if (selectionMode) {
                                viewModel.toggleSelection(item.vaultId)
                            } else {
                                onOpenVaultItem(item.vaultId)
                            }
                        },
                        onLongClick = { viewModel.toggleSelection(item.vaultId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultLockedGate(
    errorMessage: String?,
    onUnlockClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.Fingerprint,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(72.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Private Vault Locked",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = errorMessage
                ?: "Verify your fingerprint, face, or device PIN to decrypt and view your locked media.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onUnlockClick) {
            Text("Authenticate")
        }
    }
}
