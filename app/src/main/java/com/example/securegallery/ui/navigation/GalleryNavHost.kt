package com.example.securegallery.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoAlbum
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

// Vault & Bin are intentionally kept OUT of the bottom navigation bar.
private val bottomTabs = listOf(
    BottomTab(Routes.TIMELINE, "Photos", Icons.Rounded.PhotoLibrary),
    BottomTab(Routes.ALBUMS, "Collections", Icons.Rounded.PhotoAlbum),
    BottomTab(Routes.SEARCH, "Search", Icons.Rounded.Search),
    BottomTab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings)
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
    val showBottomBar = currentRoute in bottomTabs.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 0.dp
                ) {
                    val destination = backStackEntry?.destination
                    bottomTabs.forEach { tab ->
                        val selected = destination?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = false
                                    }
                                    launchSingleTop = true
                                    restoreState = tab.route != Routes.VAULT
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                                indicatorColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.TIMELINE,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.TIMELINE) {
                TimelineScreen(
                    permissionState = permissionState,
                    onManageAccess = onManageAccess,
                    onOpenMedia = { mediaId ->
                        navController.navigate(Routes.viewer(mediaId))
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
                        navController.navigate(Routes.VAULT) {
                            launchSingleTop = true
                        }
                    },
                    onOpenBin = {
                        navController.navigate(Routes.BIN) {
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
                        navController.navigate(Routes.BIN) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Routes.BIN) {
                BinScreen(
                    onBack = { navController.popBackStack() }
                )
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
    }
}
