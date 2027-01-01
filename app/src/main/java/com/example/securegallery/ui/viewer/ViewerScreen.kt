package com.example.securegallery.ui.viewer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.securegallery.core.security.findActivity
import com.example.securegallery.domain.model.MediaItem
import com.example.securegallery.ui.components.MediaMetadataSheet
import com.example.securegallery.ui.components.VideoPlayerView
import com.example.securegallery.ui.components.ZoomableImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun ViewerScreen(
    initialMediaId: Long,
    hasMediaLocationPermission: Boolean,
    onBack: () -> Unit,
    onEditPhoto: (uri: String, displayName: String) -> Unit,
    viewModel: ViewerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val allMedia by viewModel.allMedia.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // Start in clean natural full-screen (YouTube-style: tap to show, auto fade-out after 3s).
    var showChrome by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showMetadataSheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var fallbackItem by remember { mutableStateOf<MediaItem?>(null) }
    var scrolledToInitial by remember(initialMediaId) { mutableStateOf(false) }
    var slideshowPlaying by remember { mutableStateOf(false) }
    var favoriteOverride by remember { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }
    var currentImageScale by remember { mutableFloatStateOf(1f) }

    // Snapshot captured BEFORE the OS delete/hide dialog opens so we always animate
    // the exact deleted item zooming out and slide in the exact previous photo.
    var pendingSnapshotItem by remember { mutableStateOf<MediaItem?>(null) }
    var pendingSnapshotIndex by remember { mutableIntStateOf(-1) }

    // Simultaneous zoom-out + previous-photo slide-in overlay state
    var deletingOverlayItem by remember { mutableStateOf<MediaItem?>(null) }
    var deletingItemIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var isAnimatingDelete by remember { mutableStateOf(false) }
    val overlayScale = remember { Animatable(1f) }
    val overlayAlpha = remember { Animatable(1f) }
    val incomingSlideOffset = remember { Animatable(0f) }
    val screenWidthPx = with(density) { 420.dp.toPx() }

    // Swipe-up or swipe-down to dismiss animation state
    val dismissOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 140.dp.toPx() }
    val dismissExitPx = with(density) { 900.dp.toPx() }

    fun toggleChrome() {
        showChrome = !showChrome
        if (showChrome) interactionTick++
    }

    // Filter out items already animating out so ExoPlayer never touches a trashed URI.
    val visibleMedia = remember(allMedia, deletingItemIds) {
        if (deletingItemIds.isEmpty()) allMedia
        else allMedia.filterNot { it.id in deletingItemIds }
    }

    // Auto fade-out overlay controls after 3 seconds of inactivity.
    LaunchedEffect(showChrome, interactionTick, showMetadataSheet) {
        if (showChrome && !showMetadataSheet) {
            delay(3_000L)
            showChrome = false
        }
    }

    // True immersive full-screen system bars toggle
    DisposableEffect(context, showChrome) {
        val window = context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (showChrome) controller.show(WindowInsetsCompat.Type.systemBars())
            else controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            val w = context.findActivity()?.window
            if (w != null) {
                WindowCompat.getInsetsController(w, w.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val accepted = result.resultCode == Activity.RESULT_OK
        if (!accepted) {
            pendingSnapshotItem = null
            pendingSnapshotIndex = -1
        }
        viewModel.onDeleteRequestResult(accepted)
    }

    LaunchedEffect(initialMediaId) {
        viewModel.loadSingleMedia(initialMediaId) { fallbackItem = it }
    }

    LaunchedEffect(uiState.pendingDeleteIntent) {
        val sender = uiState.pendingDeleteIntent ?: return@LaunchedEffect
        val launched = runCatching {
            deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }.isSuccess
        if (!launched) {
            pendingSnapshotItem = null
            pendingSnapshotIndex = -1
            viewModel.onDeleteRequestResult(false)
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    LaunchedEffect(uiState.itemLockedAndClosed) {
        if (uiState.itemLockedAndClosed) {
            onBack()
        }
    }

    val pageCount = if (visibleMedia.isNotEmpty()) visibleMedia.size else if (fallbackItem != null && fallbackItem?.id !in deletingItemIds) 1 else 0
    val pagerState = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })

    LaunchedEffect(pagerState.currentPage) {
        currentImageScale = 1f
    }

    LaunchedEffect(visibleMedia.size, initialMediaId) {
        if (!scrolledToInitial && visibleMedia.isNotEmpty()) {
            val idx = visibleMedia.indexOfFirst { it.id == initialMediaId }
            if (idx >= 0) {
                runCatching { pagerState.scrollToPage(idx) }
            }
            scrolledToInitial = true
        }
    }

    // Run simultaneous zoom-out + previous-photo slide-in in an INDEPENDENT coroutine scope
    // so calling viewModel.clearDeletedItemEvent() can NEVER cancel the animation!
    LaunchedEffect(uiState.deletedItemId) {
        val deletedId = uiState.deletedItemId ?: return@LaunchedEffect
        val snapshotItem = pendingSnapshotItem
            ?: allMedia.firstOrNull { it.id == deletedId }
            ?: fallbackItem
        val snapshotIdx = if (pendingSnapshotIndex >= 0) {
            pendingSnapshotIndex
        } else {
            allMedia.indexOfFirst { it.id == deletedId }
        }
        pendingSnapshotItem = null
        pendingSnapshotIndex = -1

        // Clear event BEFORE launching the animation on `scope` (never cancels animation).
        viewModel.clearDeletedItemEvent()

        val updatedHidden = deletingItemIds + deletedId
        deletingItemIds = updatedHidden
        val remaining = allMedia.filterNot { it.id in updatedHidden }

        scope.launch {
            isAnimatingDelete = true
            deletingOverlayItem = snapshotItem
            try {
                overlayScale.snapTo(1f)
                overlayAlpha.snapTo(1f)

                if (remaining.isEmpty()) {
                    val sJob = launch {
                        overlayScale.animateTo(0.55f, tween(280, easing = FastOutSlowInEasing))
                    }
                    val aJob = launch {
                        overlayAlpha.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
                    }
                    sJob.join()
                    aJob.join()
                    onBack()
                    return@launch
                }

                // Jump pager safely to the previous photo (or index 0 if the first item was deleted).
                val targetIdx = if (snapshotIdx > 0) {
                    (snapshotIdx - 1).coerceIn(0, remaining.lastIndex)
                } else {
                    0
                }
                incomingSlideOffset.snapTo(-screenWidthPx * 0.28f)
                runCatching { pagerState.scrollToPage(targetIdx) }

                // Simultaneously zoom out the deleted photo AND slide in the previous photo!
                val scaleJob = launch {
                    overlayScale.animateTo(0.55f, tween(280, easing = FastOutSlowInEasing))
                }
                val alphaJob = launch {
                    overlayAlpha.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
                }
                val slideJob = launch {
                    incomingSlideOffset.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            stiffness = Spring.StiffnessMediumLow,
                            dampingRatio = Spring.DampingRatioNoBouncy
                        )
                    )
                }
                scaleJob.join()
                alphaJob.join()
                slideJob.join()
            } finally {
                incomingSlideOffset.snapTo(0f)
                deletingOverlayItem = null
                isAnimatingDelete = false
            }
        }
    }

    // Slideshow auto-advance
    LaunchedEffect(slideshowPlaying, pageCount) {
        while (slideshowPlaying && pageCount > 1) {
            delay(3_000L)
            val next = (pagerState.currentPage + 1) % pageCount
            runCatching { pagerState.animateScrollToPage(next) }
        }
    }

    val currentItem: MediaItem? = if (visibleMedia.isNotEmpty()) {
        visibleMedia[pagerState.currentPage.coerceIn(0, visibleMedia.lastIndex)]
    } else {
        fallbackItem?.takeUnless { it.id in deletingItemIds }
    }
    val isCurrentFavorite = currentItem?.let { favoriteOverride[it.id] ?: it.isFavorite } == true

    val dragProgress = (abs(dismissOffsetY.value) / (dismissThresholdPx * 2.2f)).coerceIn(0f, 1f)
    val backgroundAlpha = 1f - dragProgress * 0.78f
    val dragScale = 1f - dragProgress * 0.14f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = backgroundAlpha))
            .pointerInput(currentImageScale, isAnimatingDelete) {
                if (currentImageScale > 1.02f || isAnimatingDelete) return@pointerInput
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            dismissOffsetY.snapTo(dismissOffsetY.value + dragAmount)
                        }
                    },
                    onDragEnd = {
                        if (abs(dismissOffsetY.value) > dismissThresholdPx) {
                            val targetY = if (dismissOffsetY.value >= 0f) dismissExitPx else -dismissExitPx
                            scope.launch {
                                dismissOffsetY.animateTo(targetY, animationSpec = tween(180))
                                onBack()
                            }
                        } else {
                            scope.launch {
                                dismissOffsetY.animateTo(0f, animationSpec = spring(stiffness = Spring.StiffnessMedium))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dismissOffsetY.animateTo(0f, animationSpec = spring(stiffness = Spring.StiffnessMedium))
                        }
                    }
                )
            }
    ) {
        if (pageCount == 0 && deletingOverlayItem == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Color.White
            )
        } else if (pageCount > 0) {
            HorizontalPager(
                state = pagerState,
                key = { page ->
                    val media = visibleMedia.getOrNull(page)
                    if (media != null) "m_${media.id}" else "f_$page"
                },
                userScrollEnabled = currentImageScale <= 1.02f && !isAnimatingDelete,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = incomingSlideOffset.value
                        translationY = dismissOffsetY.value
                        scaleX = dragScale
                        scaleY = dragScale
                    }
            ) { page ->
                val item = visibleMedia.getOrNull(page) ?: fallbackItem?.takeUnless { it.id in deletingItemIds }
                    ?: return@HorizontalPager
                if (item.isVideo) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { toggleChrome() }
                    ) {
                        if (page == pagerState.currentPage && !isAnimatingDelete && item.id != pendingSnapshotItem?.id) {
                            VideoPlayerView(uri = Uri.parse(item.uri), autoPlay = true)
                        } else {
                            ZoomableImage(
                                model = item.uri,
                                contentDescription = item.displayName,
                                onTap = { toggleChrome() }
                            )
                        }
                    }
                } else {
                    ZoomableImage(
                        model = item.uri,
                        contentDescription = item.displayName,
                        onTap = { toggleChrome() },
                        onScaleChanged = { newScale ->
                            if (page == pagerState.currentPage) {
                                currentImageScale = newScale
                            }
                        }
                    )
                }
            }
        }

        // Deleted item zooming out & fading smoothly on top while previous photo slides in!
        deletingOverlayItem?.let { outgoing ->
            val req = remember(outgoing.id) {
                ImageRequest.Builder(context)
                    .data(Uri.parse(outgoing.uri))
                    .size(Size(512, 512))
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = overlayScale.value
                        scaleY = overlayScale.value
                        alpha = overlayAlpha.value
                    }
            )
        }

        // Translucent overlay Top Bar (fade in / auto fade out like YouTube)
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(300)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = currentItem?.displayName.orEmpty(),
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                currentItem?.let { item ->
                    IconButton(
                        onClick = {
                            interactionTick++
                            viewModel.toggleFavorite(item.copy(isFavorite = isCurrentFavorite)) { updated ->
                                favoriteOverride = favoriteOverride + (item.id to updated)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isCurrentFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favourite",
                            tint = if (isCurrentFavorite) Color(0xFFFF6B81) else Color.White
                        )
                    }
                    Box {
                        IconButton(onClick = {
                            interactionTick++
                            showOverflowMenu = true
                        }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Details") },
                                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showMetadataSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move to Locked folder") },
                                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    pendingSnapshotItem = item
                                    pendingSnapshotIndex = visibleMedia.indexOfFirst { it.id == item.id }
                                    viewModel.lockItem(item, hasMediaLocationPermission)
                                }
                            )
                            if (pageCount > 1) {
                                DropdownMenuItem(
                                    text = { Text(if (slideshowPlaying) "Stop slideshow" else "Slideshow") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (slideshowPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        slideshowPlaying = !slideshowPlaying
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Spec §6: Bottom bar with Share, Edit, Add to (Locked), Trash — with labels under icons!
        AnimatedVisibility(
            visible = showChrome && currentItem != null,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(300)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            currentItem?.let { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = Color(0xCC1E1F20),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ViewerBarAction(Icons.Rounded.Share, "Share") {
                        interactionTick++
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = item.mimeType
                            putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share")) }
                    }
                    if (!item.isVideo) {
                        ViewerBarAction(Icons.Rounded.Edit, "Edit") {
                            interactionTick++
                            onEditPhoto(item.uri, item.displayName)
                        }
                    }
                    if (uiState.isLocking || isAnimatingDelete) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        ViewerBarAction(Icons.Rounded.Lock, "Lock") {
                            interactionTick++
                            pendingSnapshotItem = item
                            pendingSnapshotIndex = visibleMedia.indexOfFirst { it.id == item.id }
                            viewModel.lockItem(item, hasMediaLocationPermission)
                        }
                        ViewerBarAction(Icons.Rounded.DeleteOutline, "Trash") {
                            interactionTick++
                            pendingSnapshotItem = item
                            pendingSnapshotIndex = visibleMedia.indexOfFirst { it.id == item.id }
                            viewModel.moveItemToBin(item, hasMediaLocationPermission)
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
                .padding(bottom = if (showChrome) 76.dp else 12.dp)
        )
    }

    if (showMetadataSheet && currentItem != null) {
        MediaMetadataSheet(
            displayName = currentItem.displayName,
            albumOrPath = currentItem.relativePath ?: currentItem.bucketName,
            mimeType = currentItem.mimeType,
            width = currentItem.width,
            height = currentItem.height,
            sizeBytes = currentItem.sizeBytes,
            effectiveDate = currentItem.effectiveDate,
            dateSourceLabel = currentItem.dateSource.label,
            dateTaken = currentItem.dateTaken,
            exifDateOriginal = currentItem.exifDateTimeOriginal,
            dateModified = currentItem.dateModified,
            latitude = currentItem.latitude,
            longitude = currentItem.longitude,
            onDismiss = {
                showMetadataSheet = false
                interactionTick++
            }
        )
    }
}

@Composable
private fun ViewerBarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}
