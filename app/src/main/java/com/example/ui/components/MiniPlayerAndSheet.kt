package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.SongEntity
import com.example.player.PlaybackProgress
import com.example.player.PlaybackState
import com.example.player.RepeatMode
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight
import com.example.ui.theme.neonCircleBacklight
import kotlinx.coroutines.flow.StateFlow

@Composable
fun MiniPlayerBar(
    playback: PlaybackState,
    progressFlow: StateFlow<PlaybackProgress>,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = playback.currentSong ?: return
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .neonBacklight(
                    primaryColor = colorScheme.primary,
                    secondaryColor = colorScheme.tertiary,
                    cornerRadius = 26.dp,
                    blurRadius = 20.dp,
                    spread = 3.dp,
                    intensity = if (playback.isPlaying) 0.56f else 0.38f,
                )
                .clip(shape)
                .marbleGlass(
                    tintColor = colorScheme.surfaceContainerHigh,
                    accentColor = colorScheme.primary,
                    highlightColor = colorScheme.onSurface,
                    cornerRadius = 26.dp,
                    glassAlpha = 0.68f,
                    veinIntensity = 1.0f,
                )
                .clickable(onClick = onExpand)
                .testTag("mini_player_bar"),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SongArtwork(
                        artworkPath = song.artworkPath,
                        title = song.title,
                        size = 48.dp,
                        cornerRadius = 16.dp,
                        isPlaying = playback.isPlaying,
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface,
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

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .neonCircleBacklight(
                                color = colorScheme.primary,
                                secondaryColor = colorScheme.tertiary,
                                blurRadius = 14.dp,
                                spread = 3.dp,
                                intensity = 0.62f,
                            )
                            .clip(CircleShape)
                            .marbleGlass(
                                tintColor = colorScheme.primary,
                                accentColor = colorScheme.tertiary,
                                highlightColor = colorScheme.onPrimary,
                                cornerRadius = 24.dp,
                                glassAlpha = 0.88f,
                            )
                            .clickable(onClick = onTogglePlayPause)
                            .testTag("mini_play_pause_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(
                                if (playback.isPlaying) R.string.pause else R.string.play,
                            ),
                            tint = colorScheme.onPrimary,
                        )
                    }

                    IconButton(
                        onClick = onSkipNext,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mini_next_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.next_track),
                            tint = colorScheme.onSurface,
                        )
                    }
                }

                MiniPlayerProgressLine(progressFlow = progressFlow)
            }
        }
    }
}

