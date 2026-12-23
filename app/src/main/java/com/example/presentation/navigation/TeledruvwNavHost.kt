package com.example.presentation.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.toRoute
import com.example.data.media.AudioPlaybackController
import com.example.domain.model.Account
import com.example.domain.model.AuthState
import com.example.domain.model.CloudFile
import com.example.presentation.allgroups.AllGroupsScreen
import com.example.presentation.camera.CameraCaptureSheet
import com.example.presentation.contacts.ContactsScreen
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
import com.example.presentation.viewer.AudioMiniPlayer
import com.example.presentation.viewer.AudioPlayerSheet
import com.example.presentation.viewer.MediaViewerScreen
import com.example.presentation.viewer.VideoPlayerScreen
import kotlinx.coroutines.launch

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
    initialShortcutAction: String?,
    audioPlaybackController: AudioPlaybackController,
    onDownloadAudio: (CloudFile) -> Unit,
    onOpenExternalAudio: (CloudFile) -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCameraCaptureSheet by remember { mutableStateOf(false) }

    val audioState by audioPlaybackController.state.collectAsStateWithLifecycle()
    val audioStreamMetricsMap by audioPlaybackController.streamMetrics.collectAsStateWithLifecycle()

    val leftTabs = listOf(
        BottomNavTab(
            label = "Home",
            selectedIcon = Icons.Filled.Folder,
            unselectedIcon = Icons.Outlined.Folder,
            route = HomeRoute(),
            testTag = "nav_tab_home"
        ),
        BottomNavTab(
            label = "Contacts",
            selectedIcon = Icons.Filled.Contacts,
            unselectedIcon = Icons.Outlined.Contacts,
            route = ContactsRoute,
            testTag = "nav_tab_contacts"
        )
    )

    val rightTabs = listOf(
        BottomNavTab(
            label = "Queue",
            selectedIcon = Icons.Filled.SwapVert,
            unselectedIcon = Icons.Outlined.SwapVert,
            route = TransfersRoute,
            testTag = "nav_tab_transfers",
            badgeCount = activeTransferCount
        ),
        BottomNavTab(
            label = "Stars",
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

    val allTabs = leftTabs + rightTabs

    val showTopLevelNav = currentDest?.let { dest ->
        dest.hasRoute<HomeRoute>() ||
            dest.hasRoute<ContactsRoute>() ||
            dest.hasRoute<TransfersRoute>() ||
            dest.hasRoute<FavoritesRoute>() ||
            dest.hasRoute<SettingsRoute>()
    } ?: false

    val showAudioMiniPlayer = currentDest?.let { dest ->
        !(dest.hasRoute<SplashRoute>() ||
            dest.hasRoute<LoginApiCredentialsRoute>() ||
            dest.hasRoute<LoginPhoneRoute>() ||
            dest.hasRoute<LoginCodeRoute>() ||
            dest.hasRoute<LoginPasswordRoute>() ||
            dest.hasRoute<MediaViewerRoute>() ||
            dest.hasRoute<VideoPlayerRoute>())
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

    val isTabSelected: (BottomNavTab) -> Boolean = { tab ->
        currentDest?.hierarchy?.any {
            when (tab.route) {
                is HomeRoute -> it.hasRoute<HomeRoute>()
                ContactsRoute -> it.hasRoute<ContactsRoute>()
                TransfersRoute -> it.hasRoute<TransfersRoute>()
                FavoritesRoute -> it.hasRoute<FavoritesRoute>()
                SettingsRoute -> it.hasRoute<SettingsRoute>()
                else -> false
            }
        } ?: false
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val activeAudioMetrics = audioState.currentFile?.fileId?.let { audioStreamMetricsMap[it] }
                    AudioMiniPlayer(
                        visible = showAudioMiniPlayer,
                        state = audioState,
                        streamMetrics = activeAudioMetrics,
                        onExpand = { audioPlaybackController.setSheetExpanded(true) },
                        onTogglePlayPause = audioPlaybackController::togglePlayPause,
                        onClose = audioPlaybackController::stopAndDismiss,
                        modifier = if (showAudioMiniPlayer && audioState.hasActiveTrack && !(showTopLevelNav && !useRail)) {
                            Modifier.navigationBarsPadding()
                        } else {
                            Modifier
                        }
                    )
                    if (showTopLevelNav && !useRail) {
                        Surface(
                            color = neu.surfaceElevated,
                            shadowElevation = 10.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                leftTabs.forEach { tab ->
                                    val selected = isTabSelected(tab)
                                    CompactBottomNavItem(
                                        tab = tab,
                                        selected = selected,
                                        onClick = { navigateToTab(tab.route) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 2.dp)
                                        .minimumInteractiveComponentSize()
                                        .size(48.dp)
                                        .shadow(5.dp, CircleShape)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(neu.waterPrimary, neu.waterAccent)
                                            )
                                        )
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = "Camera capture to Telegram"
                                        ) { showCameraCaptureSheet = true }
                                        .testTag("nav_camera_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PhotoCamera,
                                        contentDescription = "Capture photo or video to Telegram",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                rightTabs.forEach { tab ->
                                    val selected = isTabSelected(tab)
                                    CompactBottomNavItem(
                                        tab = tab,
                                        selected = selected,
                                        onClick = { navigateToTab(tab.route) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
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
                    NavigationRail(
                        containerColor = neu.surfaceElevated,
                        header = {
                            Box(
                                modifier = Modifier
                                    .padding(vertical = 8.dp)
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(neu.waterPrimary)
                                    .clickable(role = Role.Button) { showCameraCaptureSheet = true }
                                    .testTag("nav_camera_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PhotoCamera,
                                    contentDescription = "Capture photo or video to Telegram",
                                    tint = Color.White
                                )
                            }
                        }
                    ) {
                        allTabs.forEach { tab ->
                            val selected = isTabSelected(tab)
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
                            onOpenAllGroups = {
                                navController.navigate(AllGroupsRoute)
                            },
                            onOpenMediaViewer = { accId, cId, msgId ->
                                navController.navigate(MediaViewerRoute(accId, cId, msgId))
                            },
                            onPlayAudio = { file, queue ->
                                audioPlaybackController.play(file, queue, expandSheet = true)
                            },
                            onNavigateToLogin = {
                                navController.navigate(LoginPhoneRoute) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<AllGroupsRoute> {
                        AllGroupsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenFolder = { accountId, chatId ->
                                navController.navigate(FolderDetailRoute(accountId, chatId))
                            }
                        )
                    }

                    composable<FolderDetailRoute> {
                        FolderDetailScreen(
                            onBack = { navController.popBackStack() },
                            onOpenMediaViewer = { accId, cId, msgId, filterCategory, sortOption, query ->
                                navController.navigate(
                                    MediaViewerRoute(
                                        accountId = accId,
                                        chatId = cId,
                                        messageId = msgId,
                                        filterCategory = filterCategory,
                                        sortOption = sortOption,
                                        searchQuery = query
                                    )
                                )
                            },
                            onPlayAudio = { file, queue ->
                                audioPlaybackController.play(file, queue, expandSheet = true)
                            }
                        )
                    }

                    composable<MediaViewerRoute> {
                        MediaViewerScreen(onBack = { navController.popBackStack() })
                    }

                    composable<VideoPlayerRoute> { entry ->
                        val args = entry.toRoute<VideoPlayerRoute>()
                        LaunchedEffect(Unit) { audioPlaybackController.pause() }
                        VideoPlayerScreen(
                            localPath = args.localPath,
                            title = args.title,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<ContactsRoute> {
                        ContactsScreen()
                    }

                    composable<TransfersRoute> {
                        TransfersScreen()
                    }

                    composable<FavoritesRoute> {
                        FavoritesScreen(
                            onOpenMediaViewer = { accId, cId, msgId ->
                                navController.navigate(MediaViewerRoute(accId, cId, msgId))
                            },
                            onPlayAudio = { file, queue ->
                                audioPlaybackController.play(file, queue, expandSheet = true)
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

    if (showCameraCaptureSheet) {
        CameraCaptureSheet(
            onDismiss = { showCameraCaptureSheet = false },
            onUploadQueued = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onError = { err ->
                scope.launch { snackbarHostState.showSnackbar(err) }
            }
        )
    }

    if (audioState.isSheetExpanded && audioState.hasActiveTrack) {
        val activeAudioMetrics = audioState.currentFile?.fileId?.let { audioStreamMetricsMap[it] }
        AudioPlayerSheet(
            state = audioState,
            streamMetrics = activeAudioMetrics,
            onDismiss = { audioPlaybackController.setSheetExpanded(false) },
            onTogglePlayPause = audioPlaybackController::togglePlayPause,
            onSeekTo = audioPlaybackController::seekTo,
            onRewind10 = { audioPlaybackController.seekBy(-10_000L) },
            onForward10 = { audioPlaybackController.seekBy(10_000L) },
            onSkipPrevious = audioPlaybackController::skipPrevious,
            onSkipNext = audioPlaybackController::skipNext,
            onCycleSpeed = audioPlaybackController::cyclePlaybackSpeed,
            onCycleRepeat = audioPlaybackController::cycleRepeatMode,
            onToggleMute = audioPlaybackController::toggleMute,
            onRetry = audioPlaybackController::retry,
            onDownload = { file ->
                onDownloadAudio(file)
                scope.launch { snackbarHostState.showSnackbar("Queued \"${file.name}\" for download") }
            },
            onOpenExternal = onOpenExternalAudio,
            onStop = audioPlaybackController::stopAndDismiss
        )
    }
}

@Composable
private fun CompactBottomNavItem(
    tab: BottomNavTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neu = LocalNeumorphicColors.current
    val tint = if (selected) neu.waterPrimary else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) neu.waterPrimary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp)
            .testTag(tab.testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        BadgedBox(
            badge = {
                if (tab.badgeCount > 0) {
                    Badge(containerColor = neu.waterPrimary) {
                        Text(
                            text = if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(),
                            fontSize = 9.sp
                        )
                    }
                }
            }
        ) {
            Icon(
                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                contentDescription = tab.label,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = tab.label,
            color = tint,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
