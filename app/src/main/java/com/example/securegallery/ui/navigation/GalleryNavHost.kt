package com.example.securegallery.ui.navigation

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.securegallery.domain.model.PermissionState
import com.example.securegallery.ui.albums.AlbumDetailScreen
import com.example.securegallery.ui.albums.AlbumsScreen
import com.example.securegallery.ui.albums.CategoryMediaScreen
import com.example.securegallery.ui.bin.BinScreen
import com.example.securegallery.ui.create.CreateScreen
import com.example.securegallery.ui.editor.PhotoEditorScreen
import com.example.securegallery.ui.search.SearchScreen
import com.example.securegallery.ui.settings.SettingsScreen
import com.example.securegallery.ui.timeline.TimelineScreen
import com.example.securegallery.ui.vault.VaultScreen
import com.example.securegallery.ui.vault.VaultViewerScreen
import com.example.securegallery.ui.viewer.ViewerScreen

object Routes {
    const val TIMELINE = "timeline"
    const val ALBUMS = "albums"
    const val CREATE = "create"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val VAULT = "vault"
    const val BIN = "bin"
    const val ALBUM_DETAIL = "album/{bucketId}/{bucketName}"
    const val CUSTOM_ALBUM = "custom_album/{albumId}/{albumName}"
    const val CATEGORY = "category/{category}/{title}"
    const val VIEWER = "viewer/{mediaId}"
    const val EDITOR = "editor/{uri}/{displayName}"
    const val VAULT_VIEWER = "vault_viewer/{vaultId}"

    fun albumDetail(bucketId: String, bucketName: String): String =
        "album/${Uri.encode(bucketId)}/${Uri.encode(bucketName)}"

    fun customAlbum(albumId: String, albumName: String): String =
        "custom_album/${Uri.encode(albumId)}/${Uri.encode(albumName)}"

    fun category(category: String, title: String): String =
        "category/${Uri.encode(category)}/${Uri.encode(title)}"

    fun viewer(mediaId: Long): String = "viewer/$mediaId"

    fun editor(uri: String, displayName: String): String =
        "editor/${Uri.encode(uri)}/${Uri.encode(displayName)}"

    fun vaultViewer(vaultId: String): String = "vault_viewer/${Uri.encode(vaultId)}"
}

private data class PillTab(
    val route: String,
    val label: String,
    val iconOutlined: ImageVector,
    val iconFilled: ImageVector
)

// Spec: floating pill with 3 tabs (Photos, Collections, Create) + separate round Search button.
private val pillTabs = listOf(
    PillTab(Routes.TIMELINE, "Photos", Icons.Outlined.PhotoLibrary, Icons.Filled.PhotoLibrary),
    PillTab(Routes.ALBUMS, "Collections", Icons.Outlined.CollectionsBookmark, Icons.Filled.CollectionsBookmark),
    PillTab(Routes.CREATE, "Create", Icons.Outlined.AddBox, Icons.Filled.AddBox)
)

