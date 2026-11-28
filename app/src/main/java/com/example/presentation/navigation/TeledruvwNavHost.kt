package com.example.presentation.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.domain.model.Account
import com.example.domain.model.AuthState
import com.example.presentation.favorites.FavoritesScreen
import com.example.presentation.folder.FolderDetailScreen
import com.example.presentation.home.HomeScreen
import com.example.presentation.login.LoginApiCredentialsScreen
import com.example.presentation.login.LoginCodeScreen
import com.example.presentation.login.LoginPasswordScreen
import com.example.presentation.login.LoginPhoneScreen
import com.example.presentation.settings.SettingsScreen
import com.example.presentation.splash.SplashScreen
import com.example.presentation.transfers.TransfersScreen
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.viewer.ImageViewerScreen
import com.example.presentation.viewer.VideoPlayerScreen

private data class BottomNavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val testTag: String,
    val badgeCount: Int = 0
)

@Composable
fun TeledruvwNavHost(
    authState: AuthState,
    currentAccount: Account?,
    activeTransferCount: Int,
    starredCount: Int,
    initialShortcutAction: String?
) {
    val neu = LocalNeumorphicColors.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val tabs = listOf(
        BottomNavTab(
            label = "Home",
            selectedIcon = Icons.Filled.Folder,
            unselectedIcon = Icons.Outlined.Folder,
            route = HomeRoute(),
            testTag = "nav_tab_home"
        ),
        BottomNavTab(
            label = "Transfers",
            selectedIcon = Icons.Filled.SwapVert,
            unselectedIcon = Icons.Outlined.SwapVert,
            route = TransfersRoute,
            testTag = "nav_tab_transfers",
            badgeCount = activeTransferCount
        ),
        BottomNavTab(
            label = "Favorites",
            selectedIcon = Icons.Filled.Star,
            unselectedIcon = Icons.Outlined.StarOutline,
            route = FavoritesRoute,
            testTag = "nav_tab_favorites",
            badgeCount = starredCount
        ),
        BottomNavTab(
            label = "Settings",
            selectedIcon = Icons.Filled.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            route = SettingsRoute,
            testTag = "nav_tab_settings"
        )
    )

    val showTopLevelNav = currentDest?.let { dest ->
        dest.hasRoute<HomeRoute>() ||
            dest.hasRoute<TransfersRoute>() ||
            dest.hasRoute<FavoritesRoute>() ||
            dest.hasRoute<SettingsRoute>()
    } ?: false

    val navigateToTab: (Any) -> Unit = { target ->
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar(
                        containerColor = neu.surfaceElevated,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hierarchy?.any {
                                when (tab.route) {
                                    is HomeRoute -> it.hasRoute<HomeRoute>()
                                    TransfersRoute -> it.hasRoute<TransfersRoute>()
                                    FavoritesRoute -> it.hasRoute<FavoritesRoute>()
                                    SettingsRoute -> it.hasRoute<SettingsRoute>()
                                    else -> false
                                }
                            } ?: false

                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (tab.badgeCount > 0) {
                                                Badge(containerColor = neu.waterPrimary) {
                                                    Text(tab.badgeCount.toString())
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = neu.waterPrimary,
                                    selectedTextColor = neu.waterPrimary,
                                    indicatorColor = neu.waterPrimary.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(containerColor = neu.surfaceElevated) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hierarchy?.any {
                                when (tab.route) {
                                    is HomeRoute -> it.hasRoute<HomeRoute>()
                                    TransfersRoute -> it.hasRoute<TransfersRoute>()
                                    FavoritesRoute -> it.hasRoute<FavoritesRoute>()
                                    SettingsRoute -> it.hasRoute<SettingsRoute>()
                                    else -> false
                                }
                            } ?: false

                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (tab.badgeCount > 0) {
                                                Badge(containerColor = neu.waterPrimary) {
                                                    Text(tab.badgeCount.toString())
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = neu.waterPrimary,
                                    selectedTextColor = neu.waterPrimary,
                                    indicatorColor = neu.waterPrimary.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = SplashRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<SplashRoute> {
                        SplashScreen(
                            authState = authState,
                            currentAccount = currentAccount,
                            onNavigateToHome = {
                                val target: Any = when (initialShortcutAction) {
                                    "com.example.ACTION_TRANSFERS" -> TransfersRoute
                                    "com.example.ACTION_NEW_FOLDER" -> HomeRoute(openNewFolder = true)
                                    else -> HomeRoute()
                                }
                                navController.navigate(target) {
                                    popUpTo<SplashRoute> { inclusive = true }
                                }
                            },
                            onNavigateToApiCredentials = {
                                navController.navigate(LoginApiCredentialsRoute) {
                                    popUpTo<SplashRoute> { inclusive = true }
                                }
                            },
                            onNavigateToPhoneLogin = {
                                navController.navigate(LoginPhoneRoute) {
                                    popUpTo<SplashRoute> { inclusive = true }
                                }
                            },
                            onNavigateToCode = {
                                navController.navigate(LoginCodeRoute) {
                                    popUpTo<SplashRoute> { inclusive = true }
                                }
                            },
                            onNavigateToPassword = {
                                navController.navigate(LoginPasswordRoute) {
                                    popUpTo<SplashRoute> { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<LoginApiCredentialsRoute> {
                        LoginApiCredentialsScreen(
                            onNavigateToPhone = {
                                navController.navigate(LoginPhoneRoute) {
                                    popUpTo<LoginApiCredentialsRoute> { inclusive = true }
                                }
                            },
                            onNavigateToHome = {
                                navController.navigate(HomeRoute()) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<LoginPhoneRoute> {
                        LoginPhoneScreen(
                            onNavigateToApiCredentials = {
                                navController.navigate(LoginApiCredentialsRoute) {
                                    popUpTo(0) { inclusive = true }
                                }
                            },
                            onNavigateToCode = { navController.navigate(LoginCodeRoute) },
                            onNavigateToPassword = { navController.navigate(LoginPasswordRoute) },
                            onNavigateToHome = {
                                navController.navigate(HomeRoute()) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<LoginCodeRoute> {
                        LoginCodeScreen(
                            onBack = { navController.popBackStack() },
                            onNavigateToPassword = { navController.navigate(LoginPasswordRoute) },
                            onNavigateToHome = {
                                navController.navigate(HomeRoute()) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<LoginPasswordRoute> {
                        LoginPasswordScreen(
                            onBack = { navController.popBackStack() },
                            onNavigateToHome = {
                                navController.navigate(HomeRoute()) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<HomeRoute> { entry ->
                        val args = entry.toRoute<HomeRoute>()
                        HomeScreen(
                            openCreateDialogImmediately = args.openNewFolder,
                            onOpenFolder = { accountId, chatId ->
                                navController.navigate(FolderDetailRoute(accountId, chatId))
                            },
                            onNavigateToLogin = {
                                navController.navigate(LoginPhoneRoute) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<FolderDetailRoute> {
                        FolderDetailScreen(
                            onBack = { navController.popBackStack() },
                            onOpenImageViewer = { accId, cId, msgId ->
                                navController.navigate(ImageViewerRoute(accId, cId, msgId))
                            },
                            onOpenVideoPlayer = { localPath, title ->
                                navController.navigate(VideoPlayerRoute(localPath, title))
                            }
                        )
                    }

                    composable<ImageViewerRoute> {
                        ImageViewerScreen(onBack = { navController.popBackStack() })
                    }

                    composable<VideoPlayerRoute> { entry ->
                        val args = entry.toRoute<VideoPlayerRoute>()
                        VideoPlayerScreen(
                            localPath = args.localPath,
                            title = args.title,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<TransfersRoute> {
                        TransfersScreen()
                    }

                    composable<FavoritesRoute> {
                        FavoritesScreen(
                            onOpenImageViewer = { accId, cId, msgId ->
                                navController.navigate(ImageViewerRoute(accId, cId, msgId))
                            },
                            onOpenVideoPlayer = { localPath, title ->
                                navController.navigate(VideoPlayerRoute(localPath, title))
                            }
                        )
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(
                            onNavigateToLogin = {
                                navController.navigate(LoginPhoneRoute) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
