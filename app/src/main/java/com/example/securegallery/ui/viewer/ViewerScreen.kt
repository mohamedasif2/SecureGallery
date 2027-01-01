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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
    var fallbackItem by remember { mutableStateOf<MediaItem?>(null) }
    var scrolledToInitial by remember(initialMediaId) { mutableStateOf(false) }
    var slideshowPlaying by remember { mutableStateOf(false) }
    var favoriteOverride by remember { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }
    var currentImageScale by remember { mutableFloatStateOf(1f) }

    // Simultaneous zoom-out + previous-photo slide-in overlay state
    var deletingOverlayItem by remember { mutableStateOf<MediaItem?>(null) }
    var deletingItemIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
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
            if (showChrome) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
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
        viewModel.onDeleteRequestResult(result.resultCode == Activity.RESULT_OK)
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

    val pageCount = if (visibleMedia.isNotEmpty()) visibleMedia.size else if (fallbackItem != null) 1 else 0
    val pagerState = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })

    LaunchedEffect(pagerState.currentPage) {
        currentImageScale = 1f
    }

    LaunchedEffect(visibleMedia.size, initialMediaId) {
        if (!scrolledToInitial && visibleMedia.isNotEmpty()) {
            val idx = visibleMedia.indexOfFirst { it.id == initialMediaId }
            if (idx >= 0) {
                pagerState.scrollToPage(idx)
            }
            scrolledToInitial = true
        }
    }

    // Simultaneous smooth ZOOM-OUT of deleted photo + SLIDE-IN of previous photo!
    LaunchedEffect(uiState.deletedItemId) {
        val deletedId = uiState.deletedItemId ?: return@LaunchedEffect
        val currentIdx = allMedia.indexOfFirst { it.id == deletedId }
        val snapshotItem = if (currentIdx >= 0) allMedia[currentIdx] else fallbackItem

        // Mark deleted item hidden from pager immediately so ExoPlayer stops touching it.
        deletingItemIds = deletingItemIds + deletedId
        deletingOverlayItem = snapshotItem
        viewModel.clearDeletedItemEvent()

        val remaining = allMedia.filterNot { it.id in deletingItemIds }
        if (remaining.isEmpty()) {
            overlayScale.snapTo(1f)
            overlayAlpha.snapTo(1f)
            launch { overlayScale.animateTo(0.55f, tween(280, easing = FastOutSlowInEasing)) }
            overlayAlpha.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
            deletingOverlayItem = null
            onBack()
            return@LaunchedEffect
        }

        // Target previous photo smoothly (or index 0 if the very first item was deleted).
        val targetIdx = if (currentIdx > 0) (currentIdx - 1).coerceIn(0, remaining.lastIndex) else 0
        pagerState.scrollToPage(targetIdx)

        // Reset animation tracks and run zoom-out + slide-in SIMULTANEOUSLY!
        overlayScale.snapTo(1f)
        overlayAlpha.snapTo(1f)
        incomingSlideOffset.snapTo(-screenWidthPx * 0.28f)

        val scaleJob = launch {
            overlayScale.animateTo(0.55f, animationSpec = tween(280, easing = FastOutSlowInEasing))
        }
        val alphaJob = launch {
            overlayAlpha.animateTo(0f, animationSpec = tween(280, easing = FastOutSlowInEasing))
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
        deletingOverlayItem = null
    }

    // Slideshow auto-advance
    LaunchedEffect(slideshowPlaying, pageCount) {
        while (slideshowPlaying && pageCount > 1) {
            delay(3_000L)
            val next = (pagerState.currentPage + 1) % pageCount
            pagerState.animateScrollToPage(next)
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
            .pointerInput(currentImageScale) {
                if (currentImageScale > 1.02f) return@pointerInput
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
        // Edge-to-edge media pager (slides in smoothly from left simultaneously with delete zoom-out!)
        if (visibleMedia.isEmpty() && fallbackItem == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Color.White
            )
        } else if (visibleMedia.isNotEmpty() || fallbackItem?.id !in deletingItemIds) {
            HorizontalPager(
                state = pagerState,
                key = { page ->
                    val media = visibleMedia.getOrNull(page)
                    if (media != null) "m_${media.id}" else "f_$page"
                },
                userScrollEnabled = currentImageScale <= 1.02f && deletingOverlayItem == null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = incomingSlideOffset.value
                        translationY = dismissOffsetY.value
                        scaleX = dragScale
                        scaleY = dragScale
                    }
            ) { page ->
                val item = visibleMedia.getOrNull(page) ?: fallbackItem ?: return@HorizontalPager
                if (item.isVideo) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { toggleChrome() }
                    ) {
                        if (page == pagerState.currentPage && deletingOverlayItem == null) {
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

        // Deleted item zooming out & fading smoothly on top while previous photo slides in underneath!
        deletingOverlayItem?.let { outgoing ->
            val req = remember(outgoing.uri) {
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
                if (pageCount > 1) {
                    IconButton(onClick = {
                        interactionTick++
                        slideshowPlaying = !slideshowPlaying
                    }) {
                        Icon(
                            imageVector = if (slideshowPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (slideshowPlaying) "Stop slideshow" else "Start slideshow",
                            tint = Color.White
                        )
                    }
                }
                currentItem?.let {
                    IconButton(onClick = {
                        interactionTick++
                        showMetadataSheet = true
                    }) {
                        Icon(Icons.Rounded.Info, contentDescription = "Details", tint = Color.White)
                    }
                }
            }
        }

        // Google Photos–style floating rounded pill Bottom Bar
        AnimatedVisibility(
            visible = showChrome && currentItem != null,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(300)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            currentItem?.let { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = Color(0xCC1E1F22),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            interactionTick++
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = item.mimeType
                                putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share"))
                        }
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White)
                    }
                    if (!item.isVideo) {
                        IconButton(onClick = {
                            interactionTick++
                            onEditPhoto(item.uri, item.displayName)
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = Color.White)
                        }
                    }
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
                            contentDescription = "Favorite",
                            tint = if (isCurrentFavorite) Color(0xFFFB7185) else Color.White
                        )
                    }
                    if (uiState.isLocking) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        IconButton(
                            onClick = {
                                interactionTick++
                                viewModel.moveItemToBin(item, hasMediaLocationPermission)
                            }
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Move to Bin", tint = Color.White)
                        }
                        IconButton(
                            onClick = {
                                interactionTick++
                                viewModel.lockItem(item, hasMediaLocationPermission)
                            }
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Lock to Vault", tint = Color.White)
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
                .padding(bottom = if (showChrome) 64.dp else 12.dp)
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
