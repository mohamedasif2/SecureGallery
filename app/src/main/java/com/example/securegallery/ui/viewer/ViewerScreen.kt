package com.example.securegallery.ui.viewer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.securegallery.core.security.findActivity
import com.example.securegallery.domain.model.MediaItem
import com.example.securegallery.ui.components.MediaMetadataSheet
import com.example.securegallery.ui.components.VideoPlayerView
import com.example.securegallery.ui.components.ZoomableImage
import kotlinx.coroutines.delay

@Composable
fun ViewerScreen(
    initialMediaId: Long,
    hasMediaLocationPermission: Boolean,
    onBack: () -> Unit,
    onEditPhoto: (uri: String, displayName: String) -> Unit,
    viewModel: ViewerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lazyItems = viewModel.mediaPagingFlow.collectAsLazyPagingItems()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showChrome by remember { mutableStateOf(true) }
    var showMetadataSheet by remember { mutableStateOf(false) }
    var fallbackItem by remember { mutableStateOf<MediaItem?>(null) }
    var scrolledToInitial by remember(initialMediaId) { mutableStateOf(false) }
    var slideshowPlaying by remember { mutableStateOf(false) }
    var favoriteOverride by remember { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }

    // Smooth shrink + fade animation when deleting a photo/video before showing the next one.
    val deleteAlpha = remember { Animatable(1f) }
    val deleteScale = remember { Animatable(1f) }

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
        deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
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

    val pageCount = if (lazyItems.itemCount > 0) lazyItems.itemCount else if (fallbackItem != null) 1 else 0
    val pagerState = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })

    LaunchedEffect(lazyItems.itemCount, initialMediaId) {
        if (!scrolledToInitial && lazyItems.itemCount > 0) {
            for (i in 0 until lazyItems.itemCount) {
                if (lazyItems.peek(i)?.id == initialMediaId) {
                    pagerState.scrollToPage(i)
                    scrolledToInitial = true
                    break
                }
            }
        }
    }

    // Play simple shrink + fade animation and advance to the next photo after delete!
    LaunchedEffect(uiState.deletedItemId) {
        if (uiState.deletedItemId == null) return@LaunchedEffect
        deleteAlpha.animateTo(0f, animationSpec = tween(durationMillis = 220))
        deleteScale.snapTo(0.86f)
        viewModel.clearDeletedItemEvent()

        val count = lazyItems.itemCount
        if (count <= 0) {
            onBack()
        } else {
            val nextPage = if (pagerState.currentPage < count - 1) {
                pagerState.currentPage + 1
            } else {
                (count - 2).coerceAtLeast(0)
            }
            pagerState.scrollToPage(nextPage)
            deleteAlpha.snapTo(1f)
            deleteScale.snapTo(1f)
        }
    }

    // Slideshow auto-advance
    LaunchedEffect(slideshowPlaying, pageCount) {
        while (slideshowPlaying && pageCount > 1) {
            delay(3_000L)
            val next = (pagerState.currentPage + 1) % pageCount
            pagerState.animateScrollToPage(next)
        }
    }

    val currentItem: MediaItem? = if (lazyItems.itemCount > 0 && pagerState.currentPage < lazyItems.itemCount) {
        lazyItems.peek(pagerState.currentPage) ?: fallbackItem
    } else {
        fallbackItem
    }
    val isCurrentFavorite = currentItem?.let { favoriteOverride[it.id] ?: it.isFavorite } == true

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Edge-to-edge media pager (fills 100% of screen behind translucent overlay bars)
        if (pageCount == 0) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Color.White
            )
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = deleteAlpha.value
                        scaleX = deleteScale.value
                        scaleY = deleteScale.value
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showChrome = !showChrome }
            ) { page ->
                val item = if (lazyItems.itemCount > 0) lazyItems[page] else fallbackItem
                if (item == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                } else if (item.isVideo) {
                    if (page == pagerState.currentPage) {
                        VideoPlayerView(uri = Uri.parse(item.uri), autoPlay = true)
                    } else {
                        ZoomableImage(model = item.uri, contentDescription = item.displayName)
                    }
                } else {
                    ZoomableImage(model = item.uri, contentDescription = item.displayName)
                }
            }
        }

        // Translucent overlay Top Bar
        if (showChrome) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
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
                    IconButton(onClick = { slideshowPlaying = !slideshowPlaying }) {
                        Icon(
                            imageVector = if (slideshowPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (slideshowPlaying) "Stop slideshow" else "Start slideshow",
                            tint = Color.White
                        )
                    }
                }
                currentItem?.let {
                    IconButton(onClick = { showMetadataSheet = true }) {
                        Icon(Icons.Rounded.Info, contentDescription = "Details", tint = Color.White)
                    }
                }
            }
        }

        // Translucent overlay Bottom Bar
        if (showChrome && currentItem != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .navigationBarsPadding()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = currentItem.mimeType
                            putExtra(Intent.EXTRA_STREAM, Uri.parse(currentItem.uri))
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share"))
                    }
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White)
                }
                if (!currentItem.isVideo) {
                    IconButton(onClick = { onEditPhoto(currentItem.uri, currentItem.displayName) }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = Color.White)
                    }
                }
                IconButton(
                    onClick = {
                        viewModel.toggleFavorite(currentItem.copy(isFavorite = isCurrentFavorite)) { updated ->
                            favoriteOverride = favoriteOverride + (currentItem.id to updated)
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
                        onClick = { viewModel.moveItemToBin(currentItem, hasMediaLocationPermission) }
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Move to Bin", tint = Color.White)
                    }
                    IconButton(
                        onClick = { viewModel.lockItem(currentItem, hasMediaLocationPermission) }
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = "Lock to Vault", tint = Color.White)
                    }
                }
            }
        }

        // Snackbar floating near bottom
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
            onDismiss = { showMetadataSheet = false }
        )
    }
}
