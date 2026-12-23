package com.example.securegallery.ui.vault

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Size
import com.example.securegallery.core.security.AuthResult
import com.example.securegallery.core.security.BiometricAuthManager
import com.example.securegallery.core.security.FlagSecureEffect
import com.example.securegallery.core.security.VaultPinManager
import com.example.securegallery.core.security.findActivity
import com.example.securegallery.core.utils.DateFormatters
import com.example.securegallery.domain.model.IntruderLog
import com.example.securegallery.domain.model.VaultThumbnailRequest
import com.example.securegallery.domain.model.VaultTier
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val items by viewModel.vaultItems.collectAsStateWithLifecycle()
    val intruderLogs by viewModel.intruderLogs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var promptedThisVisit by remember { mutableStateOf(false) }
    var showSecuritySheet by remember { mutableStateOf(false) }
    var showIntruderLogsSheet by remember { mutableStateOf(false) }
    var showPinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setIntruderSelfieEnabled(true)
        }
    }

    fun requestBiometricAuth() {
        val activity = context.findActivity() as? FragmentActivity ?: run {
            viewModel.onAuthError("Biometric prompt requires a FragmentActivity host.")
            return
        }
        BiometricAuthManager.authenticate(
            activity = activity,
            onAuthFailedAttempt = { viewModel.onBiometricFailed(lifecycleOwner) }
        ) { result ->
            when (result) {
                AuthResult.Success -> viewModel.onBiometricSuccess()
                AuthResult.Cancelled -> viewModel.onAuthError("Authentication cancelled.")
                is AuthResult.Error -> viewModel.onAuthError(result.message)
            }
        }
    }

    // Auto-prompt biometric when no custom Real PIN is configured.
    LaunchedEffect(uiState.isUnlocked, uiState.hasRealPin) {
        if (!uiState.isUnlocked && !uiState.hasRealPin && !promptedThisVisit) {
            promptedThisVisit = true
            requestBiometricAuth()
        }
    }

    // Automatically re-lock when the Activity goes to background (home button, app switcher, screen off).
    DisposableEffect(context) {
        val activity = context.findActivity() as? androidx.activity.ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) {
                promptedThisVisit = false
                showSecuritySheet = false
                showIntruderLogsSheet = false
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
        if (uiState.hasRealPin) {
            VaultPinGate(
                errorMessage = uiState.authError,
                onSubmitPin = { pin -> viewModel.submitPin(pin, lifecycleOwner) },
                onBiometricClick = { requestBiometricAuth() }
            )
        } else {
            VaultLockedGate(
                errorMessage = uiState.authError,
                onUnlockClick = { requestBiometricAuth() }
            )
        }
        return
    }

    val selectionMode = uiState.selectedVaultIds.isNotEmpty()
    val isRealTier = uiState.activeTier == VaultTier.REAL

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
                            IconButton(onClick = { showDeleteConfirm = true }) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = "Delete permanently"
                                )
                            }
                        }
                    } else {
                        // Security settings (Decoy PIN + Intruder Selfie) are strictly hidden in Decoy mode.
                        if (isRealTier) {
                            IconButton(onClick = { showSecuritySheet = true }) {
                                Icon(Icons.Rounded.Settings, contentDescription = "Vault security")
                            }
                        }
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

    if (showSecuritySheet && isRealTier) {
        VaultSecuritySheet(
            hasRealPin = uiState.hasRealPin,
            hasDecoyPin = uiState.hasDecoyPin,
            intruderSelfieEnabled = uiState.intruderSelfieEnabled,
            intruderCount = intruderLogs.size,
            onSetRealPin = { showPinDialogMode = PinDialogMode.REAL },
            onDisableRealPin = { viewModel.clearRealPin() },
            onSetDecoyPin = { showPinDialogMode = PinDialogMode.DECOY },
            onClearDecoyPin = { viewModel.clearDecoyPin() },
            onToggleIntruderSelfie = { enable ->
                if (enable && !viewModel.hasCameraPermission()) {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                } else {
                    viewModel.setIntruderSelfieEnabled(enable)
                }
            },
            onOpenIntruderLogs = {
                showSecuritySheet = false
                showIntruderLogsSheet = true
            },
            onDismiss = { showSecuritySheet = false }
        )
    }

    if (showIntruderLogsSheet && isRealTier) {
        IntruderLogsSheet(
            logs = intruderLogs,
            onDeleteLog = viewModel::deleteIntruderLog,
            onClearAll = viewModel::clearAllIntruderLogs,
            onDismiss = { showIntruderLogsSheet = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete permanently?") },
            text = {
                Text(
                    "${uiState.selectedVaultIds.size} item(s) will be permanently erased from the Vault. This cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteSelectedVaultItems()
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

    showPinDialogMode?.let { mode ->
        SetPinDialog(
            mode = mode,
            onConfirm = { pin ->
                if (mode == PinDialogMode.REAL) {
                    viewModel.setRealPin(pin)
                } else {
                    viewModel.setDecoyPin(pin)
                }
                showPinDialogMode = null
            },
            onDismiss = { showPinDialogMode = null }
        )
    }
}

private enum class PinDialogMode(val title: String, val helper: String) {
    REAL(
        title = "Set Real Vault PIN",
        helper = "Choose a 4–8 digit PIN to unlock your real locked items."
    ),
    DECOY(
        title = "Set Decoy Vault PIN",
        helper = "Choose a different 4–8 digit PIN that opens a separate harmless vault."
    )
}

@Composable
private fun VaultPinGate(
    errorMessage: String?,
    onSubmitPin: (String) -> Boolean,
    onBiometricClick: () -> Unit
) {
    var pin by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Enter PIN",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = errorMessage ?: "Unlock private storage",
            style = MaterialTheme.typography.bodySmall,
            color = if (errorMessage != null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))

        // PIN dots
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val dotCount = pin.length.coerceAtLeast(4)
            repeat(dotCount.coerceAtMost(VaultPinManager.MAX_PIN_LENGTH)) { index ->
                val filled = index < pin.length
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(
                            if (filled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9")
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { digit ->
                        PinKey(label = digit) {
                            if (pin.length < VaultPinManager.MAX_PIN_LENGTH) {
                                pin += digit
                            }
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onBiometricClick,
                    modifier = Modifier.size(68.dp)
                ) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = "Use biometric")
                }
                PinKey(label = "0") {
                    if (pin.length < VaultPinManager.MAX_PIN_LENGTH) {
                        pin += "0"
                    }
                }
                FilledTonalIconButton(
                    onClick = { if (pin.isNotEmpty()) pin = pin.dropLast(1) },
                    modifier = Modifier.size(68.dp)
                ) {
                    Icon(Icons.Rounded.Backspace, contentDescription = "Backspace")
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = {
                if (pin.length >= VaultPinManager.MIN_PIN_LENGTH) {
                    val unlocked = onSubmitPin(pin)
                    if (!unlocked) pin = ""
                }
            },
            enabled = pin.length >= VaultPinManager.MIN_PIN_LENGTH,
            modifier = Modifier.fillMaxWidth(0.7f)
        ) {
            Text("Unlock")
        }
    }
}

@Composable
private fun PinKey(label: String, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(68.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium
        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultSecuritySheet(
    hasRealPin: Boolean,
    hasDecoyPin: Boolean,
    intruderSelfieEnabled: Boolean,
    intruderCount: Int,
    onSetRealPin: () -> Unit,
    onDisableRealPin: () -> Unit,
    onSetDecoyPin: () -> Unit,
    onClearDecoyPin: () -> Unit,
    onToggleIntruderSelfie: (Boolean) -> Unit,
    onOpenIntruderLogs: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Vault Security",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Real Vault PIN", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    Text(
                        if (hasRealPin) "Active (unlocks real vault)" else "Not set (biometric only)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    TextButton(onClick = onSetRealPin) { Text(if (hasRealPin) "Change" else "Set") }
                    if (hasRealPin) {
                        TextButton(onClick = onDisableRealPin) { Text("Disable") }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Decoy Vault PIN", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    Text(
                        if (hasDecoyPin) "Active (opens fake vault)" else "Opens a separate empty/harmless vault",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    TextButton(
                        onClick = onSetDecoyPin,
                        enabled = hasRealPin
                    ) { Text(if (hasDecoyPin) "Change" else "Set") }
                    if (hasDecoyPin) {
                        TextButton(onClick = onClearDecoyPin) { Text("Remove") }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Intruder Selfie", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    Text(
                        "Quietly snaps front camera after 3 wrong attempts (encrypted in vault)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = intruderSelfieEnabled,
                    onCheckedChange = onToggleIntruderSelfie
                )
            }

            OutlinedButton(
                onClick = onOpenIntruderLogs,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("View Intruder Log ($intruderCount)")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntruderLogsSheet(
    logs: List<IntruderLog>,
    onDeleteLog: (IntruderLog) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Intruder Log (${logs.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (logs.isNotEmpty()) {
                    TextButton(onClick = onClearAll) { Text("Clear all") }
                }
            }
            HorizontalDivider()

            if (logs.isEmpty()) {
                Text(
                    text = "No failed unlock attempts recorded.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(logs, key = { it.id }) { log ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (log.encryptedPhotoPath != null) {
                                val req = remember(log.id, log.encryptedPhotoPath) {
                                    ImageRequest.Builder(context)
                                        .data(
                                            VaultThumbnailRequest(
                                                vaultId = "intruder_${log.id}",
                                                encryptedFilePath = log.encryptedPhotoPath,
                                                isVideo = false,
                                                mimeType = "image/jpeg"
                                            )
                                        )
                                        .size(Size(180, 180))
                                        .diskCachePolicy(CachePolicy.DISABLED)
                                        .memoryCachePolicy(CachePolicy.DISABLED)
                                        .build()
                                }
                                AsyncImage(
                                    model = req,
                                    contentDescription = "Intruder photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${log.authType} • Attempt #${log.attemptCount}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = DateFormatters.formatFullDateTime(log.timestamp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteLog(log) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete log")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetPinDialog(
    mode: PinDialogMode,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    val valid = pin.length in VaultPinManager.MIN_PIN_LENGTH..VaultPinManager.MAX_PIN_LENGTH &&
        pin.all { it.isDigit() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(mode.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(mode.helper, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= VaultPinManager.MAX_PIN_LENGTH && it.all(Char::isDigit)) pin = it },
                    label = { Text("4–8 digits") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pin) },
                enabled = valid
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
