package com.example.securegallery.ui.albums

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.securegallery.domain.model.AlbumSummary
import com.example.securegallery.domain.model.CustomAlbum
import com.example.securegallery.ui.components.MediaGridTile

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AlbumsScreen(
    onOpenAlbum: (bucketId: String, bucketName: String) -> Unit,
    onOpenCustomAlbum: (albumId: String, albumName: String) -> Unit,
    onOpenCategory: (category: String, title: String) -> Unit,
    onOpenVault: () -> Unit,
    onOpenBin: () -> Unit,
    viewModel: AlbumsViewModel = hiltViewModel()
) {
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val customAlbums by viewModel.customAlbums.collectAsStateWithLifecycle()
    val favCount by viewModel.favorites.collectAsStateWithLifecycle()
    val videoCount by viewModel.videos.collectAsStateWithLifecycle()
    val screenshotCount by viewModel.screenshots.collectAsStateWithLifecycle()
    val cameraCount by viewModel.cameraMedia.collectAsStateWithLifecycle()
    val downloadCount by viewModel.downloads.collectAsStateWithLifecycle()

    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<CustomAlbum?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    // Hidden entry point: long-press the "Collections" title to open the Vault.
                    Text(
                        text = "Collections",
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = onOpenVault
                        )
                    )
                },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New album"
                        )
                    }
                    IconButton(onClick = onOpenBin) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Bin"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Spec §7: Top row of four large buttons: Favourites, Trash, Locked, Archive
            item(key = "categories_grid", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CategoryTile(
                            icon = Icons.Rounded.Favorite,
                            label = "Favourites",
                            count = favCount.size,
                            modifier = Modifier.weight(1f)
                        ) { onOpenCategory("favorites", "Favourites") }
                        CategoryTile(
                            icon = Icons.Rounded.DeleteOutline,
                            label = "Trash",
                            count = -1,
                            modifier = Modifier.weight(1f)
                        ) { onOpenBin() }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CategoryTile(
                            icon = Icons.Rounded.Lock,
                            label = "Locked",
                            count = -1,
                            modifier = Modifier.weight(1f)
                        ) { onOpenVault() }
                        CategoryTile(
                            icon = Icons.Rounded.Archive,
                            label = "Archive",
                            count = downloadCount.size,
                            modifier = Modifier.weight(1f)
                        ) { onOpenCategory("downloads", "Archive") }
                    }
                }
            }

            // Custom user-created albums
            if (customAlbums.isNotEmpty()) {
                item(key = "custom_header", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "My Albums",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(items = customAlbums, key = { "custom_${it.albumId}" }) { album ->
                    CustomAlbumCard(
                        album = album,
                        onClick = { onOpenCustomAlbum(album.albumId, album.name) },
                        onRename = { renameTarget = album },
                        onDelete = { viewModel.deleteCustomAlbum(album.albumId) }
                    )
                }
            }

            // Device folders / albums
            item(key = "device_header", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "On Device",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(items = albums, key = { "dev_${it.bucketId}" }) { album ->
                AlbumCard(
                    album = album,
                    onClick = { onOpenAlbum(album.bucketId, album.bucketName) }
                )
            }
        }
    }

    if (showCreateDialog) {
        AlbumNameDialog(
            title = "New Album",
            initialName = "",
            confirmLabel = "Create",
            onConfirm = { name ->
                showCreateDialog = false
                viewModel.createCustomAlbum(name)
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    renameTarget?.let { target ->
        AlbumNameDialog(
            title = "Rename Album",
            initialName = target.name,
            confirmLabel = "Save",
            onConfirm = { newName ->
                renameTarget = null
                viewModel.renameCustomAlbum(target.albumId, newName)
            },
            onDismiss = { renameTarget = null }
        )
    }
}

@Composable
private fun CategoryTile(
    icon: ImageVector,
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (count >= 0) {
                    Text(
                        "$count",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomAlbumCard(
    album: CustomAlbum,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val request = remember(album.albumId, album.coverUri) {
        ImageRequest.Builder(context)
            .data(album.coverUri?.let(android.net.Uri::parse))
            .size(Size(360, 360))
            .precision(coil.size.Precision.INEXACT)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (album.coverUri != null) {
                AsyncImage(
                    model = request,
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Album options",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete album") },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${album.itemCount}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AlbumCard(
    album: AlbumSummary,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    // Keyed on both bucketId and coverUri so deleted covers swap immediately to the newest photo.
    val request = remember(album.bucketId, album.coverUri) {
        ImageRequest.Builder(context)
            .data(android.net.Uri.parse(album.coverUri))
            .size(Size(360, 360))
            .precision(coil.size.Precision.INEXACT)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = request,
            contentDescription = album.bucketName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = album.bucketName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${album.itemCount}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AlbumNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Album name") },
                singleLine = true
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    bucketId: String,
    bucketName: String,
    hasMediaLocationPermission: Boolean,
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: AlbumsViewModel = hiltViewModel()
) {
    val pagingFlow = remember(bucketId) { viewModel.albumMedia(bucketId) }
    val lazyItems = pagingFlow.collectAsLazyPagingItems()
    val uiState by viewModel.detailUiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onDeleteRequestResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(uiState.pendingLock) {
        val pending = uiState.pendingLock ?: return@LaunchedEffect
        val launched = runCatching {
            deleteLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        }.isSuccess
        if (!launched) {
            viewModel.onDeleteRequestResult(false)
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val selectionMode = uiState.selectedIds.isNotEmpty()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (selectionMode) {
                        Text("${uiState.selectedIds.size} selected")
                    } else {
                        Text(bucketName, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                        if (uiState.isLocking) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 16.dp)
                                    .size(22.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            IconButton(
                                onClick = {
                                    viewModel.moveSelectedToBin(hasMediaLocationPermission)
                                }
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Move to Bin")
                            }
                            IconButton(
                                onClick = {
                                    viewModel.lockSelectedItems(hasMediaLocationPermission)
                                }
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Lock to Vault")
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            items(
                count = lazyItems.itemCount,
                key = lazyItems.itemKey { it.id }
            ) { index ->
                val item = lazyItems[index] ?: return@items
                MediaGridTile(
                    model = item.uri,
                    isVideo = item.isVideo,
                    durationMs = item.durationMs,
                    hasLocation = item.latitude != null && item.longitude != null,
                    isSelected = item.id in uiState.selectedIds,
                    selectionMode = selectionMode,
                    onClick = {
                        if (selectionMode) {
                            viewModel.toggleSelection(item.id)
                        } else {
                            onOpenMedia(item.id)
                        }
                    },
                    onLongClick = { viewModel.toggleSelection(item.id) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryMediaScreen(
    category: String,
    title: String,
    isCustomAlbum: Boolean = false,
    onBack: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: AlbumsViewModel = hiltViewModel()
) {
    val itemsFlow = remember(category, isCustomAlbum) {
        if (isCustomAlbum) {
            viewModel.customAlbumMedia(category)
        } else {
            when (category) {
                "favorites" -> viewModel.favorites
                "videos" -> viewModel.videos
                "screenshots" -> viewModel.screenshots
                "camera" -> viewModel.cameraMedia
                "downloads" -> viewModel.downloads
                else -> viewModel.favorites
            }
        }
    }
    val items by itemsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val uiState by viewModel.detailUiState.collectAsStateWithLifecycle()
    val selectionMode = uiState.selectedIds.isNotEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (selectionMode) Text("${uiState.selectedIds.size} selected")
                    else Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    if (selectionMode) {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel")
                        }
                    } else {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (selectionMode && isCustomAlbum) {
                        IconButton(onClick = { viewModel.removeSelectedFromCustomAlbum(category) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove from album")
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
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No items here yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                items(items = items, key = { it.id }) { item ->
                    MediaGridTile(
                        model = item.uri,
                        isVideo = item.isVideo,
                        durationMs = item.durationMs,
                        hasLocation = item.latitude != null && item.longitude != null,
                        isSelected = item.id in uiState.selectedIds,
                        selectionMode = selectionMode,
                        onClick = {
                            if (selectionMode) viewModel.toggleSelection(item.id)
                            else onOpenMedia(item.id)
                        },
                        onLongClick = { viewModel.toggleSelection(item.id) }
                    )
                }
            }
        }
    }
}
