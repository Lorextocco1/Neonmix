package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.SongEntity
import com.example.network.ConnectivityState
import com.example.network.NetworkTransport
import com.example.ui.MainTab
import com.example.ui.NavidromeSubTab
import com.example.ui.SortMode
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight
import com.example.ui.theme.neonCircleBacklight
import java.io.File
import java.util.Locale

@Composable
fun NeonMixTopBar(
    showAddFolderButton: Boolean,
    showSortToggle: Boolean,
    showConnectivityBadge: Boolean,
    showFavoritesReorderButton: Boolean,
    isReorderingFavorites: Boolean,
    trackCount: Int,
    sortMode: SortMode,
    connectivity: ConnectivityState,
    onConnectivityClick: () -> Unit,
    onToggleSort: () -> Unit,
    onToggleFavoritesReorder: () -> Unit,
    onAddFolderClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val hasRightActions = showSortToggle || showAddFolderButton || showFavoritesReorderButton

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .neonCircleBacklight(
                        color = colorScheme.primary,
                        secondaryColor = colorScheme.tertiary,
                        blurRadius = 12.dp,
                        spread = 4.dp,
                        intensity = 0.85f,
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(colorScheme.primary, colorScheme.tertiary),
                        ),
                    ),
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                ),
                color = colorScheme.onBackground,
            )
            if (trackCount > 0) {
                Box(
                    modifier = Modifier
                        .neonBacklight(
                            primaryColor = colorScheme.primary,
                            cornerRadius = 20.dp,
                            blurRadius = 12.dp,
                            spread = 2.dp,
                            intensity = 0.38f,
                        )
                        .clip(CircleShape)
                        .marbleGlass(
                            tintColor = colorScheme.primaryContainer,
                            accentColor = colorScheme.primary,
                            highlightColor = colorScheme.onSurface,
                            cornerRadius = 20.dp,
                            glassAlpha = 0.65f,
                            veinIntensity = 0.7f,
                        ),
                ) {
                    Text(
                        text = trackCount.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                }
            }

            if (showConnectivityBadge) {
                TopBarConnectivityBadge(
                    connectivity = connectivity,
                    onClick = onConnectivityClick,
                )
            }
        }

        if (hasRightActions) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (showFavoritesReorderButton) {
                    FavoritesReorderToggleButton(
                        isReordering = isReorderingFavorites,
                        onToggle = onToggleFavoritesReorder,
                    )
                }

                if (showSortToggle) {
                    SortModeToggleButton(
                        sortMode = sortMode,
                        onToggle = onToggleSort,
                    )
                }

                if (showAddFolderButton) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .neonCircleBacklight(
                                color = colorScheme.primary,
                                secondaryColor = colorScheme.tertiary,
                                blurRadius = 14.dp,
                                spread = 3.dp,
                                intensity = 0.56f,
                            )
                            .clip(CircleShape)
                            .marbleGlass(
                                tintColor = colorScheme.primaryContainer,
                                accentColor = colorScheme.primary,
                                highlightColor = colorScheme.onSurface,
                                cornerRadius = 24.dp,
                                glassAlpha = 0.72f,
                                veinIntensity = 0.85f,
                            )
                            .clickable(
                                onClick = onAddFolderClick,
                                indication = ripple(),
                                interactionSource = null,
                            )
                            .testTag("add_folder_top_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.cd_add_folder),
                            tint = colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBarConnectivityBadge(
    connectivity: ConnectivityState,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val icon = when {
        connectivity.isAppNetworkBlocked -> Icons.Rounded.WifiFind
        connectivity.isOnline && connectivity.transport == NetworkTransport.WIFI -> Icons.Rounded.Wifi
        connectivity.isOnline && connectivity.transport == NetworkTransport.CELLULAR -> Icons.Rounded.SignalCellularAlt
        connectivity.isOnline -> Icons.Rounded.Language
        connectivity.isConnecting -> Icons.Rounded.WifiFind
        else -> Icons.Rounded.WifiOff
    }
    val glowColor = when {
        connectivity.isAppNetworkBlocked -> colorScheme.error
        connectivity.isOnline -> colorScheme.primary
        connectivity.isConnecting -> colorScheme.secondary
        else -> colorScheme.error
    }
    val containerTint = when {
        connectivity.isAppNetworkBlocked -> colorScheme.errorContainer
        connectivity.isOnline -> colorScheme.primaryContainer
        connectivity.isConnecting -> colorScheme.secondaryContainer
        else -> colorScheme.errorContainer
    }
    val iconTint = when {
        connectivity.isAppNetworkBlocked -> colorScheme.onErrorContainer
        connectivity.isOnline -> colorScheme.onPrimaryContainer
        connectivity.isConnecting -> colorScheme.onSecondaryContainer
        else -> colorScheme.onErrorContainer
    }
    val statusDescription = stringResource(
        when {
            connectivity.isAppNetworkBlocked -> R.string.network_app_blocked_title
            connectivity.isOnline && connectivity.transport == NetworkTransport.WIFI -> R.string.network_online_wifi
            connectivity.isOnline && connectivity.transport == NetworkTransport.CELLULAR -> R.string.network_online_cellular
            connectivity.isOnline -> R.string.network_online_other
            connectivity.isConnecting -> R.string.network_checking
            else -> R.string.network_offline
        },
    )

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                onClick = onClick,
                indication = null,
                interactionSource = null,
            )
            .semantics { contentDescription = statusDescription }
            .testTag("topbar_connectivity_indicator"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .neonCircleBacklight(
                    color = glowColor,
                    blurRadius = 10.dp,
                    spread = 2.dp,
                    intensity = if (connectivity.isOnline) 0.55f else 0.40f,
                )
                .clip(CircleShape)
                .marbleGlass(
                    tintColor = containerTint,
                    accentColor = glowColor,
                    highlightColor = colorScheme.onSurface,
                    cornerRadius = 16.dp,
                    glassAlpha = 0.72f,
                    veinIntensity = 0.75f,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun SortModeToggleButton(
    sortMode: SortMode,
    onToggle: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isRecent = sortMode == SortMode.LAST_DOWNLOADED
    val tintColor by animateColorAsState(
        targetValue = if (isRecent) colorScheme.tertiaryContainer else colorScheme.surfaceContainerHigh,
        animationSpec = tween(220),
        label = "sort_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isRecent) colorScheme.onTertiaryContainer else colorScheme.onSurface,
        animationSpec = tween(220),
        label = "sort_fg",
    )
    val glowIntensity by animateFloatAsState(
        targetValue = if (isRecent) 0.58f else 0.34f,
        animationSpec = tween(240),
        label = "sort_glow",
    )
    val toggleDescription = stringResource(R.string.cd_toggle_sort)

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .neonBacklight(
                primaryColor = if (isRecent) colorScheme.tertiary else colorScheme.primary,
                secondaryColor = colorScheme.primary,
                cornerRadius = 24.dp,
                blurRadius = 14.dp,
                spread = 2.dp,
                intensity = glowIntensity,
            )
            .clip(CircleShape)
            .marbleGlass(
                tintColor = tintColor,
                accentColor = if (isRecent) colorScheme.tertiary else colorScheme.primary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 24.dp,
                glassAlpha = 0.70f,
                veinIntensity = 0.85f,
            )
            .clickable(onClick = onToggle)
            .semantics { contentDescription = toggleDescription }
            .testTag("sort_toggle_button"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isRecent) Icons.Rounded.Schedule else Icons.Rounded.SortByAlpha,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(
                    if (isRecent) R.string.sort_recent else R.string.sort_alphabetical,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FavoritesReorderToggleButton(
    isReordering: Boolean,
    onToggle: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tintColor by animateColorAsState(
        targetValue = if (isReordering) colorScheme.tertiaryContainer else colorScheme.surfaceContainerHigh,
        animationSpec = tween(220),
        label = "fav_reorder_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isReordering) colorScheme.onTertiaryContainer else colorScheme.onSurface,
        animationSpec = tween(220),
        label = "fav_reorder_fg",
    )
    val glowIntensity by animateFloatAsState(
        targetValue = if (isReordering) 0.62f else 0.36f,
        animationSpec = tween(240),
        label = "fav_reorder_glow",
    )
    val toggleDescription = stringResource(R.string.cd_favorites_reorder_toggle)

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .neonBacklight(
                primaryColor = if (isReordering) colorScheme.tertiary else colorScheme.primary,
                secondaryColor = colorScheme.tertiary,
                cornerRadius = 24.dp,
                blurRadius = 14.dp,
                spread = 2.dp,
                intensity = glowIntensity,
            )
            .clip(CircleShape)
            .marbleGlass(
                tintColor = tintColor,
                accentColor = if (isReordering) colorScheme.tertiary else colorScheme.primary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 24.dp,
                glassAlpha = 0.72f,
                veinIntensity = 0.85f,
            )
            .clickable(onClick = onToggle)
            .semantics { contentDescription = toggleDescription }
            .testTag("favorites_reorder_toggle_button"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isReordering) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(
                    if (isReordering) R.string.favorites_reorder_done else R.string.favorites_reorder,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun FloatingNavBar(
    activeTab: MainTab,
    showNavidromeTab: Boolean,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .padding(horizontal = 10.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .neonBacklight(
                primaryColor = colorScheme.primary,
                secondaryColor = colorScheme.tertiary,
                cornerRadius = 32.dp,
                blurRadius = 22.dp,
                spread = 4.dp,
                intensity = 0.50f,
            )
            .clip(CircleShape)
            .marbleGlass(
                tintColor = colorScheme.surfaceContainerHigh,
                accentColor = colorScheme.primary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 32.dp,
                glassAlpha = 0.68f,
                veinIntensity = 1.05f,
            )
            .testTag("floating_bottom_nav"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingNavItem(
                label = stringResource(R.string.tab_library),
                selectedIcon = Icons.Rounded.LibraryMusic,
                unselectedIcon = Icons.Outlined.LibraryMusic,
                selected = activeTab == MainTab.LIBRARY,
                onClick = { onSelectTab(MainTab.LIBRARY) },
                testTag = "nav_library_tab",
                modifier = Modifier.weight(1f),
            )
            FloatingNavItem(
                label = stringResource(R.string.tab_favorites),
                selectedIcon = Icons.Rounded.Favorite,
                unselectedIcon = Icons.Outlined.FavoriteBorder,
                selected = activeTab == MainTab.FAVORITES,
                onClick = { onSelectTab(MainTab.FAVORITES) },
                testTag = "nav_favorites_tab",
                modifier = Modifier.weight(1f),
            )
            FloatingNavItem(
                label = stringResource(R.string.tab_artists),
                selectedIcon = Icons.Rounded.People,
                unselectedIcon = Icons.Outlined.People,
                selected = activeTab == MainTab.ARTISTS,
                onClick = { onSelectTab(MainTab.ARTISTS) },
                testTag = "nav_artists_tab",
                modifier = Modifier.weight(1f),
            )
            if (showNavidromeTab) {
                FloatingNavItem(
                    label = stringResource(R.string.tab_navidrome),
                    selectedIcon = Icons.Rounded.Dns,
                    unselectedIcon = Icons.Outlined.Dns,
                    selected = activeTab == MainTab.NAVIDROME,
                    onClick = { onSelectTab(MainTab.NAVIDROME) },
                    testTag = "nav_navidrome_tab",
                    modifier = Modifier.weight(1f),
                )
            }
            FloatingNavItem(
                label = stringResource(R.string.tab_accounts),
                selectedIcon = Icons.Rounded.AccountCircle,
                unselectedIcon = Icons.Outlined.AccountCircle,
                selected = activeTab == MainTab.ACCOUNTS,
                onClick = { onSelectTab(MainTab.ACCOUNTS) },
                testTag = "nav_accounts_tab",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun NavidromeSubNavBar(
    activeSubTab: NavidromeSubTab,
    onSelectSubTab: (NavidromeSubTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .neonBacklight(
                primaryColor = colorScheme.tertiary,
                secondaryColor = colorScheme.primary,
                cornerRadius = 32.dp,
                blurRadius = 20.dp,
                spread = 3.dp,
                intensity = 0.44f,
            )
            .clip(CircleShape)
            .marbleGlass(
                tintColor = colorScheme.surfaceContainerHigh,
                accentColor = colorScheme.tertiary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 32.dp,
                glassAlpha = 0.68f,
                veinIntensity = 1.0f,
            )
            .testTag("navidrome_sub_nav_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingNavItem(
                label = stringResource(R.string.navidrome_subtab_library),
                selectedIcon = Icons.Rounded.LibraryMusic,
                unselectedIcon = Icons.Outlined.LibraryMusic,
                selected = activeSubTab == NavidromeSubTab.LIBRARY,
                onClick = { onSelectSubTab(NavidromeSubTab.LIBRARY) },
                testTag = "navidrome_subtab_library",
                modifier = Modifier.weight(1f),
            )
            FloatingNavItem(
                label = stringResource(R.string.navidrome_subtab_favorites),
                selectedIcon = Icons.Rounded.Favorite,
                unselectedIcon = Icons.Outlined.FavoriteBorder,
                selected = activeSubTab == NavidromeSubTab.FAVORITES,
                onClick = { onSelectSubTab(NavidromeSubTab.FAVORITES) },
                testTag = "navidrome_subtab_favorites",
                modifier = Modifier.weight(1f),
            )
            FloatingNavItem(
                label = stringResource(R.string.navidrome_subtab_recent),
                selectedIcon = Icons.Rounded.Schedule,
                unselectedIcon = Icons.Outlined.Schedule,
                selected = activeSubTab == NavidromeSubTab.RECENT,
                onClick = { onSelectSubTab(NavidromeSubTab.RECENT) },
                testTag = "navidrome_subtab_recent",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val fgColor by animateColorAsState(
        targetValue = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
        animationSpec = tween(220),
        label = "nav_item_fg",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (selected) 0.52f else 0f,
        animationSpec = tween(240),
        label = "nav_item_glow",
    )

    Box(
        modifier = modifier
            .height(54.dp)
            .then(
                if (glowAlpha > 0.01f) {
                    Modifier.neonBacklight(
                        primaryColor = colorScheme.primary,
                        secondaryColor = colorScheme.tertiary,
                        cornerRadius = 27.dp,
                        blurRadius = 14.dp,
                        spread = 2.dp,
                        intensity = glowAlpha,
                    )
                } else {
                    Modifier
                },
            )
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.marbleGlass(
                        tintColor = colorScheme.primaryContainer,
                        accentColor = colorScheme.primary,
                        highlightColor = colorScheme.onSurface,
                        cornerRadius = 27.dp,
                        glassAlpha = 0.74f,
                        veinIntensity = 0.9f,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 3.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = if (selected) selectedIcon else unselectedIcon,
                contentDescription = label,
                tint = fgColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = fgColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TrackCard(
    song: SongEntity,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    clickEnabled: Boolean = true,
    leadingContent: (@Composable RowScope.() -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    val heartTint = if (song.isFavorite) {
        colorScheme.tertiary
    } else {
        colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .neonBacklight(
                primaryColor = colorScheme.primary,
                secondaryColor = if (isCurrent) colorScheme.tertiary else colorScheme.secondary,
                cornerRadius = 22.dp,
                blurRadius = if (isCurrent) 18.dp else 11.dp,
                spread = if (isCurrent) 3.dp else 1.5.dp,
                intensity = if (isCurrent) 0.56f else 0.20f,
            )
            .clip(shape)
            .marbleGlass(
                tintColor = if (isCurrent) colorScheme.primaryContainer else colorScheme.surfaceContainerLow,
                accentColor = if (isCurrent) colorScheme.primary else colorScheme.secondary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 22.dp,
                glassAlpha = if (isCurrent) 0.66f else 0.72f,
                veinIntensity = if (isCurrent) 1.15f else 0.75f,
                borderWidth = if (isCurrent) 1.3.dp else 0.85.dp,
            )
            .then(
                if (clickEnabled) Modifier.clickable(onClick = onClick) else Modifier,
            )
            .testTag("track_card_${song.title}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (leadingContent != null) {
                leadingContent()
            }

            SongArtwork(
                artworkPath = song.artworkPath,
                title = song.title,
                size = 54.dp,
                cornerRadius = 16.dp,
                isPlaying = isPlaying,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    color = if (isCurrent) colorScheme.primary else colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (trailingContent != null) {
                trailingContent()
            } else {
                Text(
                    text = formatDurationMs(song.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCurrent) colorScheme.primary else colorScheme.onSurfaceVariant,
                )

                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .size(48.dp)
                        .then(
                            if (song.isFavorite) {
                                Modifier.neonCircleBacklight(
                                    color = colorScheme.tertiary,
                                    blurRadius = 10.dp,
                                    spread = 1.5.dp,
                                    intensity = 0.55f,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .testTag("favorite_heart_${song.title}"),
                ) {
                    Icon(
                        imageVector = if (song.isFavorite) {
                            Icons.Rounded.Favorite
                        } else {
                            Icons.Outlined.FavoriteBorder
                        },
                        contentDescription = stringResource(
                            if (song.isFavorite) R.string.cd_remove_favorite else R.string.cd_add_favorite,
                        ),
                        tint = heartTint,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun SongArtwork(
    artworkPath: String?,
    title: String,
    size: Dp,
    cornerRadius: Dp = 16.dp,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(cornerRadius)

    val imageRequest = remember(artworkPath, context) {
        artworkPath?.let { path ->
            val dataModel: Any = if (
                path.startsWith("http://", ignoreCase = true) ||
                path.startsWith("https://", ignoreCase = true)
            ) {
                path
            } else {
                File(path)
            }
            ImageRequest.Builder(context)
                .data(dataModel)
                .memoryCacheKey(path)
                .diskCacheKey(path)
                .size(192)
                .crossfade(false)
                .build()
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .then(
                if (isPlaying) {
                    Modifier.neonBacklight(
                        primaryColor = colorScheme.primary,
                        secondaryColor = colorScheme.tertiary,
                        cornerRadius = cornerRadius,
                        blurRadius = 12.dp,
                        spread = 2.dp,
                        intensity = 0.55f,
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .marbleGlass(
                tintColor = colorScheme.primaryContainer,
                accentColor = colorScheme.tertiary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = cornerRadius,
                glassAlpha = 0.78f,
                veinIntensity = 0.85f,
                borderWidth = if (isPlaying) 1.3.dp else 0.8.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(size * 0.44f),
        )

        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (isPlaying) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.surface.copy(alpha = 0.44f)),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedEqualizerBars(color = colorScheme.primary)
            }
        }
    }
}

@Composable
fun AnimatedEqualizerBars(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "eq_bars")
    val bar1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_1",
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(340, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_2",
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_3",
    )

    Row(
        modifier = modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(18.dp * fraction)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

fun formatDurationMs(durationMs: Long): String {
    if (durationMs <= 0L) return "--:--"
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
