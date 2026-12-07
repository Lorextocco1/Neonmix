package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.MusicRepository
import com.example.data.local.FolderEntity
import com.example.data.local.GoogleAccountEntity
import com.example.data.local.NavidromeAccountEntity
import com.example.data.local.NavidromeTrackEntity
import com.example.data.local.NeonMixDatabase
import com.example.data.local.SongEntity
import com.example.data.remote.ArtistSyncTarget
import com.example.data.scanner.FolderScanner
import com.example.data.scanner.ScanProgress
import com.example.logging.NeonWeatherLog
import com.example.network.ConnectivityState
import com.example.network.NetworkConnectivityTracker
import com.example.network.NetworkDiagnosticReport
import com.example.player.NeonPlayerController
import com.example.player.PlaybackProgress
import com.example.player.PlaybackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

enum class MainTab {
    LIBRARY,
    FAVORITES,
    ARTISTS,
    NAVIDROME,
    ACCOUNTS,
}

enum class NavidromeSubTab {
    LIBRARY,
    FAVORITES,
    RECENT,
}

enum class SortMode {
    ALPHABETICAL,
    LAST_DOWNLOADED,
}

@Immutable
data class ArtistSubPlaylist(
    val playlistId: String,
    val title: String,
    val thumbnailUrl: String?,
    val sourceType: String,
    val songs: List<SongEntity>,
    val totalDurationMs: Long,
)

@Immutable
data class ArtistPlaylist(
    val id: String,
    val artistName: String,
    val songs: List<SongEntity>,
    val totalDurationMs: Long,
    val coverArtworks: List<String>,
    val channelAvatarUrl: String? = null,
    val channelBannerUrl: String? = null,
    val channelTitle: String? = null,
    val subPlaylists: List<ArtistSubPlaylist> = emptyList(),
)

sealed interface ScanStatus {
    data object Idle : ScanStatus
    data class Scanning(val progress: ScanProgress) : ScanStatus
}

sealed interface AccountSyncStatus {
    data object Idle : AccountSyncStatus
    data class Syncing(val message: String) : AccountSyncStatus
}

sealed interface NavidromeAuthStatus {
    data object Idle : NavidromeAuthStatus
    data class Connecting(val message: String) : NavidromeAuthStatus
}

@Immutable
data class NeonMixUiState(
    val folders: List<FolderEntity> = emptyList(),
    val allSongs: List<SongEntity> = emptyList(),
    val librarySongs: List<SongEntity> = emptyList(),
    val favoriteSongs: List<SongEntity> = emptyList(),
    val artistPlaylists: List<ArtistPlaylist> = emptyList(),
    val selectedArtist: ArtistPlaylist? = null,
    val selectedSubPlaylist: ArtistSubPlaylist? = null,
    val activeTab: MainTab = MainTab.LIBRARY,
    val sortMode: SortMode = SortMode.ALPHABETICAL,
    val searchQuery: String = "",
    val scanStatus: ScanStatus = ScanStatus.Idle,
    val syncSummary: GoogleAccountEntity? = null,
    val accountSyncStatus: AccountSyncStatus = AccountSyncStatus.Idle,
    val navidromeAccount: NavidromeAccountEntity? = null,
    val navidromeSubTab: NavidromeSubTab = NavidromeSubTab.LIBRARY,
    val navidromeAllSongs: List<SongEntity> = emptyList(),
    val navidromeFavoriteSongs: List<SongEntity> = emptyList(),
    val navidromeRecentSongs: List<SongEntity> = emptyList(),
    val navidromeSongs: List<SongEntity> = emptyList(),
    val navidromeSearchQuery: String = "",
    val navidromeAuthStatus: NavidromeAuthStatus = NavidromeAuthStatus.Idle,
    val connectivity: ConnectivityState = ConnectivityState(),
    val diagnosticReport: NetworkDiagnosticReport? = null,
    val isRunningDiagnostics: Boolean = false,
    val pendingSharedImageUris: List<Uri> = emptyList(),
    val lastBrowserTargetArtistId: String? = null,
    val showStartupConsentsDialog: Boolean = false,
    val isReorderingFavorites: Boolean = false,
    val playback: PlaybackState = PlaybackState(),
    val feedbackMessage: String? = null,
) {
    val isLibraryEmpty: Boolean
        get() = folders.isEmpty() && allSongs.isEmpty()

    val isNavidromeConnected: Boolean
        get() = navidromeAccount != null
}

private data class ViewFilterState(
    val activeTab: MainTab = MainTab.LIBRARY,
    val sortMode: SortMode = SortMode.ALPHABETICAL,
    val navidromeSubTab: NavidromeSubTab = NavidromeSubTab.LIBRARY,
    val selectedArtistId: String? = null,
    val selectedSubPlaylistId: String? = null,
    val searchQuery: String = "",
    val navidromeSearchQuery: String = "",
    val scanStatus: ScanStatus = ScanStatus.Idle,
    val accountSyncStatus: AccountSyncStatus = AccountSyncStatus.Idle,
    val navidromeAuthStatus: NavidromeAuthStatus = NavidromeAuthStatus.Idle,
    val diagnosticReport: NetworkDiagnosticReport? = null,
    val isRunningDiagnostics: Boolean = false,
    val pendingSharedImageUris: List<Uri> = emptyList(),
    val lastBrowserTargetArtistId: String? = null,
    val showStartupConsentsDialog: Boolean = false,
    val isReorderingFavorites: Boolean = false,
    val orderedFavoriteUris: List<String>? = null,
    val feedbackMessage: String? = null,
)

