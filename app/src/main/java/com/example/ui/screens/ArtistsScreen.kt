package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.SongEntity
import com.example.ui.ArtistPlaylist
import com.example.ui.ArtistSubPlaylist
import com.example.ui.NeonMixUiState
import com.example.ui.components.TrackCard
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight
import com.example.ui.theme.neonCircleBacklight
import java.io.File

@Composable
fun ArtistsScreen(
    uiState: NeonMixUiState,
    onSelectArtist: (String?) -> Unit,
    onSelectSubPlaylist: (String?) -> Unit,
    onPlayQueue: (List<SongEntity>, Boolean) -> Unit,
    onPlaySongInQueue: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedArtist = uiState.selectedArtist
    val selectedSubPlaylist = uiState.selectedSubPlaylist
    val hasMiniPlayer = uiState.playback.currentSong != null

    AnimatedContent(
        targetState = selectedArtist to selectedSubPlaylist,
        transitionSpec = {
            fadeIn(tween(220)) togetherWith fadeOut(tween(160))
        },
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        label = "artists_navigation_transition",
    ) { (artist, subPlaylist) ->
        when {
            artist == null -> {
                ArtistsPlaylistOverview(
                    playlists = uiState.artistPlaylists,
                    hasMiniPlayer = hasMiniPlayer,
                    onPlaylistClick = { onSelectArtist(it.id) },
                    onQuickPlay = { onPlayQueue(it.songs, false) },
                )
            }
            subPlaylist != null -> {
                BackHandler {
                    onSelectSubPlaylist(null)
                }
                SubPlaylistDetail(
                    artistName = artist.artistName,
                    subPlaylist = subPlaylist,
                    currentSongUri = uiState.playback.currentSong?.documentUri,
                    isPlaying = uiState.playback.isPlaying,
                    hasMiniPlayer = hasMiniPlayer,
                    onBack = { onSelectSubPlaylist(null) },
                    onPlayAll = { onPlayQueue(subPlaylist.songs, false) },
                    onShuffleAll = { onPlayQueue(subPlaylist.songs, true) },
                    onSongClick = { song -> onPlaySongInQueue(song, subPlaylist.songs) },
                    onToggleFavorite = onToggleFavorite,
                )
            }
            else -> {
                BackHandler {
                    onSelectArtist(null)
                }
                ArtistPlaylistDetail(
                    playlist = artist,
                    currentSongUri = uiState.playback.currentSong?.documentUri,
                    isPlaying = uiState.playback.isPlaying,
                    hasMiniPlayer = hasMiniPlayer,
                    onBack = { onSelectArtist(null) },
                    onPlayAll = { onPlayQueue(artist.songs, false) },
                    onShuffleAll = { onPlayQueue(artist.songs, true) },
                    onSubPlaylistClick = { onSelectSubPlaylist(it.playlistId) },
                    onSubPlaylistQuickPlay = { onPlayQueue(it.songs, false) },
                    onSongClick = { song -> onPlaySongInQueue(song, artist.songs) },
                    onToggleFavorite = onToggleFavorite,
                )
            }
        }
    }
}

@Composable
private fun ArtistsPlaylistOverview(
    playlists: List<ArtistPlaylist>,
    hasMiniPlayer: Boolean,
    onPlaylistClick: (ArtistPlaylist) -> Unit,
    onQuickPlay: (ArtistPlaylist) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 6.dp,
            bottom = if (hasMiniPlayer) 188.dp else 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "artists_header", contentType = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.tab_artists),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.artists_subtitle, playlists.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }

                Box(
                    modifier = Modifier
                        .neonBacklight(
                            primaryColor = colorScheme.secondary,
                            cornerRadius = 20.dp,
                            blurRadius = 14.dp,
                            spread = 2.dp,
                            intensity = 0.42f,
                        )
                        .clip(CircleShape)
                        .marbleGlass(
                            tintColor = colorScheme.secondaryContainer,
                            accentColor = colorScheme.secondary,
                            highlightColor = colorScheme.onSurface,
                            cornerRadius = 20.dp,
                            glassAlpha = 0.68f,
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "${playlists.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        items(
            items = playlists,
            key = { it.id },
            contentType = { "artist_playlist" },
        ) { playlist ->
            ArtistPlaylistCard(
                playlist = playlist,
                onClick = { onPlaylistClick(playlist) },
                onQuickPlay = { onQuickPlay(playlist) },
            )
        }
    }
}

