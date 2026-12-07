package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SongEntity
import com.example.ui.NavidromeAuthStatus
import com.example.ui.NavidromeSubTab
import com.example.ui.NeonMixUiState
import com.example.ui.components.TrackCard
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight
import com.example.ui.theme.neonCircleBacklight

@Composable
fun NavidromeScreen(
    uiState: NeonMixUiState,
    onSearchQueryChange: (String) -> Unit,
    onPlayQueue: (List<SongEntity>, Boolean) -> Unit,
    onPlaySongInQueue: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onSyncCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val hasMiniPlayer = uiState.playback.currentSong != null
    val currentSongUri = uiState.playback.currentSong?.documentUri
    val isPlaybackActive = uiState.playback.isPlaying
    val isSyncing = uiState.navidromeAuthStatus is NavidromeAuthStatus.Connecting
    val account = uiState.navidromeAccount
    val allServerSongs = uiState.navidromeAllSongs
    val activeSubTab = uiState.navidromeSubTab
    val activeSectionSongs = when (activeSubTab) {
        NavidromeSubTab.LIBRARY -> allServerSongs
        NavidromeSubTab.FAVORITES -> uiState.navidromeFavoriteSongs
        NavidromeSubTab.RECENT -> uiState.navidromeRecentSongs
    }
    val visibleSongs = uiState.navidromeSongs
    val serverUrlLabel = account?.serverUrl.orEmpty()

    val sectionHeaderTitle = when (activeSubTab) {
        NavidromeSubTab.LIBRARY -> "${stringResource(R.string.tab_navidrome)} · ${stringResource(R.string.navidrome_subtab_library)}"
        NavidromeSubTab.FAVORITES -> "${stringResource(R.string.tab_navidrome)} · ${stringResource(R.string.navidrome_subtab_favorites)}"
        NavidromeSubTab.RECENT -> "${stringResource(R.string.tab_navidrome)} · ${stringResource(R.string.navidrome_subtab_recent)}"
    }
    val sectionHeaderSubtitle = when (activeSubTab) {
        NavidromeSubTab.LIBRARY -> stringResource(
            R.string.navidrome_section_library_subtitle,
            activeSectionSongs.size,
            serverUrlLabel,
        )
        NavidromeSubTab.FAVORITES -> stringResource(
            R.string.navidrome_section_favorites_subtitle,
            activeSectionSongs.size,
            serverUrlLabel,
        )
        NavidromeSubTab.RECENT -> stringResource(
            R.string.navidrome_section_recent_subtitle,
            activeSectionSongs.size,
            serverUrlLabel,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
    ) {
        AnimatedVisibility(visible = isSyncing) {
            val status = uiState.navidromeAuthStatus as? NavidromeAuthStatus.Connecting
            if (status != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .neonBacklight(
                            primaryColor = colorScheme.primary,
                            cornerRadius = 20.dp,
                            blurRadius = 16.dp,
                            spread = 2.dp,
                            intensity = 0.45f,
                        )
                        .clip(RoundedCornerShape(20.dp))
                        .marbleGlass(
                            tintColor = colorScheme.primaryContainer,
                            accentColor = colorScheme.primary,
                            highlightColor = colorScheme.onSurface,
                            cornerRadius = 20.dp,
                            glassAlpha = 0.68f,
                        ),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = status.message,
                            style = MaterialTheme.typography.titleSmall,
                            color = colorScheme.onPrimaryContainer,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            color = colorScheme.primary,
                            trackColor = colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                        )
                    }
                }
            }
        }

        if (allServerSongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp)
                    .padding(bottom = if (hasMiniPlayer) 252.dp else 168.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .neonCircleBacklight(
                                color = colorScheme.primary,
                                secondaryColor = colorScheme.tertiary,
                                blurRadius = 24.dp,
                                spread = 5.dp,
                                intensity = 0.50f,
                            )
                            .clip(CircleShape)
                            .marbleGlass(
                                tintColor = colorScheme.primaryContainer,
                                accentColor = colorScheme.primary,
                                highlightColor = colorScheme.onSurface,
                                cornerRadius = 42.dp,
                                glassAlpha = 0.72f,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(38.dp),
                        )
                    }

                    Text(
                        text = stringResource(R.string.navidrome_empty_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.navidrome_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(CircleShape)
                            .marbleGlass(
                                tintColor = colorScheme.primary,
                                accentColor = colorScheme.tertiary,
                                highlightColor = colorScheme.onPrimary,
                                cornerRadius = 24.dp,
                                glassAlpha = 0.88f,
                            )
                            .clickable(enabled = !isSyncing, onClick = onSyncCatalog)
                            .testTag("navidrome_empty_sync_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = null,
                                tint = colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.navidrome_sync_cta),
                                style = MaterialTheme.typography.labelLarge,
                                color = colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
            return
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .neonBacklight(
                    primaryColor = colorScheme.primary,
                    secondaryColor = colorScheme.secondary,
                    cornerRadius = 24.dp,
                    blurRadius = 15.dp,
                    spread = 2.dp,
                    intensity = if (uiState.navidromeSearchQuery.isNotEmpty()) 0.44f else 0.26f,
                )
                .clip(RoundedCornerShape(24.dp))
                .marbleGlass(
                    tintColor = colorScheme.surfaceContainerHigh,
                    accentColor = colorScheme.primary,
                    highlightColor = colorScheme.onSurface,
                    cornerRadius = 24.dp,
                    glassAlpha = 0.68f,
                    veinIntensity = 0.9f,
                ),
        ) {
            TextField(
                value = uiState.navidromeSearchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.navidrome_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colorScheme.primary,
                    )
                },
                trailingIcon = {
                    if (uiState.navidromeSearchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancella ricerca",
                            )
                        }
                    }
                },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("navidrome_search_input"),
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom = if (hasMiniPlayer) 252.dp else 168.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "navidrome_header", contentType = "header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .neonBacklight(
                            primaryColor = if (activeSubTab == NavidromeSubTab.FAVORITES) {
                                colorScheme.tertiary
                            } else {
                                colorScheme.primary
                            },
                            secondaryColor = colorScheme.tertiary,
                            cornerRadius = 24.dp,
                            blurRadius = 18.dp,
                            spread = 3.dp,
                            intensity = 0.40f,
                        )
                        .clip(RoundedCornerShape(24.dp))
                        .marbleGlass(
                            tintColor = colorScheme.surfaceContainer,
                            accentColor = if (activeSubTab == NavidromeSubTab.FAVORITES) {
                                colorScheme.tertiary
                            } else {
                                colorScheme.primary
                            },
                            highlightColor = colorScheme.onSurface,
                            cornerRadius = 24.dp,
                            glassAlpha = 0.70f,
                            veinIntensity = 0.95f,
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = sectionHeaderTitle,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = sectionHeaderSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            IconButton(
                                onClick = onSyncCatalog,
                                enabled = !isSyncing,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("navidrome_header_sync_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = stringResource(R.string.cd_navidrome_sync),
                                    tint = colorScheme.primary,
                                )
                            }
                        }

                        if (activeSectionSongs.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .neonBacklight(
                                            primaryColor = colorScheme.primary,
                                            secondaryColor = colorScheme.tertiary,
                                            cornerRadius = 24.dp,
                                            blurRadius = 14.dp,
                                            spread = 2.dp,
                                            intensity = 0.52f,
                                        )
                                        .clip(CircleShape)
                                        .marbleGlass(
                                            tintColor = colorScheme.primary,
                                            accentColor = colorScheme.tertiary,
                                            highlightColor = colorScheme.onPrimary,
                                            cornerRadius = 24.dp,
                                            glassAlpha = 0.88f,
                                        )
                                        .clickable {
                                            onPlayQueue(visibleSongs.ifEmpty { activeSectionSongs }, false)
                                        }
                                        .testTag("navidrome_play_all_button"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = colorScheme.onPrimary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.play_playlist),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colorScheme.onPrimary,
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(CircleShape)
                                        .marbleGlass(
                                            tintColor = colorScheme.secondaryContainer,
                                            accentColor = colorScheme.secondary,
                                            highlightColor = colorScheme.onSurface,
                                            cornerRadius = 24.dp,
                                            glassAlpha = 0.72f,
                                        )
                                        .clickable {
                                            onPlayQueue(visibleSongs.ifEmpty { activeSectionSongs }, true)
                                        }
                                        .testTag("navidrome_shuffle_button"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shuffle,
                                            contentDescription = null,
                                            tint = colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.shuffle_playlist),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (activeSectionSongs.isEmpty()) {
                item(key = "navidrome_subtab_empty", contentType = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 28.dp, start = 12.dp, end = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (activeSubTab == NavidromeSubTab.FAVORITES) {
                                    Icons.Rounded.Favorite
                                } else {
                                    Icons.Rounded.Schedule
                                },
                                contentDescription = null,
                                tint = colorScheme.tertiary,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (activeSubTab == NavidromeSubTab.FAVORITES) {
                                        R.string.navidrome_favorites_empty_title
                                    } else {
                                        R.string.navidrome_recent_empty_title
                                    },
                                ),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onBackground,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(
                                    if (activeSubTab == NavidromeSubTab.FAVORITES) {
                                        R.string.navidrome_favorites_empty_subtitle
                                    } else {
                                        R.string.navidrome_recent_empty_subtitle
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = visibleSongs,
                    key = { "${activeSubTab.name}_${it.documentUri}" },
                    contentType = { "track" },
                ) { song ->
                    val isCurrent = currentSongUri == song.documentUri
                    val isPlaying = isCurrent && isPlaybackActive
                    TrackCard(
                        song = song,
                        isCurrent = isCurrent,
                        isPlaying = isPlaying,
                        onClick = { onPlaySongInQueue(song, visibleSongs) },
                        onToggleFavorite = { onToggleFavorite(song) },
                    )
                }
            }
        }
    }
}