private data class CatalogComputed(
    val folders: List<FolderEntity> = emptyList(),
    val allSongs: List<SongEntity> = emptyList(),
    val librarySongs: List<SongEntity> = emptyList(),
    val favoriteSongs: List<SongEntity> = emptyList(),
    val artistPlaylists: List<ArtistPlaylist> = emptyList(),
    val syncSummary: GoogleAccountEntity? = null,
    val navidromeAccount: NavidromeAccountEntity? = null,
    val navidromeAllSongs: List<SongEntity> = emptyList(),
    val navidromeFavoriteSongs: List<SongEntity> = emptyList(),
    val navidromeRecentSongs: List<SongEntity> = emptyList(),
    val navidromeSongs: List<SongEntity> = emptyList(),
)

class NeonMixViewModel(application: Application) : AndroidViewModel(application) {

    private val database = NeonMixDatabase.getInstance(application)
    private val connectivityTracker = NetworkConnectivityTracker(application)
    private val repository = MusicRepository(
        context = application,
        dao = database.neonMixDao(),
        scanner = FolderScanner(application),
        connectivityTracker = connectivityTracker,
    )
    private val playerController = (application as com.example.NeonMixApplication).playerController

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val filterState = MutableStateFlow(ViewFilterState())
    private val favoriteOrderMutex = Mutex()
    private var pendingOnlineSync: Boolean = false
    private var lastQuietSyncElapsedMs: Long = 0L
    private var lastNavidromeSyncElapsedMs: Long = 0L

    val playbackProgress: StateFlow<PlaybackProgress> = playerController.progress

    private val newPipeMetadataFlow = combine(
        repository.syncSummary,
        repository.artistChannels,
        repository.artistSubPlaylists,
        repository.artistSubPlaylistSongs,
    ) { summary, channels, subPlaylists, subSongs ->
        Quad(summary, channels, subPlaylists, subSongs)
    }

    private val navidromeSourceFlow = combine(
        repository.navidromeAccount,
        repository.navidromeTracks,
    ) { account, tracks ->
        account to tracks
    }