@Composable
private fun ArtistPlaylistCard(
    playlist: ArtistPlaylist,
    onClick: () -> Unit,
    onQuickPlay: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .neonBacklight(
                primaryColor = colorScheme.primary,
                secondaryColor = colorScheme.secondary,
                cornerRadius = 24.dp,
                blurRadius = 14.dp,
                spread = 2.dp,
                intensity = 0.28f,
            )
            .clip(shape)
            .marbleGlass(
                tintColor = colorScheme.surfaceContainerLow,
                accentColor = colorScheme.primary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 24.dp,
                glassAlpha = 0.70f,
                veinIntensity = 0.9f,
            )
            .clickable(onClick = onClick)
            .testTag("artist_playlist_card_${playlist.artistName}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ChannelAvatarArtwork(
                avatarUrl = playlist.channelAvatarUrl,
                fallbackArtworks = playlist.coverArtworks,
                contentTitle = playlist.artistName,
                size = 64.dp,
                cornerRadius = 18.dp,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = playlist.artistName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val trackWord = if (playlist.songs.size == 1) "brano" else "brani"
                val subSuffix = if (playlist.subPlaylists.isNotEmpty()) {
                    " · ${playlist.subPlaylists.size} playlist"
                } else {
                    ""
                }
                Text(
                    text = "${playlist.songs.size} $trackWord$subSuffix · ${formatDurationMs(playlist.totalDurationMs)}",
                    style = MaterialTheme.typography.labelMedium,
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
                        intensity = 0.54f,
                    )
                    .clip(CircleShape)
                    .marbleGlass(
                        tintColor = colorScheme.primaryContainer,
                        accentColor = colorScheme.primary,
                        highlightColor = colorScheme.onSurface,
                        cornerRadius = 24.dp,
                        glassAlpha = 0.72f,
                    )
                    .clickable(
                        onClick = onQuickPlay,
                        indication = ripple(),
                        interactionSource = null,
                    )
                    .testTag("play_artist_${playlist.artistName}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.play_playlist),
                    tint = colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun ArtistPlaylistDetail(
    playlist: ArtistPlaylist,
    currentSongUri: String?,
    isPlaying: Boolean,
    hasMiniPlayer: Boolean,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onSubPlaylistClick: (ArtistSubPlaylist) -> Unit,
    onSubPlaylistQuickPlay: (ArtistSubPlaylist) -> Unit,
    onSongClick: (SongEntity) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val safeBannerUrl = playlist.channelBannerUrl?.takeIf {
        it.startsWith("https://", ignoreCase = true)
    }
    val bannerRequest = remember(safeBannerUrl, context) {
        safeBannerUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .crossfade(true)
                .build()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 4.dp,
            bottom = if (hasMiniPlayer) 188.dp else 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "playlist_detail_header", contentType = "detail_header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .neonBacklight(
                        primaryColor = colorScheme.primary,
                        secondaryColor = colorScheme.tertiary,
                        cornerRadius = 28.dp,
                        blurRadius = 20.dp,
                        spread = 3.dp,
                        intensity = 0.42f,
                    )
                    .clip(RoundedCornerShape(28.dp))
                    .marbleGlass(
                        tintColor = colorScheme.surfaceContainer,
                        accentColor = colorScheme.primary,
                        highlightColor = colorScheme.onSurface,
                        cornerRadius = 28.dp,
                        glassAlpha = 0.68f,
                        veinIntensity = 1.05f,
                    ),
            ) {
                if (bannerRequest != null) {
                    AsyncImage(
                        model = bannerRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .alpha(0.28f),
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        colorScheme.surfaceContainer.copy(alpha = 0.88f),
                                    ),
                                ),
                            ),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .neonCircleBacklight(
                                    color = colorScheme.primary,
                                    blurRadius = 12.dp,
                                    spread = 2.dp,
                                    intensity = 0.34f,
                                )
                                .testTag("back_to_artists_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_artists),
                            )
                        }

                        ChannelAvatarArtwork(
                            avatarUrl = playlist.channelAvatarUrl,
                            fallbackArtworks = playlist.coverArtworks,
                            contentTitle = playlist.artistName,
                            size = 64.dp,
                            cornerRadius = 18.dp,
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.artistName,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val trackWord = if (playlist.songs.size == 1) "brano" else "brani"
                            Text(
                                text = "${playlist.songs.size} $trackWord · ${formatDurationMs(playlist.totalDurationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.primary,
                            )
                        }
                    }

                    PlaylistActionButtonsRow(
                        onPlayAll = onPlayAll,
                        onShuffleAll = onShuffleAll,
                    )
                }
            }
        }

        if (playlist.subPlaylists.isNotEmpty()) {
            item(key = "subplaylists_section_header", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.channel_playlists_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onBackground,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                )
            }

            items(
                items = playlist.subPlaylists,
                key = { "sub_${it.playlistId}" },
                contentType = { "sub_playlist" },
            ) { sub ->
                ArtistSubPlaylistCard(
                    subPlaylist = sub,
                    onClick = { onSubPlaylistClick(sub) },
                    onQuickPlay = { onSubPlaylistQuickPlay(sub) },
                )
            }

            item(key = "all_tracks_section_header", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.all_artist_tracks_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onBackground,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                )
            }
        }

        items(
            items = playlist.songs,
            key = { it.documentUri },
            contentType = { "track" },
        ) { song ->
            val isCurrent = currentSongUri == song.documentUri
            TrackCard(
                song = song,
                isCurrent = isCurrent,
                isPlaying = isCurrent && isPlaying,
                onClick = { onSongClick(song) },
                onToggleFavorite = { onToggleFavorite(song) },
            )
        }
    }
}

