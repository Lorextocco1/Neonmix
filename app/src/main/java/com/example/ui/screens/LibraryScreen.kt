package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SongEntity
import com.example.ui.NeonMixUiState
import com.example.ui.ScanStatus
import com.example.ui.components.TrackCard
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight

@Composable
fun LibraryScreen(
    uiState: NeonMixUiState,
    onSearchQueryChange: (String) -> Unit,
    onSongClick: (SongEntity) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val hasMiniPlayer = uiState.playback.currentSong != null
    val currentSongUri = uiState.playback.currentSong?.documentUri
    val isPlaybackActive = uiState.playback.isPlaying

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
    ) {
        AnimatedVisibility(visible = uiState.scanStatus is ScanStatus.Scanning) {
            val scan = uiState.scanStatus as? ScanStatus.Scanning
            if (scan != null) {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.scanning_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "${scan.progress.foundTracks} brani",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onPrimaryContainer,
                            )
                        }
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

        // Translucent Marble-Glass Search Bar with Gaussian Backlight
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
                    intensity = if (uiState.searchQuery.isNotEmpty()) 0.44f else 0.26f,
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
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_hint),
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
                    if (uiState.searchQuery.isNotEmpty()) {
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
                    .testTag("search_tracks_input"),
            )
        }

        // High-FPS Cataloged Songs List
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom = if (hasMiniPlayer) 188.dp else 104.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(
                items = uiState.librarySongs,
                key = { it.documentUri },
                contentType = { "track" },
            ) { song ->
                val isCurrent = currentSongUri == song.documentUri
                val isPlaying = isCurrent && isPlaybackActive
                TrackCard(
                    song = song,
                    isCurrent = isCurrent,
                    isPlaying = isPlaying,
                    onClick = { onSongClick(song) },
                    onToggleFavorite = { onToggleFavorite(song) },
                )
            }
        }
    }
}
