package com.example.securegallery.ui.timeline

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.example.securegallery.core.utils.DateFormatters
import com.example.securegallery.domain.model.MediaPermissionLevel
import com.example.securegallery.domain.model.PermissionState
import com.example.securegallery.ui.components.MediaGridTile
import com.example.securegallery.ui.components.PartialAccessBanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(
    permissionState: PermissionState,
    onManageAccess: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: TimelineViewModel = hiltViewModel()
) {
    val lazyItems = viewModel.timelinePagingFlow.collectAsLazyPagingItems()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalCount.collectAsStateWithLifecycle()
    val pendingExifCount by viewModel.pendingExifCount.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onDeleteRequestResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(uiState.pendingDelete) {
        val pending = uiState.pendingDelete ?: return@LaunchedEffect
        deleteRequestLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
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
                        Column {
                            Text("Photos", fontWeight = FontWeight.SemiBold)
                            if (totalCount > 0) {
                                Text(
                                    text = "$totalCount items",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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
                        if (uiState.isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 16.dp)
                                    .size(22.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            IconButton(
                                onClick = {
                                    viewModel.moveSelectedToBin(permissionState.hasMediaLocation)
                                }
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Move to Bin")
                            }
                            IconButton(
                                onClick = {
                                    viewModel.lockSelectedItems(permissionState.hasMediaLocation)
                                }
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Lock to Vault")
                            }
                        }
                    } else {
                        IconButton(onClick = { viewModel.triggerSync(replace = true) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh gallery")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (permissionState.mediaLevel == MediaPermissionLevel.PARTIAL) {
                PartialAccessBanner(onManageAccess = onManageAccess)
            }

            if (pendingExifCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Indexing dates & GPS ($pendingExifCount remaining)…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (lazyItems.itemCount == 0) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No photos or videos found yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                var isDraggingThumb by remember { mutableStateOf(false) }
                var dragFraction by remember { mutableFloatStateOf(0f) }
                var showBubble by remember { mutableStateOf(false) }

                val scrollFraction by remember {
                    derivedStateOf {
                        val total = lazyItems.itemCount
                        if (total <= 1) 0f
                        else (gridState.firstVisibleItemIndex.toFloat() / (total - 1).coerceAtLeast(1))
                            .coerceIn(0f, 1f)
                    }
                }

                // Current date/month/year label synced to the active scroll position
                val currentDateLabel by remember {
                    derivedStateOf {
                        val total = lazyItems.itemCount
                        if (total == 0) return@derivedStateOf ""
                        val idx = gridState.firstVisibleItemIndex.coerceIn(0, total - 1)
                        val entry = lazyItems.peek(idx)
                        when (entry) {
                            is TimelineGridItem.Header -> entry.title
                            is TimelineGridItem.Media -> DateFormatters.formatSectionHeader(entry.item.effectiveDate)
                            null -> ""
                        }
                    }
                }

                LaunchedEffect(gridState.isScrollInProgress, isDraggingThumb) {
                    if (gridState.isScrollInProgress || isDraggingThumb) {
                        showBubble = true
                    } else {
                        delay(1_100L)
                        showBubble = false
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                    val thumbHeightDp = 52.dp
                    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
                    val usableHeightPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
                    val activeFraction = if (isDraggingThumb) dragFraction else scrollFraction

                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(4),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            count = lazyItems.itemCount,
                            key = lazyItems.itemKey { it.stableKey },
                            contentType = lazyItems.itemContentType { item ->
                                when (item) {
                                    is TimelineGridItem.Header -> "header"
                                    is TimelineGridItem.Media -> if (item.item.isVideo) "video" else "image"
                                }
                            },
                            span = { index ->
                                when (lazyItems.peek(index)) {
                                    is TimelineGridItem.Header -> GridItemSpan(maxLineSpan)
                                    else -> GridItemSpan(1)
                                }
                            }
                        ) { index ->
                            when (val entry = lazyItems[index]) {
                                is TimelineGridItem.Header -> {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                                is TimelineGridItem.Media -> {
                                    val item = entry.item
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
                                null -> {
                                    Box(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }

                    // Right-side fast-scroll line + draggable thumb + synced date/month/year bubble
                    if (lazyItems.itemCount > 16) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(32.dp)
                                .pointerInput(lazyItems.itemCount, usableHeightPx) {
                                    detectVerticalDragGestures(
                                        onDragStart = { offset ->
                                            isDraggingThumb = true
                                            val f = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                                            dragFraction = f
                                            val target = (f * (lazyItems.itemCount - 1)).roundToInt()
                                                .coerceIn(0, (lazyItems.itemCount - 1).coerceAtLeast(0))
                                            scope.launch { gridState.scrollToItem(target) }
                                        },
                                        onVerticalDrag = { change, _ ->
                                            change.consume()
                                            val f = (change.position.y / trackHeightPx).coerceIn(0f, 1f)
                                            dragFraction = f
                                            val target = (f * (lazyItems.itemCount - 1)).roundToInt()
                                                .coerceIn(0, (lazyItems.itemCount - 1).coerceAtLeast(0))
                                            scope.launch { gridState.scrollToItem(target) }
                                        },
                                        onDragEnd = { isDraggingThumb = false },
                                        onDragCancel = { isDraggingThumb = false }
                                    )
                                }
                        ) {
                            // Subtle vertical guide line
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 5.dp)
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(999.dp)
                                    )
                            )

                            // Draggable thumb
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset {
                                        IntOffset(
                                            x = 0,
                                            y = (activeFraction * usableHeightPx).roundToInt()
                                        )
                                    }
                                    .padding(end = 3.dp)
                                    .width(7.dp)
                                    .height(thumbHeightDp)
                                    .background(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = RoundedCornerShape(999.dp)
                                    )
                            )
                        }

                        // Synced Date / Month / Year floating bubble
                        AnimatedVisibility(
                            visible = showBubble && currentDateLabel.isNotBlank(),
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset {
                                    IntOffset(
                                        x = -with(density) { 40.dp.roundToPx() },
                                        y = (activeFraction * usableHeightPx).roundToInt()
                                    )
                                }
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.inverseSurface,
                                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                                shape = RoundedCornerShape(999.dp),
                                shadowElevation = 4.dp
                            ) {
                                Text(
                                    text = currentDateLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