@Composable
private fun ArtistSubPlaylistCard(
    subPlaylist: ArtistSubPlaylist,
    onClick: () -> Unit,
    onQuickPlay: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val fallbackArtworks = remember(subPlaylist.songs) {
        subPlaylist.songs.mapNotNull { it.artworkPath }.distinct().take(4)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .neonBacklight(
                primaryColor = colorScheme.tertiary,
                secondaryColor = colorScheme.primary,
                cornerRadius = 22.dp,
                blurRadius = 14.dp,
                spread = 2.dp,
                intensity = 0.30f,
            )
            .clip(RoundedCornerShape(22.dp))
            .marbleGlass(
                tintColor = colorScheme.surfaceContainerHigh,
                accentColor = colorScheme.tertiary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 22.dp,
                glassAlpha = 0.72f,
                veinIntensity = 0.9f,
            )
            .clickable(onClick = onClick)
            .testTag("artist_subplaylist_card_${subPlaylist.title}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChannelAvatarArtwork(
                avatarUrl = subPlaylist.thumbnailUrl,
                fallbackArtworks = fallbackArtworks,
                contentTitle = subPlaylist.title,
                size = 54.dp,
                cornerRadius = 15.dp,
                defaultIcon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = subPlaylist.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val trackWord = if (subPlaylist.songs.size == 1) "brano" else "brani"
                Text(
                    text = "${subPlaylist.songs.size} $trackWord · ${formatDurationMs(subPlaylist.totalDurationMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .neonCircleBacklight(
                        color = colorScheme.tertiary,
                        secondaryColor = colorScheme.primary,
                        blurRadius = 12.dp,
                        spread = 2.dp,
                        intensity = 0.48f,
                    )
                    .clip(CircleShape)
                    .marbleGlass(
                        tintColor = colorScheme.tertiaryContainer,
                        accentColor = colorScheme.tertiary,
                        highlightColor = colorScheme.onSurface,
                        cornerRadius = 22.dp,
                        glassAlpha = 0.72f,
                    )
                    .clickable(
                        onClick = onQuickPlay,
                        indication = ripple(),
                        interactionSource = null,
                    )
                    .testTag("play_subplaylist_${subPlaylist.title}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.play_playlist),
                    tint = colorScheme.onTertiaryContainer,
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SubPlaylistDetail(
    artistName: String,
    subPlaylist: ArtistSubPlaylist,
    currentSongUri: String?,
    isPlaying: Boolean,
    hasMiniPlayer: Boolean,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onSongClick: (SongEntity) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val fallbackArtworks = remember(subPlaylist.songs) {
        subPlaylist.songs.mapNotNull { it.artworkPath }.distinct().take(4)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 4.dp,
            bottom = if (hasMiniPlayer) 188.dp else 104.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "subplaylist_detail_header", contentType = "detail_header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .neonBacklight(
                        primaryColor = colorScheme.tertiary,
                        secondaryColor = colorScheme.primary,
                        cornerRadius = 28.dp,
                        blurRadius = 20.dp,
                        spread = 3.dp,
                        intensity = 0.44f,
                    )
                    .clip(RoundedCornerShape(28.dp))
                    .marbleGlass(
                        tintColor = colorScheme.surfaceContainer,
                        accentColor = colorScheme.tertiary,
                        highlightColor = colorScheme.onSurface,
                        cornerRadius = 28.dp,
                        glassAlpha = 0.70f,
                        veinIntensity = 1.05f,
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .neonCircleBacklight(
                                    color = colorScheme.tertiary,
                                    blurRadius = 12.dp,
                                    spread = 2.dp,
                                    intensity = 0.34f,
                                )
                                .testTag("back_to_artist_detail_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_subplaylist),
                            )
                        }

                        ChannelAvatarArtwork(
                            avatarUrl = subPlaylist.thumbnailUrl,
                            fallbackArtworks = fallbackArtworks,
                            contentTitle = subPlaylist.title,
                            size = 64.dp,
                            cornerRadius = 18.dp,
                            defaultIcon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = subPlaylist.title,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val trackWord = if (subPlaylist.songs.size == 1) "brano" else "brani"
                            Text(
                                text = "$artistName · ${subPlaylist.songs.size} $trackWord · ${formatDurationMs(subPlaylist.totalDurationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    PlaylistActionButtonsRow(
                        onPlayAll = onPlayAll,
                        onShuffleAll = onShuffleAll,
                    )
                }
            }
        }

        items(
            items = subPlaylist.songs,
            key = { it.documentUri },
            contentType = { "track" },
        ) { song ->
            val isCurrent = currentSongUri == song.documentUri
            TrackCard(
                song = song,
                isCurrent = isCurrent,
                isPlaying = isCurrent && isPlaying,
                onClick = { onSongClick(song) },
                onToggleFavorite = { onToggleFavorite(song) },
            )
        }
    }
}

@Composable
private fun PlaylistActionButtonsRow(
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme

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
                    blurRadius = 16.dp,
                    spread = 3.dp,
                    intensity = 0.58f,
                )
                .clip(CircleShape)
                .marbleGlass(
                    tintColor = colorScheme.primary,
                    accentColor = colorScheme.tertiary,
                    highlightColor = colorScheme.onPrimary,
                    cornerRadius = 24.dp,
                    glassAlpha = 0.88f,
                    veinIntensity = 0.9f,
                )
                .clickable(onClick = onPlayAll)
                .testTag("playlist_play_all_button"),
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
                .neonBacklight(
                    primaryColor = colorScheme.secondary,
                    cornerRadius = 24.dp,
                    blurRadius = 14.dp,
                    spread = 2.dp,
                    intensity = 0.36f,
                )
                .clip(CircleShape)
                .marbleGlass(
                    tintColor = colorScheme.secondaryContainer,
                    accentColor = colorScheme.secondary,
                    highlightColor = colorScheme.onSurface,
                    cornerRadius = 24.dp,
                    glassAlpha = 0.72f,
                )
                .clickable(onClick = onShuffleAll)
                .testTag("playlist_shuffle_button"),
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

@Composable
private fun ChannelAvatarArtwork(
    avatarUrl: String?,
    fallbackArtworks: List<String>,
    contentTitle: String,
    size: Dp,
    cornerRadius: Dp,
    defaultIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Person,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val localFile = remember(avatarUrl) {
        avatarUrl
            ?.takeIf { !it.startsWith("http", ignoreCase = true) }
            ?.let(::File)
            ?.takeIf { it.exists() && it.length() > 0L }
    }
    val safeUrl = remember(avatarUrl, localFile) {
        if (localFile != null) null else avatarUrl?.takeIf { it.startsWith("https://", ignoreCase = true) }
    }
    var remoteLoaded by remember(localFile, safeUrl) { mutableStateOf(false) }

    val remoteRequest = remember(localFile, safeUrl, context) {
        when {
            localFile != null -> ImageRequest.Builder(context)
                .data(localFile)
                .size(256)
                .crossfade(true)
                .build()
            safeUrl != null -> ImageRequest.Builder(context)
                .data(safeUrl)
                .size(256)
                .crossfade(true)
                .build()
            else -> null
        }
    }

    if (remoteRequest != null) {
        val innerCorner = (cornerRadius - 1.5.dp).coerceAtLeast(4.dp)
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .marbleGlass(
                    tintColor = colorScheme.primaryContainer,
                    accentColor = colorScheme.primary,
                    highlightColor = colorScheme.onSurface,
                    cornerRadius = cornerRadius,
                    glassAlpha = 0.76f,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!remoteLoaded) {
                PlaylistArtworkCollage(
                    artworkPaths = fallbackArtworks,
                    size = size,
                    cornerRadius = cornerRadius,
                    defaultIcon = defaultIcon,
                )
            }
            AsyncImage(
                model = remoteRequest,
                contentDescription = contentTitle,
                contentScale = ContentScale.Crop,
                onSuccess = { remoteLoaded = true },
                onError = { remoteLoaded = false },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(1.5.dp)
                    .clip(RoundedCornerShape(innerCorner)),
            )
        }
    } else {
        PlaylistArtworkCollage(
            artworkPaths = fallbackArtworks,
            size = size,
            cornerRadius = cornerRadius,
            defaultIcon = defaultIcon,
        )
    }
}

