package com.example.securegallery.ui.timeline

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import com.example.securegallery.core.utils.DateFormatters
import com.example.securegallery.domain.model.MediaItem
import com.example.securegallery.domain.model.MediaPermissionLevel
import com.example.securegallery.domain.model.PermissionState
import com.example.securegallery.ui.components.MediaGridTile
import com.example.securegallery.ui.components.PartialAccessBanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun TimelineScreen(
    permissionState: PermissionState,
    onManageAccess: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    onOpenCreate: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onSelectionModeChanged: (Boolean) -> Unit = {},
    viewModel: TimelineViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val rows by viewModel.timelineRows.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isListView by viewModel.isListView.collectAsStateWithLifecycle()
    val gridColumns by viewModel.gridColumns.collectAsStateWithLifecycle()
    val customAlbums by viewModel.customAlbums.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var showAlbumPicker by remember { mutableStateOf(false) }
    var showGridMenu by remember { mutableStateOf(false) }
    var activeMemory by remember { mutableStateOf<MemoryCard?>(null) }

    val selectionMode = uiState.selectedIds.isNotEmpty()
    LaunchedEffect(selectionMode) {
        onSelectionModeChanged(selectionMode)
    }

    // Track scroll direction so top bar hides on scroll down and returns on scroll up.
    var prevIndex by remember { mutableIntStateOf(0) }
    var prevOffset by remember { mutableIntStateOf(0) }
    var topBarVisible by remember { mutableStateOf(true) }
    LaunchedEffect(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, selectionMode) {
        if (selectionMode) {
            topBarVisible = true
            return@LaunchedEffect
        }
        val currIndex = listState.firstVisibleItemIndex
        val currOffset = listState.firstVisibleItemScrollOffset
        if (currIndex == 0 && currOffset < 40) {
            topBarVisible = true
        } else if (currIndex > prevIndex || (currIndex == prevIndex && currOffset > prevOffset + 24)) {
            topBarVisible = false
        } else if (currIndex < prevIndex || (currIndex == prevIndex && currOffset < prevOffset - 24)) {
            topBarVisible = true
        }
        prevIndex = currIndex
        prevOffset = currOffset
    }

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onDeleteRequestResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(uiState.pendingDelete) {
        val pending = uiState.pendingDelete ?: return@LaunchedEffect
        val launched = runCatching {
            deleteRequestLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        }.isSuccess
        if (!launched) viewModel.onDeleteRequestResult(false)
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (rows.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "No photos or videos yet",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "New photos and downloads appear here automatically.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            var isDraggingThumb by remember { mutableStateOf(false) }
            var dragFraction by remember { mutableFloatStateOf(0f) }
            var dragPreviewIndex by remember { mutableIntStateOf(-1) }
            var showMonthBubble by remember { mutableStateOf(false) }
            val dragTargetFlow = remember { MutableStateFlow(-1) }

            LaunchedEffect(Unit) {
                dragTargetFlow.collectLatest { target ->
                    if (target >= 0 && rows.isNotEmpty()) {
                        listState.scrollToItem(target.coerceIn(0, rows.lastIndex))
                    }
                }
            }

            val scrollFraction by remember {
                derivedStateOf {
                    val last = (rows.size - 1).coerceAtLeast(1)
                    (listState.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f)
                }
            }

            val rawFraction = if (isDraggingThumb) dragFraction else scrollFraction
            val smoothFraction by animateFloatAsState(
                targetValue = rawFraction,
                animationSpec = if (isDraggingThumb) {
                    spring<Float>(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy)
                } else {
                    spring<Float>(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy)
                },
                label = "fastScrollFraction"
            )

            val activeRow by remember {
                derivedStateOf {
                    if (rows.isEmpty()) null
                    else {
                        val idx = (if (isDraggingThumb && dragPreviewIndex >= 0) dragPreviewIndex else listState.firstVisibleItemIndex)
                            .coerceIn(0, rows.lastIndex)
                        rows[idx]
                    }
                }
            }

            LaunchedEffect(isDraggingThumb) {
                if (isDraggingThumb) {
                    showMonthBubble = true
                } else {
                    delay(700L)
                    showMonthBubble = false
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                val thumbHeightDp = 48.dp
                val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
                val usableHeightPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
                val topInsetDp = 76.dp

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = topInsetDp, bottom = 112.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (permissionState.mediaLevel == MediaPermissionLevel.PARTIAL) {
                        item(key = "partial_banner") {
                            PartialAccessBanner(onManageAccess = onManageAccess)
                        }
                    }

                    items(
                        items = rows,
                        key = { it.stableKey },
                        contentType = { row ->
                            when (row) {
                                is TimelineRow.MemoriesStrip -> "memories"
                                is TimelineRow.Header -> "header"
                                is TimelineRow.GridRow -> "grid_row"
                                is TimelineRow.ListRow -> "list_row"
                            }
                        }
                    ) { row ->
                        when (row) {
                            is TimelineRow.MemoriesStrip -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    row.cards.forEach { card ->
                                        MemoryHighlightCard(
                                            card = card,
                                            onClick = { activeMemory = card }
                                        )
                                    }
                                }
                            }
                            is TimelineRow.Header -> {
                                val allSelected = row.dayItemIds.isNotEmpty() &&
                                    row.dayItemIds.all { it in uiState.selectedIds }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = row.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        row.placeHint?.let { place ->
                                            Text(
                                                text = place,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.toggleSelectDay(row.dayItemIds) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (allSelected) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                            contentDescription = "Select all for ${row.title}",
                                            tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            is TimelineRow.GridRow -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    for (i in 0 until gridColumns) {
                                        if (i < row.items.size) {
                                            val item = row.items[i]
                                            MediaGridTile(
                                                model = item.uri,
                                                isVideo = item.isVideo,
                                                durationMs = item.durationMs,
                                                hasLocation = false,
                                                isFavorite = item.isFavorite,
                                                isSelected = item.id in uiState.selectedIds,
                                                selectionMode = selectionMode,
                                                onClick = {
                                                    if (selectionMode) viewModel.toggleSelection(item.id)
                                                    else onOpenMedia(item.id)
                                                },
                                                onLongClick = { viewModel.toggleSelection(item.id) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            Spacer(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1f)
                                            )
                                        }
                                    }
                                }
                            }
                            is TimelineRow.ListRow -> {
                                MediaListRow(
                                    item = row.item,
                                    isSelected = row.item.id in uiState.selectedIds,
                                    onClick = {
                                        if (selectionMode) viewModel.toggleSelection(row.item.id)
                                        else onOpenMedia(row.item.id)
                                    }
                                )
                            }
                        }
                    }
                }

                // Small floating date pill while scrolling slowly (top-center)
                AnimatedVisibility(
                    visible = !topBarVisible && listState.isScrollInProgress && !isDraggingThumb && activeRow != null,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(250)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shadowElevation = 4.dp
                    ) {
                        Text(
                            text = activeRow?.dateLabel.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                // Fast scroller on right edge with floating Month + Year bubble
                if (rows.size > 6) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(34.dp)
                            .pointerInput(rows.size, trackHeightPx) {
                                detectVerticalDragGestures(
                                    onDragStart = { offset ->
                                        isDraggingThumb = true
                                        val f = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                                        dragFraction = f
                                        val target = (f * (rows.size - 1)).roundToInt()
                                            .coerceIn(0, (rows.size - 1).coerceAtLeast(0))
                                        dragPreviewIndex = target
                                        dragTargetFlow.value = target
                                    },
                                    onVerticalDrag = { change, _ ->
                                        change.consume()
                                        val f = (change.position.y / trackHeightPx).coerceIn(0f, 1f)
                                        dragFraction = f
                                        val target = (f * (rows.size - 1)).roundToInt()
                                            .coerceIn(0, (rows.size - 1).coerceAtLeast(0))
                                        if (target != dragPreviewIndex) {
                                            dragPreviewIndex = target
                                            dragTargetFlow.value = target
                                        }
                                    },
                                    onDragEnd = {
                                        isDraggingThumb = false
                                        dragPreviewIndex = -1
                                    },
                                    onDragCancel = {
                                        isDraggingThumb = false
                                        dragPreviewIndex = -1
                                    }
                                )
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset { IntOffset(0, (smoothFraction * usableHeightPx).roundToInt()) }
                                .padding(end = 3.dp)
                                .width(if (isDraggingThumb) 8.dp else 5.dp)
                                .height(thumbHeightDp)
                                .background(
                                    color = if (isDraggingThumb) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(999.dp)
                                )
                        )
                    }

                    if (showMonthBubble && activeRow != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                            shape = RoundedCornerShape(999.dp),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset {
                                    IntOffset(
                                        x = -with(density) { 44.dp.roundToPx() },
                                        y = (smoothFraction * usableHeightPx).roundToInt()
                                    )
                                }
                        ) {
                            Text(
                                text = activeRow?.monthYearLabel.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Top Bar: hides on scroll down, returns on scroll up; switches to selection header in selection mode
        AnimatedVisibility(
            visible = topBarVisible || selectionMode,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = if (selectionMode) 8.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectionMode) {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            text = "${uiState.selectedIds.size}",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Text(
                            text = "Gallery",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f)
                        )
                        Box {
                            IconButton(onClick = { showGridMenu = true }) {
                                Icon(Icons.Outlined.GridView, contentDescription = "Grid size")
                            }
                            DropdownMenu(
                                expanded = showGridMenu,
                                onDismissRequest = { showGridMenu = false }
                            ) {
                                listOf(2 to "Large (2)", 3 to "Comfortable (3)", 4 to "Standard (4)", 5 to "Compact (5)").forEach { (cols, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            showGridMenu = false
                                            viewModel.setGridColumns(cols)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(if (isListView) "Switch to Grid" else "Switch to List") },
                                    onClick = {
                                        showGridMenu = false
                                        viewModel.toggleListView()
                                    }
                                )
                            }
                        }
                        IconButton(onClick = onOpenCreate) {
                            Icon(Icons.Outlined.Add, contentDescription = "Create")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            onClick = onOpenSettings,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Person,
                                    contentDescription = "Settings",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Selection mode bottom action sheet bar (replaces floating pill nav)
        AnimatedVisibility(
            visible = selectionMode,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        SelectionAction(Icons.Outlined.Share, "Share") {
                            scope.launch {
                                val selected = viewModel.getSelectedItems()
                                if (selected.isNotEmpty()) {
                                    val uris = ArrayList(selected.map { Uri.parse(it.uri) })
                                    val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                        type = "*/*"
                                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share")) }
                                }
                            }
                        }
                        if (customAlbums.isNotEmpty()) {
                            SelectionAction(Icons.Outlined.PlaylistAdd, "Add to") { showAlbumPicker = true }
                        }
                        SelectionAction(Icons.Outlined.FavoriteBorder, "Favourite") { viewModel.favoriteSelected() }
                        SelectionAction(Icons.Outlined.Lock, "Lock") { viewModel.lockSelectedItems(permissionState.hasMediaLocation) }
                        SelectionAction(Icons.Outlined.DeleteOutline, "Trash") { viewModel.moveSelectedToBin(permissionState.hasMediaLocation) }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (selectionMode) 88.dp else 96.dp)
        )
    }

    if (showAlbumPicker) {
        AlertDialog(
            onDismissRequest = { showAlbumPicker = false },
            title = { Text("Add to album") },
            text = {
                Column {
                    customAlbums.forEach { album ->
                        TextButton(
                            onClick = {
                                showAlbumPicker = false
                                viewModel.addSelectedToAlbum(album.albumId)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(album.name, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAlbumPicker = false }) { Text("Cancel") }
            }
        )
    }

    activeMemory?.let { memory ->
        MemoryStoryOverlay(
            memory = memory,
            onDismiss = { activeMemory = null }
        )
    }
}

@Composable
private fun SelectionAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun MemoryHighlightCard(
    card: MemoryCard,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val coverUri = card.items.firstOrNull()?.uri ?: return
    val req = remember(coverUri) {
        ImageRequest.Builder(context)
            .data(Uri.parse(coverUri))
            .size(Size(280, 380))
            .precision(Precision.INEXACT)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }
    Box(
        modifier = Modifier
            .width(126.dp)
            .height(172.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = req,
            contentDescription = card.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 2
            )
            Text(
                text = card.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MemoryStoryOverlay(
    memory: MemoryCard,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    var isPaused by remember { mutableStateOf(false) }
    val progress = remember(index) { Animatable(0f) }

    LaunchedEffect(index, isPaused) {
        if (!isPaused) {
            progress.animateTo(1f, animationSpec = tween(((1f - progress.value) * 3500).toInt().coerceAtLeast(100)))
            if (index < memory.items.lastIndex) index++
            else onDismiss()
        }
    }

    val current = memory.items.getOrNull(index) ?: return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(memory.items.size) {
                detectTapGestures(
                    onPress = {
                        isPaused = true
                        tryAwaitRelease()
                        isPaused = false
                    },
                    onTap = { offset ->
                        if (offset.x < size.width / 3f) {
                            if (index > 0) index--
                        } else {
                            if (index < memory.items.lastIndex) index++
                            else onDismiss()
                        }
                    }
                )
            }
    ) {
        AsyncImage(
            model = remember(current.uri) {
                ImageRequest.Builder(context)
                    .data(Uri.parse(current.uri))
                    .size(Size.ORIGINAL)
                    .build()
            },
            contentDescription = current.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                memory.items.indices.forEach { i ->
                    val value = when {
                        i < index -> 1f
                        i == index -> progress.value
                        else -> 0f
                    }
                    LinearProgressIndicator(
                        progress = { value },
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.35f),
                        modifier = Modifier
                            .weight(1f)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(memory.title, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(DateFormatters.formatFullDateTime(current.effectiveDate), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close story", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun MediaListRow(
    item: MediaItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val req = remember(item.uri) {
        ImageRequest.Builder(context)
            .data(Uri.parse(item.uri))
            .size(Size(180, 180))
            .precision(Precision.INEXACT)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }
    Surface(
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = req,
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${DateFormatters.formatFullDateTime(item.effectiveDate)} • ${DateFormatters.formatFileSize(item.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
