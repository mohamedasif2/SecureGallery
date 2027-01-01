package com.example.securegallery.ui.bin

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.securegallery.ui.components.MediaGridTile
import java.io.File
import kotlin.math.ceil

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BinScreen(
    onBack: () -> Unit,
    viewModel: BinViewModel = hiltViewModel()
) {
    val legacyItems by viewModel.binItems.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showEmptyConfirm by remember { mutableStateOf(false) }

    val intentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onSystemActionResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    LaunchedEffect(uiState.pendingIntentSender) {
        val sender = uiState.pendingIntentSender ?: return@LaunchedEffect
        val launched = runCatching {
            intentLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }.isSuccess
        if (!launched) {
            viewModel.onSystemActionResult(false)
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val useSystem = viewModel.isUsingSystemTrash
    val systemItems = uiState.systemTrashItems
    val totalCount = if (useSystem) systemItems.size else legacyItems.size
    val selectedCount = if (useSystem) uiState.selectedSystemIds.size else uiState.selectedIds.size
    val selectionMode = selectedCount > 0

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (selectionMode) {
                        Text("$selectedCount selected")
                    } else {
                        Column {
                            Text("Bin", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (useSystem) "Synced with phone Bin • 30 days" else "Items stay here for 30 days",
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
                    } else {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (selectionMode) {
                        IconButton(onClick = viewModel::restoreSelected) {
                            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restore")
                        }
                        IconButton(onClick = viewModel::deleteSelectedPermanently) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete permanently")
                        }
                    } else if (totalCount > 0) {
                        TextButton(onClick = { showEmptyConfirm = true }) {
                            Text("Empty")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (totalCount == 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Bin is empty",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (useSystem) {
                            "Deleted photos and videos from this app or Google Photos stay here for 30 days."
                        } else {
                            "Deleted photos and videos are kept here for 30 days before being removed permanently."
                        },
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
                if (useSystem) {
                    items(items = systemItems, key = { "sys_${it.id}" }) { item ->
                        val remainingMs = (item.dateExpiresMs - System.currentTimeMillis()).coerceAtLeast(0L)
                        val daysLeft = ceil(remainingMs / (24.0 * 60.0 * 60.0 * 1000.0)).toInt().coerceAtLeast(1)
                        Box {
                            MediaGridTile(
                                model = item.uri,
                                isVideo = item.isVideo,
                                durationMs = item.durationMs,
                                hasLocation = false,
                                isSelected = item.id in uiState.selectedSystemIds,
                                selectionMode = selectionMode,
                                onClick = { viewModel.toggleSystemSelection(item.id) },
                                onLongClick = { viewModel.toggleSystemSelection(item.id) }
                            )
                            DaysLeftBadge(daysLeft = daysLeft, modifier = Modifier.align(Alignment.TopStart))
                        }
                    }
                } else {
                    items(items = legacyItems, key = { "bin_${it.binId}" }) { item ->
                        val remainingMs = (item.expiresAt - System.currentTimeMillis()).coerceAtLeast(0L)
                        val daysLeft = ceil(remainingMs / (24.0 * 60.0 * 60.0 * 1000.0)).toInt().coerceAtLeast(1)
                        Box {
                            MediaGridTile(
                                model = File(item.storedFilePath),
                                isVideo = item.isVideo,
                                durationMs = item.durationMs,
                                hasLocation = false,
                                isSelected = item.binId in uiState.selectedIds,
                                selectionMode = selectionMode,
                                onClick = { viewModel.toggleSelection(item.binId) },
                                onLongClick = { viewModel.toggleSelection(item.binId) }
                            )
                            DaysLeftBadge(daysLeft = daysLeft, modifier = Modifier.align(Alignment.TopStart))
                        }
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Bin?") },
            text = { Text("All $totalCount item(s) will be permanently deleted. This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyConfirm = false
                        viewModel.emptyBin()
                    }
                ) {
                    Text("Empty")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DaysLeftBadge(daysLeft: Int, modifier: Modifier = Modifier) {
    Text(
        text = "${daysLeft}d",
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier
            .padding(4.dp)
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp)
    )
}
