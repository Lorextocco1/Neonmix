package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.BrowserBridgeDialog
import com.example.ui.components.FloatingNavBar
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.NavidromeSubNavBar
import com.example.ui.components.NeonMixTopBar
import com.example.ui.components.NowPlayingSheet
import com.example.ui.components.StartupConsentsDialog
import com.example.ui.screens.AccountsScreen
import com.example.ui.screens.ArtistsScreen
import com.example.ui.screens.EmptyLibraryScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NavidromeScreen

@Composable
fun NeonMixApp(
    viewModel: NeonMixViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showNowPlayingSheet by remember { mutableStateOf(false) }
    var showBrowserBridge by remember { mutableStateOf(false) }
    var browserInitialIndex by remember { mutableIntStateOf(0) }
    var browserAutoDetectAll by remember { mutableStateOf(false) }
    var pendingImportTargetArtist by remember { mutableStateOf<ArtistPlaylist?>(null) }

    val context = LocalContext.current
    var notificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var promptedNotificationsOnPlay by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            notificationsGranted = granted
        },
    )

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri: Uri? ->
            if (uri != null) {
                viewModel.onFolderPicked(uri)
            }
        },
    )

    val iconImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris: List<Uri> ->
            val target = pendingImportTargetArtist
            pendingImportTargetArtist = null
            if (uris.isNotEmpty()) {
                viewModel.onImportIconUris(uris, if (uris.size == 1) target else null)
            }
        },
    )

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        viewModel.refreshConnectivity()
        viewModel.refreshFoldersQuietly()
        viewModel.refreshNavidromeQuietly()
    }

    LaunchedEffect(uiState.playback.isPlaying) {
        if (
            uiState.playback.isPlaying &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !notificationsGranted &&
            !promptedNotificationsOnPlay
        ) {
            promptedNotificationsOnPlay = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        val message = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearFeedback()
    }

    val colorScheme = MaterialTheme.colorScheme
    val hasBottomNav = true
    val hasNavidromeSubNav = uiState.activeTab == MainTab.NAVIDROME && uiState.isNavidromeConnected
    val hasMiniPlayer = uiState.playback.currentSong != null

    val backgroundBrush = remember(colorScheme.background, colorScheme.surfaceContainerLowest) {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.background,
                colorScheme.surfaceContainerLowest,
                colorScheme.background,
            ),
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(
                        bottom = when {
                            hasNavidromeSubNav && hasMiniPlayer -> 232.dp
                            hasNavidromeSubNav -> 152.dp
                            hasBottomNav && hasMiniPlayer -> 168.dp
                            hasBottomNav || hasMiniPlayer -> 88.dp
                            else -> 16.dp
                        },
                    ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(brush = backgroundBrush)
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NeonMixTopBar(
                    showAddFolderButton = !uiState.isLibraryEmpty && uiState.activeTab == MainTab.LIBRARY,
                    showSortToggle = !uiState.isLibraryEmpty && uiState.activeTab == MainTab.LIBRARY,
                    showConnectivityBadge = uiState.activeTab == MainTab.ACCOUNTS,
                    showFavoritesReorderButton = uiState.activeTab == MainTab.FAVORITES &&
                        uiState.favoriteSongs.isNotEmpty(),
                    isReorderingFavorites = uiState.isReorderingFavorites,
                    trackCount = when (uiState.activeTab) {
                        MainTab.NAVIDROME -> when (uiState.navidromeSubTab) {
                            NavidromeSubTab.LIBRARY -> uiState.navidromeAllSongs.size
                            NavidromeSubTab.FAVORITES -> uiState.navidromeFavoriteSongs.size
                            NavidromeSubTab.RECENT -> uiState.navidromeRecentSongs.size
                        }
                        MainTab.FAVORITES -> uiState.favoriteSongs.size
                        else -> uiState.allSongs.size
                    },
                    sortMode = uiState.sortMode,
                    connectivity = uiState.connectivity,
                    onConnectivityClick = {
                        viewModel.refreshConnectivity()
                        viewModel.selectTab(MainTab.ACCOUNTS)
                    },
                    onToggleSort = viewModel::toggleSortMode,
                    onToggleFavoritesReorder = viewModel::toggleFavoritesReorderMode,
                    onAddFolderClick = { folderPickerLauncher.launch(null) },
                )

                AnimatedContent(
                    targetState = Triple(
                        uiState.isLibraryEmpty,
                        uiState.activeTab,
                        uiState.isNavidromeConnected,
                    ),
                    transitionSpec = {
                        fadeIn(tween(240)) togetherWith fadeOut(tween(180))
                    },
                    modifier = Modifier.weight(1f),
                    label = "main_content_switch",
                ) { (isEmpty, activeTab, isNavidromeConnected) ->
                    when {
                        activeTab == MainTab.ACCOUNTS -> AccountsScreen(
                            uiState = uiState,
                            onOpenBrowserBridge = { idx, autoDetectAll ->
                                browserInitialIndex = idx
                                browserAutoDetectAll = autoDetectAll
                                showBrowserBridge = true
                            },
                            onImportIconUris = viewModel::onImportIconUris,
                            onLoginNavidrome = viewModel::loginToNavidrome,
                            onSyncNavidrome = viewModel::syncNavidromeCatalog,
                            onLogoutNavidrome = viewModel::logoutFromNavidrome,
                        )
                        activeTab == MainTab.NAVIDROME && isNavidromeConnected -> NavidromeScreen(
                            uiState = uiState,
                            onSearchQueryChange = viewModel::updateNavidromeSearchQuery,
                            onPlayQueue = viewModel::playQueue,
                            onPlaySongInQueue = viewModel::playSongInQueue,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onSyncCatalog = viewModel::syncNavidromeCatalog,
                        )
                        activeTab == MainTab.FAVORITES && uiState.favoriteSongs.isNotEmpty() -> FavoritesScreen(
                            uiState = uiState,
                            onPlayQueue = viewModel::playQueue,
                            onPlaySongInQueue = viewModel::playSongInQueue,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onMoveFavoriteSong = viewModel::moveFavoriteSong,
                        )
                        isEmpty -> EmptyLibraryScreen(
                            scanStatus = uiState.scanStatus,
                            onAddFolderClick = { folderPickerLauncher.launch(null) },
                        )
                        activeTab == MainTab.LIBRARY -> LibraryScreen(
                            uiState = uiState,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onSongClick = viewModel::playSong,
                            onToggleFavorite = viewModel::toggleFavorite,
                        )
                        activeTab == MainTab.FAVORITES -> FavoritesScreen(
                            uiState = uiState,
                            onPlayQueue = viewModel::playQueue,
                            onPlaySongInQueue = viewModel::playSongInQueue,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onMoveFavoriteSong = viewModel::moveFavoriteSong,
                        )
                        activeTab == MainTab.ARTISTS -> ArtistsScreen(
                            uiState = uiState,
                            onSelectArtist = viewModel::selectArtistPlaylist,
                            onSelectSubPlaylist = viewModel::selectSubPlaylist,
                            onPlayQueue = viewModel::playQueue,
                            onPlaySongInQueue = viewModel::playSongInQueue,
                            onToggleFavorite = viewModel::toggleFavorite,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (hasMiniPlayer) {
                    MiniPlayerBar(
                        playback = uiState.playback,
                        progressFlow = viewModel.playbackProgress,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSkipNext = viewModel::skipNext,
                        onExpand = { showNowPlayingSheet = true },
                    )
                }
                AnimatedVisibility(visible = hasNavidromeSubNav) {
                    NavidromeSubNavBar(
                        activeSubTab = uiState.navidromeSubTab,
                        onSelectSubTab = viewModel::selectNavidromeSubTab,
                    )
                }
                FloatingNavBar(
                    activeTab = uiState.activeTab,
                    showNavidromeTab = uiState.isNavidromeConnected,
                    onSelectTab = viewModel::selectTab,
                )
            }
        }
    }

    if (showNowPlayingSheet && uiState.playback.currentSong != null) {
        NowPlayingSheet(
            playback = uiState.playback,
            progressFlow = viewModel.playbackProgress,
            onTogglePlayPause = viewModel::togglePlayPause,
            onSeekTo = viewModel::seekTo,
            onSkipNext = viewModel::skipNext,
            onSkipPrevious = viewModel::skipPrevious,
            onToggleShuffle = viewModel::toggleShuffle,
            onCycleRepeat = viewModel::cycleRepeatMode,
            onToggleFavorite = viewModel::toggleFavorite,
            onDismiss = { showNowPlayingSheet = false },
        )
    }

    if (uiState.showStartupConsentsDialog) {
        StartupConsentsDialog(
            folderCount = uiState.folders.size,
            connectivity = uiState.connectivity,
            notificationsGranted = notificationsGranted,
            onRequestFolderAccess = { folderPickerLauncher.launch(null) },
            onRequestNotificationsPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = viewModel::dismissStartupConsents,
        )
    }

    if (showBrowserBridge) {
        val unknownLabel = stringResource(R.string.unknown_artist).lowercase()
        val syncable = remember(uiState.artistPlaylists, unknownLabel) {
            uiState.artistPlaylists.filter { it.id != unknownLabel && it.songs.isNotEmpty() }
        }
        val missing = remember(syncable) {
            syncable.filter { it.channelAvatarUrl.isNullOrBlank() }
        }
        val targets = missing.ifEmpty { syncable }
        BrowserBridgeDialog(
            artists = targets,
            initialArtistIndex = browserInitialIndex,
            initialAutoDetectAll = browserAutoDetectAll,
            onCaptureIcon = viewModel::onBrowserIconCaptured,
            onDetectAllComplete = viewModel::onDetectAllFinished,
            onOpenImportFiles = { target ->
                pendingImportTargetArtist = target
                showBrowserBridge = false
                iconImportLauncher.launch(arrayOf("image/*"))
            },
            onDismiss = {
                browserAutoDetectAll = false
                showBrowserBridge = false
            },
        )
    }

    if (uiState.pendingSharedImageUris.isNotEmpty()) {
        val unknownLabel = stringResource(R.string.unknown_artist).lowercase()
        val artists = remember(uiState.artistPlaylists, unknownLabel) {
            uiState.artistPlaylists.filter { it.id != unknownLabel && it.songs.isNotEmpty() }
        }
        val recentTarget = remember(artists, uiState.lastBrowserTargetArtistId) {
            uiState.lastBrowserTargetArtistId?.let { targetId ->
                artists.firstOrNull { it.id == targetId }
            }
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissPendingSharedImages,
            title = {
                Text(
                    text = stringResource(R.string.share_assign_title),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.share_assign_desc),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (recentTarget != null) {
                        Button(
                            onClick = { viewModel.assignPendingSharedImages(recentTarget) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_assign_recent_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.share_assign_recent_target, recentTarget.artistName),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.assignPendingSharedImages(null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_assign_auto_button"),
                        ) {
                            Text(text = stringResource(R.string.share_assign_auto))
                        }
                    } else {
                        Button(
                            onClick = { viewModel.assignPendingSharedImages(null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_assign_auto_button"),
                        ) {
                            Text(text = stringResource(R.string.share_assign_auto))
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(artists, key = { it.id }) { artist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colorScheme.surfaceContainer)
                                    .clickable { viewModel.assignPendingSharedImages(artist) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = artist.artistName,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${artist.songs.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = viewModel::dismissPendingSharedImages) {
                    Text(text = stringResource(R.string.browser_close))
                }
            },
        )
    }
}