    private val catalogFlow = combine(
        repository.folders,
        repository.songs,
        filterState,
        newPipeMetadataFlow,
        navidromeSourceFlow,
    ) { folders, songs, filters, npMeta, navidromePair ->
        val (syncSummary, channels, subPlaylists, subSongs) = npMeta
        val (navidromeAccount, navidromeTracks) = navidromePair
        val query = filters.searchQuery.trim()
        val naviQuery = filters.navidromeSearchQuery.trim()

        val sortedLibrarySongs = when (filters.sortMode) {
            SortMode.ALPHABETICAL -> songs.sortedBy { it.title.lowercase() }
            SortMode.LAST_DOWNLOADED -> songs.sortedWith(
                compareByDescending<SongEntity> { it.fileModifiedAt }
                    .thenByDescending { it.addedAt }
                    .thenBy { it.title.lowercase() },
            )
        }.let { sorted ->
            if (query.isEmpty()) {
                sorted
            } else {
                sorted.filter { song ->
                    song.title.contains(query, ignoreCase = true) ||
                        song.artist.contains(query, ignoreCase = true) ||
                        song.album.contains(query, ignoreCase = true)
                }
            }
        }

        val songByUri = songs.associateBy { it.documentUri }
        val channelByArtistKey = channels.associateBy { it.artistKey }
        val subSongsByPlaylistId = subSongs.groupBy { it.playlistId }
        val subPlaylistsByArtistKey = subPlaylists.groupBy { it.artistKey }
        val localIconIndex = repository.buildLocalIconIndex()

        val unknownArtist = application.getString(R.string.unknown_artist)
        val playlists = songs
            .groupBy { it.artist.trim().ifEmpty { unknownArtist }.lowercase() }
            .map { (key, artistSongs) ->
                val displayArtist = artistSongs
                    .groupingBy { it.artist.trim().ifEmpty { unknownArtist } }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key
                    ?: artistSongs.first().artist
                val sortedArtistSongs = artistSongs.sortedBy { it.title.lowercase() }
                val artworks = sortedArtistSongs
                    .mapNotNull { it.artworkPath }
                    .distinct()
                    .take(4)

                val npChannel = channelByArtistKey[key]
                val matchedLocalIcon = repository.findMatchingLocalIcon(
                    artistName = displayArtist,
                    artistKey = key,
                    index = localIconIndex,
                )
                val storedAvatar = npChannel?.avatarUrl?.takeIf { ref ->
                    ref.startsWith("https://", ignoreCase = true) || File(ref).exists()
                }
                val resolvedAvatar = matchedLocalIcon ?: storedAvatar

                val npSubs = subPlaylistsByArtistKey[key].orEmpty().mapNotNull { sub ->
                    val matchedSongs = subSongsByPlaylistId[sub.playlistId]
                        .orEmpty()
                        .mapNotNull { ref -> songByUri[ref.songDocumentUri] }
                    if (matchedSongs.isEmpty()) {
                        null
                    } else {
                        ArtistSubPlaylist(
                            playlistId = sub.playlistId,
                            title = sub.title,
                            thumbnailUrl = sub.thumbnailUrl,
                            sourceType = sub.sourceType,
                            songs = matchedSongs,
                            totalDurationMs = matchedSongs.sumOf { it.durationMs.coerceAtLeast(0L) },
                        )
                    }
                }

                ArtistPlaylist(
                    id = key,
                    artistName = displayArtist,
                    songs = sortedArtistSongs,
                    totalDurationMs = sortedArtistSongs.sumOf { it.durationMs.coerceAtLeast(0L) },
                    coverArtworks = artworks,
                    channelAvatarUrl = resolvedAvatar,
                    channelBannerUrl = npChannel?.bannerUrl,
                    channelTitle = npChannel?.channelTitle,
                    subPlaylists = npSubs,
                )
            }
            .sortedWith(
                compareByDescending<ArtistPlaylist> { it.songs.size }
                    .thenBy { it.artistName.lowercase() },
            )

        val navidromeMappedSongs = navidromeTracks.map { it.toSongEntity() }
        val navidromeFavoriteSongs = navidromeMappedSongs
            .filter { it.isFavorite }
            .sortedWith(
                compareBy<SongEntity> { it.favoriteOrder }
                    .thenBy { it.title.lowercase() },
            )
        val navidromeRecentSongs = navidromeTracks
            .sortedWith(
                compareBy<com.example.data.local.NavidromeTrackEntity> { it.recentOrder }
                    .thenByDescending { it.createdAt }
                    .thenBy { it.title.lowercase() },
            )
            .map { it.toSongEntity() }

        val activeNavidromeSource = when (filters.navidromeSubTab) {
            NavidromeSubTab.LIBRARY -> navidromeMappedSongs
            NavidromeSubTab.FAVORITES -> navidromeFavoriteSongs
            NavidromeSubTab.RECENT -> navidromeRecentSongs
        }

        val filteredNavidromeSongs = if (naviQuery.isEmpty()) {
            activeNavidromeSource
        } else {
            activeNavidromeSource.filter { song ->
                song.title.contains(naviQuery, ignoreCase = true) ||
                    song.artist.contains(naviQuery, ignoreCase = true) ||
                    song.album.contains(naviQuery, ignoreCase = true)
            }
        }

        val baseFavorites = (songs + navidromeMappedSongs)
            .filter { it.isFavorite }
            .sortedWith(
                compareBy<SongEntity> { it.favoriteOrder }
                    .thenBy { it.title.lowercase() },
            )
        val overrideOrder = filters.orderedFavoriteUris
        val favoriteSongs = if (overrideOrder != null) {
            val rankMap = overrideOrder.withIndex().associate { (idx, uri) -> uri to idx }
            baseFavorites.sortedBy { rankMap[it.documentUri] ?: Int.MAX_VALUE }
        } else {
            baseFavorites
        }

        CatalogComputed(
            folders = folders,
            allSongs = songs,
            librarySongs = sortedLibrarySongs,
            favoriteSongs = favoriteSongs,
            artistPlaylists = playlists,
            syncSummary = syncSummary,
            navidromeAccount = navidromeAccount,
            navidromeAllSongs = navidromeMappedSongs,
            navidromeFavoriteSongs = navidromeFavoriteSongs,
            navidromeRecentSongs = navidromeRecentSongs,
            navidromeSongs = filteredNavidromeSongs,
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<NeonMixUiState> = combine(
        catalogFlow,
        filterState,
        playerController.state,
        connectivityTracker.state,
    ) { catalog, filters, playback, connectivity ->
        val selectedArtist = filters.selectedArtistId?.let { id ->
            catalog.artistPlaylists.firstOrNull { it.id == id }
        }
        val selectedSubPlaylist = if (selectedArtist != null && filters.selectedSubPlaylistId != null) {
            selectedArtist.subPlaylists.firstOrNull { it.playlistId == filters.selectedSubPlaylistId }
        } else {
            null
        }
        val effectiveTab = if (filters.activeTab == MainTab.NAVIDROME && catalog.navidromeAccount == null) {
            MainTab.ACCOUNTS
        } else {
            filters.activeTab
        }

        NeonMixUiState(
            folders = catalog.folders,
            allSongs = catalog.allSongs,
            librarySongs = catalog.librarySongs,
            favoriteSongs = catalog.favoriteSongs,
            artistPlaylists = catalog.artistPlaylists,
            selectedArtist = selectedArtist,
            selectedSubPlaylist = selectedSubPlaylist,
            activeTab = effectiveTab,
            sortMode = filters.sortMode,
            searchQuery = filters.searchQuery,
            scanStatus = filters.scanStatus,
            syncSummary = catalog.syncSummary,
            accountSyncStatus = filters.accountSyncStatus,
            navidromeAccount = catalog.navidromeAccount,
            navidromeSubTab = filters.navidromeSubTab,
            navidromeAllSongs = catalog.navidromeAllSongs,
            navidromeFavoriteSongs = catalog.navidromeFavoriteSongs,
            navidromeRecentSongs = catalog.navidromeRecentSongs,
            navidromeSongs = catalog.navidromeSongs,
            navidromeSearchQuery = filters.navidromeSearchQuery,
            navidromeAuthStatus = filters.navidromeAuthStatus,
            connectivity = connectivity,
            diagnosticReport = filters.diagnosticReport,
            isRunningDiagnostics = filters.isRunningDiagnostics,
            pendingSharedImageUris = filters.pendingSharedImageUris,
            lastBrowserTargetArtistId = filters.lastBrowserTargetArtistId,
            showStartupConsentsDialog = filters.showStartupConsentsDialog,
            isReorderingFavorites = filters.isReorderingFavorites,
            playback = playback,
            feedbackMessage = filters.feedbackMessage ?: playback.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = NeonMixUiState(connectivity = connectivityTracker.refreshNow()),
    )

    init {
        connectivityTracker.start()
        val initialConnectivity = connectivityTracker.refreshNow()
        val seenStartupConsents = prefs.getBoolean(KEY_STARTUP_CONSENTS_SEEN, false)

        viewModelScope.launch {
            val hasFolders = repository.folders.first().isNotEmpty()
            if (!seenStartupConsents || !hasFolders || initialConnectivity.isAppNetworkBlocked) {
                filterState.update { it.copy(showStartupConsentsDialog = true) }
            }
            if (hasFolders) {
                refreshFoldersQuietly(force = true)
            }
            if (repository.navidromeAccount.first() != null) {
                refreshNavidromeQuietly(force = true)
            }
        }

        viewModelScope.launch {
            combine(
                repository.songs,
                repository.navidromeTracks,
            ) { localSongs, navidromeTracks ->
                localSongs + navidromeTracks.map { it.toSongEntity() }
            }
                .flowOn(Dispatchers.Default)
                .collect { combinedSongs ->
                    playerController.syncWithAvailableSongs(combinedSongs)
                }
        }
    }

    fun refreshNavidromeQuietly(force: Boolean = false) {
        if (filterState.value.navidromeAuthStatus is NavidromeAuthStatus.Connecting) return
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!force && nowElapsed - lastNavidromeSyncElapsedMs < 10_000L) return
        lastNavidromeSyncElapsedMs = nowElapsed
        viewModelScope.launch {
            if (repository.navidromeAccount.first() != null) {
                runCatching { repository.syncNavidrome() }
            }
        }
    }

    fun refreshFoldersQuietly(force: Boolean = false) {
        if (filterState.value.scanStatus is ScanStatus.Scanning) return
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!force && nowElapsed - lastQuietSyncElapsedMs < 4_000L) return
        lastQuietSyncElapsedMs = nowElapsed
        viewModelScope.launch {
            runCatching { repository.syncPersistedFolders() }
        }
    }

    fun onFolderPicked(treeUri: Uri) {
        if (filterState.value.scanStatus is ScanStatus.Scanning) return
        NeonWeatherLog.log("INPUT", "FOLDER_PICKED", "uri=$treeUri")
        viewModelScope.launch {
            filterState.update {
                it.copy(
                    scanStatus = ScanStatus.Scanning(ScanProgress()),
                    feedbackMessage = null,
                )
            }
            runCatching {
                repository.catalogFolder(treeUri) { progress ->
                    filterState.update { state ->
                        state.copy(scanStatus = ScanStatus.Scanning(progress))
                    }
                }
            }.onSuccess { result ->
                if (result.songs.isEmpty()) {
                    repository.removeFolder(result.folder.treeUri)
                    NeonWeatherLog.log("SCAN", "EMPTY_FOLDER", "uri=${result.folder.treeUri}")
                    filterState.update {
                        it.copy(
                            scanStatus = ScanStatus.Idle,
                            feedbackMessage = getApplication<Application>().getString(R.string.no_audio_found),
                        )
                    }
                } else {
                    filterState.update {
                        it.copy(
                            scanStatus = ScanStatus.Idle,
                            feedbackMessage = "${result.songs.size} brani catalogati da \"${result.folder.displayName}\"",
                        )
                    }
                }
            }.onFailure { error ->
                NeonWeatherLog.log("ERROR", "FOLDER_SCAN_FAIL", "uri=$treeUri", error = error)
                filterState.update {
                    it.copy(
                        scanStatus = ScanStatus.Idle,
                        feedbackMessage = error.localizedMessage ?: "Errore durante la scansione della cartella",
                    )
                }
            }
        }
    }

    fun refreshConnectivity() {
        NeonWeatherLog.log("INPUT", "REFRESH_CONNECTIVITY")
        val state = connectivityTracker.refreshNow()
        if (state.isOnline && pendingOnlineSync) {
            syncPlaylistsWithNewPipe()
        }
    }

    fun syncPlaylistsWithNewPipe() {
        val app = getApplication<Application>()
        NeonWeatherLog.log("INPUT", "SYNC_NEWPIPE_TRIGGERED")
        val currentConnectivity = connectivityTracker.refreshNow()
        if (!currentConnectivity.isOnline && !currentConnectivity.isConnecting) {
            pendingOnlineSync = true
            NeonWeatherLog.log("NET", "SYNC_BLOCKED_OFFLINE", "state=$currentConnectivity", flushPublicNow = true)
            filterState.update {
                it.copy(
                    accountSyncStatus = AccountSyncStatus.Idle,
                    feedbackMessage = app.getString(R.string.network_requires_online_action),
                )
            }
            return
        }

        if (filterState.value.accountSyncStatus is AccountSyncStatus.Syncing) return
        viewModelScope.launch {
            val allSongs = repository.songs.first()
            if (allSongs.isEmpty()) {
                filterState.update {
                    it.copy(
                        accountSyncStatus = AccountSyncStatus.Idle,
                        feedbackMessage = app.getString(R.string.newpipe_sync_empty_library),
                    )
                }
                return@launch
            }

            filterState.update {
                it.copy(
                    accountSyncStatus = AccountSyncStatus.Syncing(
                        app.getString(R.string.google_syncing),
                    ),
                    feedbackMessage = null,
                )
            }
            val unknownArtist = app.getString(R.string.unknown_artist)
            val currentArtistTargets = uiState.value.artistPlaylists
                .filter { it.id != unknownArtist.lowercase() && it.songs.isNotEmpty() }
                .map { playlist ->
                    ArtistSyncTarget(
                        artistKey = playlist.id,
                        displayName = playlist.artistName,
                        songs = playlist.songs,
                    )
                }
                .ifEmpty {
                    MusicRepository.buildArtistSyncTargets(
                        songs = allSongs,
                        unknownArtistLabel = unknownArtist,
                    )
                }

            runCatching {
                repository.syncWithNewPipe(artistTargets = currentArtistTargets) { status ->
                    filterState.update {
                        it.copy(accountSyncStatus = AccountSyncStatus.Syncing(status))
                    }
                }
            }.onSuccess { payload ->
                pendingOnlineSync = false
                filterState.update {
                    it.copy(
                        accountSyncStatus = AccountSyncStatus.Idle,
                        feedbackMessage = app.getString(
                            R.string.newpipe_sync_summary_icons,
                            payload.channels.size,
                            payload.downloadedIconsCount,
                            payload.subPlaylists.size,
                        ),
                    )
                }
            }.onFailure { error ->
                pendingOnlineSync = true
                filterState.update {
                    it.copy(
                        accountSyncStatus = AccountSyncStatus.Idle,
                        feedbackMessage = error.localizedMessage
                            ?: "Errore durante la sincronizzazione con NewPipe Extractor",
                    )
                }
                runNetworkDiagnostics()
            }
        }
    }

    fun runNetworkDiagnostics() {
        if (filterState.value.isRunningDiagnostics) return
        NeonWeatherLog.log("INPUT", "RUN_DIAGNOSTICS")
        viewModelScope.launch {
            filterState.update { it.copy(isRunningDiagnostics = true) }
            val report = runCatching { repository.runNetworkDiagnostics() }.getOrNull()
            filterState.update {
                it.copy(
                    isRunningDiagnostics = false,
                    diagnosticReport = report,
                )
            }
        }
    }

    fun clearSyncedMetadata() {
        NeonWeatherLog.log("INPUT", "CLEAR_METADATA")
        pendingOnlineSync = false
        viewModelScope.launch {
            repository.clearExtractedMetadata()
            filterState.update {
                it.copy(
                    selectedSubPlaylistId = null,
                    feedbackMessage = getApplication<Application>().getString(R.string.newpipe_metadata_cleared),
                )
            }
        }
    }

    fun onBrowserIconCaptured(
        artist: ArtistPlaylist,
        channelTitle: String,
        dataUriOrUrl: String,
        showSnackbar: Boolean = true,
    ) {
        viewModelScope.launch {
            val saved = repository.saveBrowserCapturedIcon(
                artistKey = artist.id,
                artistDisplayName = artist.artistName,
                channelTitle = channelTitle,
                dataUriOrUrl = dataUriOrUrl,
            )
            if (showSnackbar) {
                val app = getApplication<Application>()
                filterState.update {
                    it.copy(
                        feedbackMessage = if (saved != null) {
                            app.getString(R.string.browser_icon_saved_msg, artist.artistName)
                        } else {
                            app.getString(R.string.browser_icon_save_failed)
                        },
                    )
                }
            }
        }
    }

    fun onDetectAllFinished(savedCount: Int, skippedCount: Int) {
        NeonWeatherLog.log(
            "BROWSER",
            "DETECT_ALL_DONE",
            "saved=$savedCount skipped=$skippedCount",
            flushPublicNow = true,
        )
        val app = getApplication<Application>()
        filterState.update {
            it.copy(
                feedbackMessage = app.getString(
                    R.string.browser_detect_all_summary,
                    savedCount,
                    skippedCount,
                ),
            )
        }
    }

    fun onImportIconUris(
        uris: List<Uri>,
        targetArtist: ArtistPlaylist?,
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val app = getApplication<Application>()
            val unknownArtist = app.getString(R.string.unknown_artist)
            val targets = uiState.value.artistPlaylists
                .filter { it.id != unknownArtist.lowercase() && it.songs.isNotEmpty() }
                .map { ArtistSyncTarget(it.id, it.artistName, it.songs) }
                .ifEmpty {
                    MusicRepository.buildArtistSyncTargets(repository.songs.first(), unknownArtist)
                }
            val imported = repository.importIconUris(
                uris = uris,
                targetArtistKey = targetArtist?.id,
                targetArtistName = targetArtist?.artistName,
                availableTargets = targets,
            )
            filterState.update {
                it.copy(
                    feedbackMessage = if (imported > 0) {
                        app.getString(R.string.browser_icons_imported_count, imported)
                    } else {
                        app.getString(R.string.browser_icon_save_failed)
                    },
                )
            }
        }
    }