@Composable
private fun PlaylistArtworkCollage(
    artworkPaths: List<String>,
    size: Dp,
    cornerRadius: Dp,
    defaultIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Person,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(cornerRadius)

    val requests = remember(artworkPaths, context) {
        artworkPaths.take(4).map { path ->
            ImageRequest.Builder(context)
                .data(File(path))
                .size(160)
                .crossfade(false)
                .build()
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .marbleGlass(
                tintColor = colorScheme.primaryContainer,
                accentColor = colorScheme.tertiary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = cornerRadius,
                glassAlpha = 0.78f,
                veinIntensity = 0.9f,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = defaultIcon,
            contentDescription = null,
            tint = colorScheme.onPrimaryContainer,
            modifier = Modifier.size(size * 0.46f),
        )

        when {
            requests.size >= 4 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f)) {
                        AsyncImage(
                            model = requests[0],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxSize(),
                        )
                        AsyncImage(
                            model = requests[1],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxSize(),
                        )
                    }
                    Row(modifier = Modifier.weight(1f)) {
                        AsyncImage(
                            model = requests[2],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxSize(),
                        )
                        AsyncImage(
                            model = requests[3],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxSize(),
                        )
                    }
                }
            }
            requests.isNotEmpty() -> {
                AsyncImage(
                    model = requests.first(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