@Composable
fun GalleryNavHost(
    permissionState: PermissionState,
    onManageAccess: () -> Unit,
    onMediaEdited: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    var timelineSelectionActive by remember { mutableStateOf(false) }

    val showFloatingNav = currentRoute in pillTabs.map { it.route } &&
        !(currentRoute == Routes.TIMELINE && timelineSelectionActive)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NavHost(
            navController = navController,
            startDestination = Routes.TIMELINE,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(Routes.TIMELINE) {
                TimelineScreen(
                    permissionState = permissionState,
                    onManageAccess = onManageAccess,
                    onOpenMedia = { mediaId ->
                        navController.navigate(Routes.viewer(mediaId))
                    },
                    onOpenCreate = {
                        navController.navigate(Routes.CREATE) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = false }
                            launchSingleTop = true
                        }
                    },
                    onOpenSettings = {
                        navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                    },
                    onSelectionModeChanged = { active ->
                        timelineSelectionActive = active
                    }
                )
            }

            composable(Routes.ALBUMS) {
                AlbumsScreen(
                    onOpenAlbum = { bucketId, bucketName ->
                        navController.navigate(Routes.albumDetail(bucketId, bucketName))
                    },
                    onOpenCustomAlbum = { albumId, albumName ->
                        navController.navigate(Routes.customAlbum(albumId, albumName))
                    },
                    onOpenCategory = { category, title ->
                        navController.navigate(Routes.category(category, title))
                    },
                    onOpenVault = {
                        navController.navigate(Routes.VAULT) { launchSingleTop = true }
                    },
                    onOpenBin = {
                        navController.navigate(Routes.BIN) { launchSingleTop = true }
                    }
                )
            }

            composable(Routes.CREATE) {
                CreateScreen(
                    onOpenCollections = {
                        navController.navigate(Routes.ALBUMS) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = false }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Routes.SEARCH) {
                SearchScreen(
                    onOpenMedia = { mediaId ->
                        navController.navigate(Routes.viewer(mediaId))
                    }
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onOpenBin = {
                        navController.navigate(Routes.BIN) { launchSingleTop = true }
                    }
                )
            }

            composable(Routes.BIN) {
                BinScreen(onBack = { navController.popBackStack() })
            }

            composable(
                route = Routes.ALBUM_DETAIL,
                arguments = listOf(
                    navArgument("bucketId") { type = NavType.StringType },
                    navArgument("bucketName") { type = NavType.StringType }
                )
            ) { entry ->
                val bucketId = entry.arguments?.getString("bucketId").orEmpty()
                val bucketName = entry.arguments?.getString("bucketName").orEmpty()
                AlbumDetailScreen(
                    bucketId = bucketId,
                    bucketName = bucketName,
                    hasMediaLocationPermission = permissionState.hasMediaLocation,
                    onBack = { navController.popBackStack() },
                    onOpenMedia = { mediaId ->
                        navController.navigate(Routes.viewer(mediaId))
                    }
                )
            }

            composable(
                route = Routes.CUSTOM_ALBUM,
                arguments = listOf(
                    navArgument("albumId") { type = NavType.StringType },
                    navArgument("albumName") { type = NavType.StringType }
                )
            ) { entry ->
                val albumId = entry.arguments?.getString("albumId").orEmpty()
                val albumName = entry.arguments?.getString("albumName").orEmpty()
                CategoryMediaScreen(
                    category = albumId,
                    title = albumName,
                    isCustomAlbum = true,
                    onBack = { navController.popBackStack() },
                    onOpenMedia = { mediaId ->
                        navController.navigate(Routes.viewer(mediaId))
                    }
                )
            }

            composable(
                route = Routes.CATEGORY,
                arguments = listOf(
                    navArgument("category") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType }
                )
            ) { entry ->
                val category = entry.arguments?.getString("category").orEmpty()
                val title = entry.arguments?.getString("title").orEmpty()
                CategoryMediaScreen(
                    category = category,
                    title = title,
                    isCustomAlbum = false,
                    onBack = { navController.popBackStack() },
                    onOpenMedia = { mediaId ->
                        navController.navigate(Routes.viewer(mediaId))
                    }
                )
            }

            composable(
                route = Routes.VIEWER,
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.LongType }
                )
            ) { entry ->
                val mediaId = entry.arguments?.getLong("mediaId") ?: -1L
                ViewerScreen(
                    initialMediaId = mediaId,
                    hasMediaLocationPermission = permissionState.hasMediaLocation,
                    onBack = { navController.popBackStack() },
                    onEditPhoto = { uri, displayName ->
                        navController.navigate(Routes.editor(uri, displayName))
                    }
                )
            }

            composable(
                route = Routes.EDITOR,
                arguments = listOf(
                    navArgument("uri") { type = NavType.StringType },
                    navArgument("displayName") { type = NavType.StringType }
                )
            ) { entry ->
                val uri = entry.arguments?.getString("uri").orEmpty()
                val displayName = entry.arguments?.getString("displayName").orEmpty()
                PhotoEditorScreen(
                    mediaUriString = uri,
                    displayName = displayName,
                    onBack = { navController.popBackStack() },
                    onSaved = {
                        onMediaEdited()
                        navController.popBackStack()
                    }
                )
            }

            composable(Routes.VAULT) {
                VaultScreen(
                    onOpenVaultItem = { vaultId ->
                        navController.navigate(Routes.vaultViewer(vaultId))
                    }
                )
            }

            composable(
                route = Routes.VAULT_VIEWER,
                arguments = listOf(
                    navArgument("vaultId") { type = NavType.StringType }
                )
            ) { entry ->
                val vaultId = entry.arguments?.getString("vaultId").orEmpty()
                VaultViewerScreen(
                    vaultId = vaultId,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        // Floating pill bottom nav (Photos, Collections, Create) + separate round Search button
        AnimatedVisibility(
            visible = showFloatingNav,
            enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 6.dp,
                    tonalElevation = 3.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val destination = backStackEntry?.destination
                        pillTabs.forEach { tab ->
                            val selected = destination?.hierarchy?.any { it.route == tab.route } == true
                            Row(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = false
                                            }
                                            launchSingleTop = true
                                            restoreState = tab.route != Routes.VAULT
                                        }
                                    }
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (selected) tab.iconFilled else tab.iconOutlined,
                                    contentDescription = tab.label,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Separate round Search button right of the floating pill
                Surface(
                    onClick = { navController.navigate(Routes.SEARCH) { launchSingleTop = true } },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 6.dp,
                    tonalElevation = 3.dp,
                    modifier = Modifier
                        .size(56.dp)
                        .semantics { contentDescription = "Search" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}