    fun onSharedImagesReceived(uris: List<Uri>) {
        if (uris.isEmpty()) return
        NeonWeatherLog.log("INPUT", "SHARED_IMAGES_RECEIVED", "count=${uris.size}")
        filterState.update {
            it.copy(pendingSharedImageUris = uris)
        }
    }

    fun assignPendingSharedImages(targetArtist: ArtistPlaylist?) {
        val uris = filterState.value.pendingSharedImageUris
        filterState.update { it.copy(pendingSharedImageUris = emptyList()) }
        if (uris.isNotEmpty()) {
            onImportIconUris(uris, targetArtist)
        }
    }

    fun dismissPendingSharedImages() {
        filterState.update { it.copy(pendingSharedImageUris = emptyList()) }
    }

    fun markExternalBrowserTarget(artist: ArtistPlaylist) {
        filterState.update { it.copy(lastBrowserTargetArtistId = artist.id) }
    }

    fun selectTab(tab: MainTab) {
        NeonWeatherLog.log("NAV", "SELECT_TAB", "tab=$tab")
        filterState.update { current ->
            if (tab != MainTab.FAVORITES) {
                current.copy(
                    activeTab = tab,
                    isReorderingFavorites = false,
                    orderedFavoriteUris = null,
                )
            } else {
                current.copy(activeTab = tab)
            }
        }
        if (tab == MainTab.NAVIDROME) {
            refreshNavidromeQuietly(force = false)
        }
    }

