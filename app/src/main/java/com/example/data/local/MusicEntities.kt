package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val trackCount: Int,
    val subfolderCount: Int,
    val lastScannedAt: Long,
)

@Immutable
@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val documentUri: String,
    val folderTreeUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val relativePath: String,
    val parentFolderName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val artworkPath: String?,
    val addedAt: Long,
    val fileModifiedAt: Long = 0L,
    val isFavorite: Boolean = false,
    val favoriteOrder: Int = 0,
)

@Immutable
@Entity(tableName = "google_account")
data class GoogleAccountEntity(
    @PrimaryKey val id: Int = 0,
    val email: String,
    val displayName: String,
    val photoUrl: String?,
    val lastSyncedAt: Long = 0L,
    val matchedChannelsCount: Int = 0,
    val createdPlaylistsCount: Int = 0,
)

@Immutable
@Entity(tableName = "artist_channels")
data class ArtistChannelEntity(
    @PrimaryKey val artistKey: String,
    val channelId: String,
    val channelTitle: String,
    val avatarUrl: String?,
    val bannerUrl: String?,
    val syncedAt: Long,
)

@Immutable
@Entity(tableName = "artist_sub_playlists")
data class ArtistSubPlaylistEntity(
    @PrimaryKey val playlistId: String,
    val artistKey: String,
    val title: String,
    val thumbnailUrl: String?,
    val sourceType: String,
    val syncedAt: Long,
)

@Immutable
@Entity(tableName = "artist_sub_playlist_songs")
data class ArtistSubPlaylistSongEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    val playlistId: String,
    val artistKey: String,
    val songDocumentUri: String,
    val position: Int,
)

@Immutable
@Entity(tableName = "navidrome_account")
data class NavidromeAccountEntity(
    @PrimaryKey val id: Int = 0,
    val serverUrl: String,
    val username: String,
    val subsonicSalt: String,
    val subsonicToken: String,
    val serverVersion: String = "",
    val trackCount: Int = 0,
    val lastSyncedAt: Long = 0L,
)

@Immutable
@Entity(tableName = "navidrome_tracks")
data class NavidromeTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val streamUrl: String,
    val coverArtUrl: String?,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAt: Long = 0L,
    val isFavorite: Boolean = false,
    val favoriteOrder: Int = 0,
    val recentOrder: Int = Int.MAX_VALUE,
) {
    fun toSongEntity(): SongEntity = SongEntity(
        documentUri = streamUrl,
        folderTreeUri = NAVIDROME_SOURCE_URI,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        relativePath = album,
        parentFolderName = "Navidrome",
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        artworkPath = coverArtUrl,
        addedAt = createdAt,
        fileModifiedAt = createdAt,
        isFavorite = isFavorite,
        favoriteOrder = favoriteOrder,
    )

    companion object {
        const val NAVIDROME_SOURCE_URI = "navidrome://home-server"
    }
}
