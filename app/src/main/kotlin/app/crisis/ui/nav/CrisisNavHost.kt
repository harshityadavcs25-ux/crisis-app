package app.crisis.ui.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.crisis.R
import app.crisis.feature.chat.ChatScreen
import app.crisis.feature.downloads.DownloadsScreen
import app.crisis.feature.map.MapScreen
import android.net.Uri
import app.crisis.feature.settings.SettingsScreen

private enum class Tab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    Map("map", R.string.nav_map, Icons.Outlined.Map),
    Chat("chat", R.string.nav_chat, Icons.AutoMirrored.Outlined.Chat),
    Downloads("downloads", R.string.nav_downloads, Icons.Outlined.CloudDownload),
    Settings("settings", R.string.nav_settings, Icons.Outlined.Settings),
}

@Composable
fun CrisisNavHost(initialShareUris: List<Uri> = emptyList()) {
    val startDest = if (initialShareUris.isNotEmpty()) Tab.Chat.route else Tab.Map.route
    val controller = rememberNavController()
    val backStack by controller.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    val selected = currentRoute?.let { route ->
                        route == tab.route ||
                            backStack?.destination?.hierarchy?.any { it.route == tab.route } == true
                    } ?: false
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            controller.navigate(tab.route) {
                                popUpTo(controller.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.labelRes)) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = controller,
            startDestination = startDest,
            modifier = Modifier.padding(padding),
        ) {
            composable(Tab.Map.route) { MapScreen() }
            composable(Tab.Chat.route) {
                ChatScreen(onOpenDownloads = { controller.navigate(Tab.Downloads.route) })
            }
            composable(Tab.Downloads.route) { DownloadsScreen() }
            composable(Tab.Settings.route) { SettingsScreen() }
        }
    }
}