    fun toggleSortMode() {
        var switchedToRecent = false
        filterState.update { current ->
            val next = when (current.sortMode) {
                SortMode.ALPHABETICAL -> {
                    switchedToRecent = true
                    SortMode.LAST_DOWNLOADED
                }
                SortMode.LAST_DOWNLOADED -> SortMode.ALPHABETICAL
            }
            NeonWeatherLog.log("INPUT", "SORT_TOGGLE", "mode=$next")
            current.copy(sortMode = next)
        }
        if (switchedToRecent) {
            refreshFoldersQuietly(force = true)
        }
    }

    fun selectArtistPlaylist(artistId: String?) {
        NeonWeatherLog.log("NAV", "SELECT_ARTIST", "artistId=${artistId ?: "ROOT"}")
        filterState.update {
            it.copy(
                selectedArtistId = artistId,
                selectedSubPlaylistId = null,
            )
        }
    }

    fun selectSubPlaylist(playlistId: String?) {
        NeonWeatherLog.log("NAV", "SELECT_SUBPLAYLIST", "playlistId=${playlistId ?: "NONE"}")
        filterState.update { it.copy(selectedSubPlaylistId = playlistId) }
    }

    fun updateSearchQuery(query: String) {
        filterState.update { it.copy(searchQuery = query) }
    }