@Composable
private fun MiniPlayerProgressLine(
    progressFlow: StateFlow<PlaybackProgress>,
) {
    val progressState by progressFlow.collectAsStateWithLifecycle()
    val colorScheme = MaterialTheme.colorScheme
    val fraction = if (progressState.durationMs > 0L) {
        (progressState.positionMs.toFloat() / progressState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    LinearProgressIndicator(
        progress = { fraction },
        color = colorScheme.primary,
        trackColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    playback: PlaybackState,
    progressFlow: StateFlow<PlaybackProgress>,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val song = playback.currentSong ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colorScheme = MaterialTheme.colorScheme

    val playButtonCorner by animateDpAsState(
        targetValue = if (playback.isPlaying) 24.dp else 38.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "play_button_morph",
    )

    val dynamicGlow = if (playback.isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "now_playing_glow")
        val animatedGlow by infiniteTransition.animateFloat(
            initialValue = 0.50f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
                repeatMode = AnimRepeatMode.Reverse,
            ),
            label = "now_playing_pulse",
        )
        animatedGlow
    } else {
        0.35f
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Artwork with True Gaussian Neon Aura
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(228.dp)
                    .neonBacklight(
                        primaryColor = colorScheme.primary,
                        secondaryColor = colorScheme.tertiary,
                        cornerRadius = 32.dp,
                        blurRadius = 30.dp,
                        spread = 8.dp,
                        intensity = if (playback.isPlaying) dynamicGlow else 0.35f,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SongArtwork(
                    artworkPath = song.artworkPath,
                    title = song.title,
                    size = 224.dp,
                    cornerRadius = 32.dp,
                    isPlaying = false,
                )
            }

            // Track Info + Favorite Toggle
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Spacer(modifier = Modifier.size(48.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${song.artist} · ${song.album}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { onToggleFavorite(song) },
                        modifier = Modifier
                            .size(48.dp)
                            .then(
                                if (song.isFavorite) {
                                    Modifier.neonCircleBacklight(
                                        color = colorScheme.tertiary,
                                        blurRadius = 14.dp,
                                        spread = 2.dp,
                                        intensity = 0.55f,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .testTag("now_playing_favorite_button"),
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
                            tint = if (song.isFavorite) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (song.relativePath.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .marbleGlass(
                                tintColor = colorScheme.secondaryContainer,
                                accentColor = colorScheme.secondary,
                                highlightColor = colorScheme.onSurface,
                                cornerRadius = 16.dp,
                                glassAlpha = 0.68f,
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = song.relativePath,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Isolated Seek Bar & Timestamps
            NowPlayingSeekSection(
                progressFlow = progressFlow,
                onSeekTo = onSeekTo,
            )

            // Expressive Playback Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onToggleShuffle,
                    modifier = Modifier
                        .size(48.dp)
                        .then(
                            if (playback.isShuffleEnabled) {
                                Modifier.neonCircleBacklight(
                                    color = colorScheme.primary,
                                    blurRadius = 12.dp,
                                    spread = 2.dp,
                                    intensity = 0.45f,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .testTag("shuffle_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = stringResource(R.string.shuffle),
                        tint = if (playback.isShuffleEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("previous_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.previous_track),
                        tint = colorScheme.onSurface,
                        modifier = Modifier.size(34.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .neonBacklight(
                            primaryColor = colorScheme.primary,
                            secondaryColor = colorScheme.tertiary,
                            cornerRadius = playButtonCorner,
                            blurRadius = 22.dp,
                            spread = 5.dp,
                            intensity = if (playback.isPlaying) dynamicGlow else 0.55f,
                        )
                        .clip(RoundedCornerShape(playButtonCorner))
                        .marbleGlass(
                            tintColor = colorScheme.primary,
                            accentColor = colorScheme.tertiary,
                            highlightColor = colorScheme.onPrimary,
                            cornerRadius = playButtonCorner,
                            glassAlpha = 0.88f,
                            veinIntensity = 1.1f,
                        )
                        .clickable(onClick = onTogglePlayPause)
                        .testTag("now_playing_play_pause"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (playback.isPlaying) R.string.pause else R.string.play,
                        ),
                        tint = colorScheme.onPrimary,
                        modifier = Modifier.size(38.dp),
                    )
                }

                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("next_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.next_track),
                        tint = colorScheme.onSurface,
                        modifier = Modifier.size(34.dp),
                    )
                }

                IconButton(
                    onClick = onCycleRepeat,
                    modifier = Modifier
                        .size(48.dp)
                        .then(
                            if (playback.repeatMode != RepeatMode.OFF) {
                                Modifier.neonCircleBacklight(
                                    color = colorScheme.tertiary,
                                    blurRadius = 12.dp,
                                    spread = 2.dp,
                                    intensity = 0.45f,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .testTag("repeat_button"),
                ) {
                    val repeatIcon = when (playback.repeatMode) {
                        RepeatMode.ONE -> Icons.Rounded.RepeatOne
                        else -> Icons.Rounded.Repeat
                    }
                    val repeatTint = if (playback.repeatMode != RepeatMode.OFF) {
                        colorScheme.tertiary
                    } else {
                        colorScheme.onSurfaceVariant
                    }
                    Icon(
                        imageVector = repeatIcon,
                        contentDescription = stringResource(R.string.repeat),
                        tint = repeatTint,
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun NowPlayingSeekSection(
    progressFlow: StateFlow<PlaybackProgress>,
    onSeekTo: (Long) -> Unit,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val colorScheme = MaterialTheme.colorScheme
    val maxDuration = progress.durationMs.coerceAtLeast(1L)
    val sliderValue = (progress.positionMs.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = sliderValue,
            onValueChange = { fraction ->
                onSeekTo((fraction * maxDuration).toLong())
            },
            colors = SliderDefaults.colors(
                thumbColor = colorScheme.primary,
                activeTrackColor = colorScheme.primary,
                inactiveTrackColor = colorScheme.surfaceContainerHighest,
            ),
            modifier = Modifier.testTag("now_playing_seek_slider"),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDurationMs(progress.positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatDurationMs(progress.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
            )
        }
    }
}
