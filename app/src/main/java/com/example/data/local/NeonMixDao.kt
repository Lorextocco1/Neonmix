package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class FavoriteOrderEntry(
    val documentUri: String,
    val favoriteOrder: Int,
)

@Dao
interface NeonMixDao {

    @Query("SELECT * FROM folders ORDER BY lastScannedAt DESC")
    fun getAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE ASC")
    fun getAllSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM google_account WHERE id = 0 LIMIT 1")
    fun getGoogleAccount(): Flow<GoogleAccountEntity?>

    @Query("SELECT * FROM artist_channels")
    fun getAllArtistChannels(): Flow<List<ArtistChannelEntity>>

    @Query("SELECT * FROM artist_sub_playlists ORDER BY title COLLATE NOCASE ASC")
    fun getAllArtistSubPlaylists(): Flow<List<ArtistSubPlaylistEntity>>

    @Query("SELECT * FROM artist_sub_playlist_songs ORDER BY position ASC")
    fun getAllArtistSubPlaylistSongs(): Flow<List<ArtistSubPlaylistSongEntity>>

    @Query("SELECT * FROM navidrome_account WHERE id = 0 LIMIT 1")
    fun getNavidromeAccount(): Flow<NavidromeAccountEntity?>

    @Query("SELECT * FROM navidrome_tracks ORDER BY title COLLATE NOCASE ASC")
    fun getAllNavidromeTracks(): Flow<List<NavidromeTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: FolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<SongEntity>)

    @Query("SELECT documentUri, favoriteOrder FROM songs WHERE isFavorite = 1")
    suspend fun getFavoriteEntries(): List<FavoriteOrderEntry>

    @Query("SELECT COALESCE(MAX(favoriteOrder), -1) FROM songs WHERE isFavorite = 1")
    suspend fun getMaxLocalFavoriteOrder(): Int

    @Query("SELECT COALESCE(MAX(favoriteOrder), -1) FROM navidrome_tracks WHERE isFavorite = 1")
    suspend fun getMaxNavidromeFavoriteOrder(): Int

    @Query("UPDATE songs SET isFavorite = :isFavorite, favoriteOrder = :favoriteOrder WHERE documentUri = :documentUri")
    suspend fun setSongFavoriteState(documentUri: String, isFavorite: Boolean, favoriteOrder: Int)

    @Query("UPDATE songs SET favoriteOrder = :favoriteOrder WHERE documentUri = :documentUri")
    suspend fun updateFavoriteOrder(documentUri: String, favoriteOrder: Int)

    @Query("SELECT id AS documentUri, favoriteOrder FROM navidrome_tracks WHERE isFavorite = 1")
    suspend fun getFavoriteNavidromeEntries(): List<FavoriteOrderEntry>

    @Query("SELECT * FROM navidrome_tracks WHERE streamUrl = :streamUrl LIMIT 1")
    suspend fun getNavidromeTrackByStreamUrl(streamUrl: String): NavidromeTrackEntity?

    @Query("UPDATE navidrome_tracks SET isFavorite = :isFavorite, favoriteOrder = :favoriteOrder WHERE streamUrl = :streamUrl")
    suspend fun setNavidromeFavoriteState(streamUrl: String, isFavorite: Boolean, favoriteOrder: Int)

    @Query("UPDATE navidrome_tracks SET favoriteOrder = :favoriteOrder WHERE streamUrl = :streamUrl")
    suspend fun updateNavidromeFavoriteOrder(streamUrl: String, favoriteOrder: Int)

    @Transaction
    suspend fun toggleFavoriteWithOrder(documentUri: String, isFavorite: Boolean) {
        if (isFavorite) {
            val nextOrder = maxOf(getMaxLocalFavoriteOrder(), getMaxNavidromeFavoriteOrder()) + 1
            setSongFavoriteState(documentUri, true, nextOrder)
        } else {
            setSongFavoriteState(documentUri, false, 0)
        }
    }

    @Transaction
    suspend fun toggleNavidromeFavoriteWithOrder(streamUrl: String, isFavorite: Boolean) {
        if (isFavorite) {
            val nextOrder = maxOf(getMaxLocalFavoriteOrder(), getMaxNavidromeFavoriteOrder()) + 1
            setNavidromeFavoriteState(streamUrl, true, nextOrder)
        } else {
            setNavidromeFavoriteState(streamUrl, false, 0)
        }
    }

    @Transaction
    suspend fun saveFavoriteOrder(orderedUris: List<String>) {
        orderedUris.forEachIndexed { index, uri ->
            updateFavoriteOrder(uri, index)
            updateNavidromeFavoriteOrder(uri, index)
        }
    }

    @Query("DELETE FROM songs WHERE folderTreeUri = :treeUri")
    suspend fun deleteSongsByFolder(treeUri: String)

    @Query("DELETE FROM folders WHERE treeUri = :treeUri")
    suspend fun deleteFolderByUri(treeUri: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoogleAccount(account: GoogleAccountEntity)

    @Query("DELETE FROM google_account")
    suspend fun deleteGoogleAccount()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArtistChannels(channels: List<ArtistChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtistChannel(channel: ArtistChannelEntity)

    @Query("DELETE FROM artist_channels")
    suspend fun clearArtistChannels()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArtistSubPlaylists(playlists: List<ArtistSubPlaylistEntity>)

    @Query("DELETE FROM artist_sub_playlists")
    suspend fun clearArtistSubPlaylists()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArtistSubPlaylistSongs(items: List<ArtistSubPlaylistSongEntity>)

    @Query("DELETE FROM artist_sub_playlist_songs")
    suspend fun clearArtistSubPlaylistSongs()

    @Transaction
    suspend fun replaceFolderCatalog(folder: FolderEntity, songs: List<SongEntity>) {
        val favoritesByUri = getFavoriteEntries().associateBy { it.documentUri }
        upsertFolder(folder)
        deleteSongsByFolder(folder.treeUri)
        if (songs.isNotEmpty()) {
            val preserved = songs.map { song ->
                val fav = favoritesByUri[song.documentUri]
                if (fav != null) {
                    song.copy(isFavorite = true, favoriteOrder = fav.favoriteOrder)
                } else {
                    song
                }
            }
            insertSongs(preserved)
        }
    }

    @Transaction
    suspend fun removeFolderAndSongs(treeUri: String) {
        deleteSongsByFolder(treeUri)
        deleteFolderByUri(treeUri)
    }

    @Transaction
    suspend fun replaceYouTubeMetadata(
        account: GoogleAccountEntity,
        channels: List<ArtistChannelEntity>,
        subPlaylists: List<ArtistSubPlaylistEntity>,
        subPlaylistSongs: List<ArtistSubPlaylistSongEntity>,
    ) {
        upsertGoogleAccount(account)
        clearArtistChannels()
        clearArtistSubPlaylists()
        clearArtistSubPlaylistSongs()
        if (channels.isNotEmpty()) insertArtistChannels(channels)
        if (subPlaylists.isNotEmpty()) insertArtistSubPlaylists(subPlaylists)
        if (subPlaylistSongs.isNotEmpty()) insertArtistSubPlaylistSongs(subPlaylistSongs)
    }

    @Transaction
    suspend fun clearYouTubeAccountData() {
        deleteGoogleAccount()
        clearArtistChannels()
        clearArtistSubPlaylists()
        clearArtistSubPlaylistSongs()
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNavidromeAccount(account: NavidromeAccountEntity)

    @Query("DELETE FROM navidrome_account")
    suspend fun deleteNavidromeAccount()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNavidromeTracks(tracks: List<NavidromeTrackEntity>)

    @Query("DELETE FROM navidrome_tracks")
    suspend fun clearNavidromeTracks()

    @Transaction
    suspend fun replaceNavidromeCatalog(
        account: NavidromeAccountEntity,
        tracks: List<NavidromeTrackEntity>,
    ) {
        val existingFavoritesById = getFavoriteNavidromeEntries().associateBy { it.documentUri }
        var nextFavoriteOrder = maxOf(getMaxLocalFavoriteOrder(), getMaxNavidromeFavoriteOrder()) + 1
        upsertNavidromeAccount(account)
        clearNavidromeTracks()
        if (tracks.isNotEmpty()) {
            val merged = tracks.map { track ->
                if (track.isFavorite) {
                    val existingOrder = existingFavoritesById[track.id]?.favoriteOrder
                    track.copy(
                        isFavorite = true,
                        favoriteOrder = existingOrder ?: nextFavoriteOrder++,
                    )
                } else {
                    track.copy(isFavorite = false, favoriteOrder = 0)
                }
            }
            insertNavidromeTracks(merged)
        }
    }

    @Transaction
    suspend fun clearNavidromeData() {
        deleteNavidromeAccount()
        clearNavidromeTracks()
    }
}