    fun updateNavidromeSearchQuery(query: String) {
        filterState.update { it.copy(navidromeSearchQuery = query) }
    }

    fun selectNavidromeSubTab(subTab: NavidromeSubTab) {
        NeonWeatherLog.log("NAV", "SELECT_NAVIDROME_SUBTAB", "subTab=$subTab")
        filterState.update { it.copy(navidromeSubTab = subTab) }
        if (subTab == NavidromeSubTab.FAVORITES || subTab == NavidromeSubTab.RECENT) {
            refreshNavidromeQuietly(force = false)
        }
    }

    fun loginToNavidrome(
        serverUrl: String,
        username: String,
        password: String,
    ) {
        if (filterState.value.navidromeAuthStatus is NavidromeAuthStatus.Connecting) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            filterState.update {
                it.copy(
                    navidromeAuthStatus = NavidromeAuthStatus.Connecting(
                        app.getString(R.string.navidrome_connecting_msg),
                    ),
                    feedbackMessage = null,
                )
            }
            runCatching {
                repository.loginNavidrome(
                    serverUrl = serverUrl,
                    username = username,
                    password = password,
                )
            }.onSuccess { result ->
                filterState.update {
                    it.copy(
                        navidromeAuthStatus = NavidromeAuthStatus.Idle,
                        activeTab = MainTab.NAVIDROME,
                        navidromeSubTab = NavidromeSubTab.LIBRARY,
                        navidromeSearchQuery = "",
                        feedbackMessage = app.getString(
                            R.string.navidrome_connected_feedback,
                            result.tracks.size,
                        ),
                    )
                }
            }.onFailure { error ->
                NeonWeatherLog.log("NAVIDROME", "LOGIN_FAIL", "url=$serverUrl", error = error, flushPublicNow = true)
                filterState.update {
                    it.copy(
                        navidromeAuthStatus = NavidromeAuthStatus.Idle,
                        feedbackMessage = error.localizedMessage
                            ?: app.getString(R.string.navidrome_login_failed),
                    )
                }
            }
        }
    }

    fun syncNavidromeCatalog() {
        if (filterState.value.navidromeAuthStatus is NavidromeAuthStatus.Connecting) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            filterState.update {
                it.copy(
                    navidromeAuthStatus = NavidromeAuthStatus.Connecting(
                        app.getString(R.string.navidrome_syncing_msg),
                    ),
                    feedbackMessage = null,
                )
            }
            runCatching {
                repository.syncNavidrome()
            }.onSuccess { result ->
                filterState.update {
                    it.copy(
                        navidromeAuthStatus = NavidromeAuthStatus.Idle,
                        feedbackMessage = app.getString(
                            R.string.navidrome_synced_feedback,
                            result.tracks.size,
                        ),
                    )
                }
            }.onFailure { error ->
                NeonWeatherLog.log("NAVIDROME", "SYNC_FAIL", "error=${error.message}", error = error, flushPublicNow = true)
                filterState.update {
                    it.copy(
                        navidromeAuthStatus = NavidromeAuthStatus.Idle,
                        feedbackMessage = error.localizedMessage
                            ?: app.getString(R.string.navidrome_sync_failed),
                    )
                }
            }
        }
    }

    fun logoutFromNavidrome() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            repository.logoutNavidrome()
            filterState.update { current ->
                current.copy(
                    activeTab = if (current.activeTab == MainTab.NAVIDROME) {
                        MainTab.ACCOUNTS
                    } else {
                        current.activeTab
                    },
                    navidromeSubTab = NavidromeSubTab.LIBRARY,
                    navidromeSearchQuery = "",
                    navidromeAuthStatus = NavidromeAuthStatus.Idle,
                    feedbackMessage = app.getString(R.string.navidrome_disconnected_feedback),
                )
            }
        }
    }

    fun clearFeedback() {
        filterState.update { it.copy(feedbackMessage = null) }
        playerController.clearError()
    }

    fun toggleFavorite(song: SongEntity) {
        val nextFavorite = !song.isFavorite
        val isNavidrome = song.folderTreeUri == NavidromeTrackEntity.NAVIDROME_SOURCE_URI
        NeonWeatherLog.log(
            "INPUT",
            "TOGGLE_FAVORITE",
            "title=\"${song.title}\" favorite=$nextFavorite navidrome=$isNavidrome",
        )
        if (!nextFavorite) {
            filterState.update { current ->
                current.copy(
                    orderedFavoriteUris = current.orderedFavoriteUris?.filterNot { it == song.documentUri },
                )
            }
        }
        viewModelScope.launch {
            favoriteOrderMutex.withLock {
                repository.setSongFavorite(song.documentUri, nextFavorite, isNavidrome = isNavidrome)
            }
        }
    }

    fun toggleFavoritesReorderMode() {
        val currentFavorites = uiState.value.favoriteSongs.map { it.documentUri }
        var turningOn = false
        filterState.update { current ->
            val next = !current.isReorderingFavorites && currentFavorites.isNotEmpty()
            turningOn = next
            current.copy(
                isReorderingFavorites = next,
                orderedFavoriteUris = if (next) currentFavorites else null,
            )
        }
        NeonWeatherLog.log("INPUT", "FAVORITES_REORDER_MODE", "active=$turningOn")
        if (turningOn && currentFavorites.isNotEmpty()) {
            viewModelScope.launch {
                favoriteOrderMutex.withLock {
                    repository.saveFavoriteOrder(currentFavorites)
                }
            }
        }
    }

    fun moveFavoriteSong(fromIndex: Int, toIndex: Int) {
        var updatedOrder: List<String>? = null
        val fallbackList = uiState.value.favoriteSongs.map { it.documentUri }
        filterState.update { current ->
            val working = (current.orderedFavoriteUris ?: fallbackList).toMutableList()
            if (fromIndex !in working.indices || toIndex !in working.indices || fromIndex == toIndex) {
                return@update current
            }
            val moved = working.removeAt(fromIndex)
            working.add(toIndex, moved)
            updatedOrder = working.toList()
            current.copy(orderedFavoriteUris = updatedOrder)
        }
        val orderToSave = updatedOrder ?: return
        viewModelScope.launch {
            favoriteOrderMutex.withLock {
                repository.saveFavoriteOrder(orderToSave)
            }
        }
    }

    fun dismissStartupConsents() {
        NeonWeatherLog.log("INPUT", "STARTUP_CONSENTS_DISMISSED")
        prefs.edit().putBoolean(KEY_STARTUP_CONSENTS_SEEN, true).apply()
        filterState.update { it.copy(showStartupConsentsDialog = false) }
    }

    fun openStartupConsents() {
        NeonWeatherLog.log("INPUT", "STARTUP_CONSENTS_OPENED")
        connectivityTracker.refreshNow()
        filterState.update { it.copy(showStartupConsentsDialog = true) }
    }

    private data class PlaybackQueueContext(
        val type: String,
        val title: String,
        val artworkPath: String?,
    )

    private fun resolveQueueContext(songs: List<SongEntity>): PlaybackQueueContext {
        val state = uiState.value
        val fallbackArt = songs.firstOrNull { !it.artworkPath.isNullOrBlank() }?.artworkPath
        return when (state.activeTab) {
            MainTab.FAVORITES -> PlaybackQueueContext(
                type = "PREFERITI",
                title = "Preferiti",
                artworkPath = fallbackArt,
            )
            MainTab.ARTISTS -> {
                val matchedArtist = state.artistPlaylists.firstOrNull { artist ->
                    artist.songs == songs || artist.subPlaylists.any { it.songs == songs }
                }
                val matchedSub = matchedArtist?.subPlaylists?.firstOrNull { it.songs == songs }
                    ?: state.selectedSubPlaylist?.takeIf { it.songs == songs }
                when {
                    matchedSub != null -> PlaybackQueueContext(
                        type = "PLAYLIST",
                        title = matchedSub.title,
                        artworkPath = matchedSub.thumbnailUrl
                            ?: matchedArtist?.channelAvatarUrl
                            ?: matchedArtist?.coverArtworks?.firstOrNull()
                            ?: fallbackArt,
                    )
                    matchedArtist != null -> PlaybackQueueContext(
                        type = "PLAYLIST",
                        title = matchedArtist.artistName,
                        artworkPath = matchedArtist.channelAvatarUrl
                            ?: matchedArtist.coverArtworks.firstOrNull()
                            ?: fallbackArt,
                    )
                    state.selectedArtist != null -> PlaybackQueueContext(
                        type = "PLAYLIST",
                        title = state.selectedArtist.artistName,
                        artworkPath = state.selectedArtist.channelAvatarUrl
                            ?: state.selectedArtist.coverArtworks.firstOrNull()
                            ?: fallbackArt,
                    )
                    else -> PlaybackQueueContext(
                        type = "PLAYLIST",
                        title = "Artisti",
                        artworkPath = fallbackArt,
                    )
                }
            }
            MainTab.NAVIDROME -> when (state.navidromeSubTab) {
                NavidromeSubTab.LIBRARY -> PlaybackQueueContext(
                    type = "NAVIDROME",
                    title = "Libreria Navidrome",
                    artworkPath = fallbackArt,
                )
                NavidromeSubTab.FAVORITES -> PlaybackQueueContext(
                    type = "NAVIDROME",
                    title = "Favourites",
                    artworkPath = fallbackArt,
                )
                NavidromeSubTab.RECENT -> PlaybackQueueContext(
                    type = "NAVIDROME",
                    title = "Recenti Navidrome",
                    artworkPath = fallbackArt,
                )
            }
            MainTab.LIBRARY -> PlaybackQueueContext(
                type = "LIBRERIA",
                title = if (state.sortMode == SortMode.LAST_DOWNLOADED) {
                    "Recenti"
                } else {
                    "Libreria"
                },
                artworkPath = fallbackArt,
            )
            MainTab.ACCOUNTS -> PlaybackQueueContext(
                type = "LIBRERIA",
                title = "Libreria",
                artworkPath = fallbackArt,
            )
        }
    }

    fun playSong(song: SongEntity) {
        NeonWeatherLog.log("INPUT", "PLAY_SONG", "title=\"${song.title}\" artist=\"${song.artist}\"")
        val queue = uiState.value.librarySongs.ifEmpty { uiState.value.allSongs }
        val title = if (uiState.value.sortMode == SortMode.LAST_DOWNLOADED) {
            "Recenti"
        } else {
            "Libreria"
        }
        playerController.playSong(
            song = song,
            queue = queue,
            queueTitle = title,
            queueType = "LIBRERIA",
            queueArtworkPath = song.artworkPath ?: queue.firstOrNull { !it.artworkPath.isNullOrBlank() }?.artworkPath,
        )
    }

    fun playSongInQueue(song: SongEntity, queue: List<SongEntity>) {
        NeonWeatherLog.log("INPUT", "PLAY_QUEUE_SONG", "title=\"${song.title}\" queueSize=${queue.size}")
        val ctx = resolveQueueContext(queue)
        playerController.playSong(
            song = song,
            queue = queue,
            queueTitle = ctx.title,
            queueType = ctx.type,
            queueArtworkPath = ctx.artworkPath ?: song.artworkPath,
        )
    }

    fun playQueue(songs: List<SongEntity>, shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        NeonWeatherLog.log("INPUT", "PLAY_QUEUE", "size=${songs.size} shuffle=$shuffle")
        if (shuffle != uiState.value.playback.isShuffleEnabled) {
            playerController.toggleShuffle()
        }
        val firstSong = if (shuffle) songs.random() else songs.first()
        val ctx = resolveQueueContext(songs)
        playerController.playSong(
            song = firstSong,
            queue = songs,
            queueTitle = ctx.title,
            queueType = ctx.type,
            queueArtworkPath = ctx.artworkPath ?: firstSong.artworkPath,
        )
    }

    fun togglePlayPause() {
        NeonWeatherLog.log("INPUT", "TOGGLE_PLAY_PAUSE")
        playerController.togglePlayPause()
    }

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)

    fun skipNext() {
        NeonWeatherLog.log("INPUT", "SKIP_NEXT")
        playerController.skipNext()
    }

    fun skipPrevious() {
        NeonWeatherLog.log("INPUT", "SKIP_PREVIOUS")
        playerController.skipPrevious()
    }

    fun toggleShuffle() {
        NeonWeatherLog.log("INPUT", "TOGGLE_SHUFFLE")
        playerController.toggleShuffle()
    }

    fun cycleRepeatMode() {
        NeonWeatherLog.log("INPUT", "CYCLE_REPEAT")
        playerController.cycleRepeatMode()
    }

    override fun onCleared() {
        super.onCleared()
        pendingOnlineSync = false
        connectivityTracker.stop()
    }

    companion object {
        private const val PREFS_NAME = "neonmix_prefs"
        private const val KEY_STARTUP_CONSENTS_SEEN = "startup_consents_seen"
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
