package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.local.SongEntity
import com.example.ui.NeonMixUiState
import com.example.ui.components.TrackCard
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight
import com.example.ui.theme.neonCircleBacklight

@Composable
fun FavoritesScreen(
    uiState: NeonMixUiState,
    onPlayQueue: (List<SongEntity>, Boolean) -> Unit,
    onPlaySongInQueue: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onMoveFavoriteSong: (fromIndex: Int, toIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val favorites = uiState.favoriteSongs
    val isReordering = uiState.isReorderingFavorites
    val hasMiniPlayer = uiState.playback.currentSong != null
    val currentSongUri = uiState.playback.currentSong?.documentUri
    val isPlaybackActive = uiState.playback.isPlaying
    val dragStepPx = with(LocalDensity.current) { 74.dp.toPx() }

    if (favorites.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .navigationBarsPadding()
                .padding(horizontal = 28.dp)
                .padding(bottom = if (hasMiniPlayer) 188.dp else 104.dp),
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
                            color = colorScheme.tertiary,
                            secondaryColor = colorScheme.primary,
                            blurRadius = 24.dp,
                            spread = 5.dp,
                            intensity = 0.50f,
                        )
                        .clip(CircleShape)
                        .marbleGlass(
                            tintColor = colorScheme.tertiaryContainer,
                            accentColor = colorScheme.tertiary,
                            highlightColor = colorScheme.onSurface,
                            cornerRadius = 42.dp,
                            glassAlpha = 0.72f,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = colorScheme.tertiary,
                        modifier = Modifier.size(38.dp),
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stringResource(R.string.favorites_empty_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.favorites_empty_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 6.dp,
            bottom = if (hasMiniPlayer) 188.dp else 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "favorites_header", contentType = "header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .neonBacklight(
                        primaryColor = colorScheme.tertiary,
                        secondaryColor = colorScheme.primary,
                        cornerRadius = 24.dp,
                        blurRadius = 18.dp,
                        spread = 3.dp,
                        intensity = 0.40f,
                    )
                    .clip(RoundedCornerShape(24.dp))
                    .marbleGlass(
                        tintColor = colorScheme.surfaceContainer,
                        accentColor = colorScheme.tertiary,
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
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.tab_favorites),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.favorites_subtitle, favorites.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .marbleGlass(
                                    tintColor = colorScheme.tertiaryContainer,
                                    accentColor = colorScheme.tertiary,
                                    highlightColor = colorScheme.onSurface,
                                    cornerRadius = 20.dp,
                                    glassAlpha = 0.74f,
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "${favorites.size}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .neonBacklight(
                                    primaryColor = colorScheme.tertiary,
                                    secondaryColor = colorScheme.primary,
                                    cornerRadius = 24.dp,
                                    blurRadius = 14.dp,
                                    spread = 2.dp,
                                    intensity = 0.52f,
                                )
                                .clip(CircleShape)
                                .marbleGlass(
                                    tintColor = colorScheme.tertiary,
                                    accentColor = colorScheme.primary,
                                    highlightColor = colorScheme.onTertiary,
                                    cornerRadius = 24.dp,
                                    glassAlpha = 0.88f,
                                )
                                .clickable { onPlayQueue(favorites, false) }
                                .testTag("favorites_play_all_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = colorScheme.onTertiary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.play_playlist),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colorScheme.onTertiary,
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
                                .clickable { onPlayQueue(favorites, true) }
                                .testTag("favorites_shuffle_button"),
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

                    AnimatedVisibility(visible = isReordering) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .marbleGlass(
                                    tintColor = colorScheme.tertiaryContainer,
                                    accentColor = colorScheme.tertiary,
                                    highlightColor = colorScheme.onSurface,
                                    cornerRadius = 14.dp,
                                    glassAlpha = 0.76f,
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapVert,
                                    contentDescription = null,
                                    tint = colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.favorites_reorder_hint),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }

        itemsIndexed(
            items = favorites,
            key = { _, song -> song.documentUri },
            contentType = { _, _ -> "track" },
        ) { index, song ->
            val isCurrent = currentSongUri == song.documentUri
            val currentIndexState = rememberUpdatedState(index)
            val totalCountState = rememberUpdatedState(favorites.size)
            var dragOffsetY by remember(song.documentUri) { mutableFloatStateOf(0f) }
            var isDragging by remember(song.documentUri) { mutableStateOf(false) }

            TrackCard(
                song = song,
                isCurrent = isCurrent,
                isPlaying = isCurrent && isPlaybackActive,
                clickEnabled = !isReordering,
                onClick = { onPlaySongInQueue(song, favorites) },
                onToggleFavorite = { onToggleFavorite(song) },
                modifier = Modifier
                    .animateItem()
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (isReordering) dragOffsetY else 0f
                        scaleX = if (isDragging) 1.02f else 1f
                        scaleY = if (isDragging) 1.02f else 1f
                    },
                leadingContent = if (isReordering) {
                    {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .pointerInput(song.documentUri) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            isDragging = true
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            isDragging = false
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            isDragging = false
                                            dragOffsetY = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount
                                            while (dragOffsetY <= -dragStepPx && currentIndexState.value > 0) {
                                                val idx = currentIndexState.value
                                                onMoveFavoriteSong(idx, idx - 1)
                                                dragOffsetY += dragStepPx
                                            }
                                            while (dragOffsetY >= dragStepPx && currentIndexState.value < totalCountState.value - 1) {
                                                val idx = currentIndexState.value
                                                onMoveFavoriteSong(idx, idx + 1)
                                                dragOffsetY -= dragStepPx
                                            }
                                        },
                                    )
                                }
                                .testTag("drag_handle_${song.title}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = stringResource(R.string.cd_drag_reorder),
                                tint = colorScheme.tertiary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                trailingContent = if (isReordering) {
                    {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            IconButton(
                                onClick = {
                                    if (index > 0) {
                                        onMoveFavoriteSong(index, index - 1)
                                    }
                                },
                                enabled = index > 0,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("move_up_${song.title}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.cd_move_song_up),
                                    tint = if (index > 0) {
                                        colorScheme.primary
                                    } else {
                                        colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
                                    },
                                )
                            }

                            IconButton(
                                onClick = {
                                    if (index < favorites.lastIndex) {
                                        onMoveFavoriteSong(index, index + 1)
                                    }
                                },
                                enabled = index < favorites.lastIndex,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("move_down_${song.title}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.cd_move_song_down),
                                    tint = if (index < favorites.lastIndex) {
                                        colorScheme.tertiary
                                    } else {
                                        colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
                                    },
                                )
                            }
                        }
                    }
                } else {
                    null
                },
            )
        }
    }
}
