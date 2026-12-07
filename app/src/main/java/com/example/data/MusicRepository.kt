package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.R
import com.example.data.local.ArtistChannelEntity
import com.example.data.local.ArtistSubPlaylistEntity
import com.example.data.local.ArtistSubPlaylistSongEntity
import com.example.data.local.FolderEntity
import com.example.data.local.GoogleAccountEntity
import com.example.data.local.LocalChannelIconStore
import com.example.data.local.NavidromeAccountEntity
import com.example.data.local.NavidromeTrackEntity
import com.example.data.local.NeonMixDao
import com.example.data.local.SongEntity
import com.example.data.remote.ArtistSyncTarget
import com.example.data.remote.NavidromeClient
import com.example.data.remote.NavidromeSyncResult
import com.example.data.remote.NewPipeInterpreter
import com.example.data.remote.NewPipeSyncPayload
import com.example.data.scanner.FolderScanner
import com.example.data.scanner.ScanProgress
import com.example.data.scanner.ScanResult
import com.example.logging.NeonWeatherLog
import com.example.network.ConnectivityState
import com.example.network.NetworkConnectivityTracker
import com.example.network.NetworkDiagnosticReport
import com.example.network.NetworkDiagnostics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

class MusicRepository(
    private val context: Context,
    private val dao: NeonMixDao,
    private val scanner: FolderScanner,
    private val connectivityTracker: NetworkConnectivityTracker,
    private val iconStore: LocalChannelIconStore = LocalChannelIconStore(context),
    private val newPipeInterpreter: NewPipeInterpreter = NewPipeInterpreter(context, iconStore),
    private val navidromeClient: NavidromeClient = NavidromeClient(),
) {
    val folders: Flow<List<FolderEntity>> = dao.getAllFolders()
    val songs: Flow<List<SongEntity>> = dao.getAllSongs()
    val syncSummary: Flow<GoogleAccountEntity?> = dao.getGoogleAccount()
    val artistChannels: Flow<List<ArtistChannelEntity>> = dao.getAllArtistChannels()
    val artistSubPlaylists: Flow<List<ArtistSubPlaylistEntity>> = dao.getAllArtistSubPlaylists()
    val artistSubPlaylistSongs: Flow<List<ArtistSubPlaylistSongEntity>> = dao.getAllArtistSubPlaylistSongs()
    val navidromeAccount: Flow<NavidromeAccountEntity?> = dao.getNavidromeAccount()
    val navidromeTracks: Flow<List<NavidromeTrackEntity>> = dao.getAllNavidromeTracks()
    val connectivity: Flow<ConnectivityState> = connectivityTracker.state

    private val folderScanMutex = Mutex()

    suspend fun catalogFolder(
        treeUri: Uri,
        onProgress: (ScanProgress) -> Unit,
    ): ScanResult = folderScanMutex.withLock {
        NeonWeatherLog.log("SCAN", "START", "uri=$treeUri")
        val result = scanner.scanFolderRecursively(treeUri, onProgress)
        dao.replaceFolderCatalog(result.folder, result.songs)
        NeonWeatherLog.log(
            "SCAN",
            "COMPLETE",
            "folder=\"${result.folder.displayName}\" songs=${result.songs.size}",
            flushPublicNow = true,
        )
        return@withLock result
    }

    suspend fun syncPersistedFolders(): Boolean {
        if (!folderScanMutex.tryLock()) return false
        return try {
            val existingFolders = dao.getAllFolders().first()
            if (existingFolders.isEmpty()) return false

            val existingSongs = dao.getAllSongs().first()
            var anyUpdated = false

            for (folder in existingSongsByFolder(existingFolders, existingSongs)) {
                val (folderEntity, existingForFolder) = folder
                val existingByUri = existingForFolder.associateBy { it.documentUri }
                val synced = scanner.syncFolderIncrementally(
                    treeUri = Uri.parse(folderEntity.treeUri),
                    existingSongsByUri = existingByUri,
                ) ?: continue

                val changed = existingByUri.size != synced.songs.size ||
                    synced.songs.any { fresh ->
                        val old = existingByUri[fresh.documentUri]
                        old == null ||
                            old.fileModifiedAt != fresh.fileModifiedAt ||
                            old.sizeBytes != fresh.sizeBytes
                    }

                if (changed) {
                    dao.replaceFolderCatalog(synced.folder, synced.songs)
                    anyUpdated = true
                    NeonWeatherLog.log(
                        "SCAN",
                        "AUTO_SYNC",
                        "folder=\"${synced.folder.displayName}\" songs=${synced.songs.size}",
                    )
                }
            }
            anyUpdated
        } finally {
            folderScanMutex.unlock()
        }
    }

    private fun existingSongsByFolder(
        folders: List<FolderEntity>,
        songs: List<SongEntity>,
    ): List<Pair<FolderEntity, List<SongEntity>>> {
        val grouped = songs.groupBy { it.folderTreeUri }
        return folders.map { folder -> folder to grouped[folder.treeUri].orEmpty() }
    }

    suspend fun removeFolder(treeUri: String) {
        NeonWeatherLog.log("SCAN", "REMOVE_FOLDER", "uri=$treeUri")
        dao.removeFolderAndSongs(treeUri)
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    suspend fun setSongFavorite(
        documentUri: String,
        isFavorite: Boolean,
        isNavidrome: Boolean = false,
    ) {
        if (isNavidrome) {
            dao.toggleNavidromeFavoriteWithOrder(documentUri, isFavorite)
            val account = dao.getNavidromeAccount().first()
            val track = dao.getNavidromeTrackByStreamUrl(documentUri)
            if (account != null && track != null) {
                navidromeClient.setSongStarred(
                    account = account,
                    trackId = track.id,
                    starred = isFavorite,
                )
            }
        } else {
            dao.toggleFavoriteWithOrder(documentUri, isFavorite)
        }
    }

    suspend fun saveFavoriteOrder(orderedUris: List<String>) {
        dao.saveFavoriteOrder(orderedUris)
    }

    suspend fun loginNavidrome(
        serverUrl: String,
        username: String,
        password: String,
    ): NavidromeSyncResult {
        val unknownArtist = context.getString(R.string.unknown_artist)
        val unknownAlbum = context.getString(R.string.unknown_album)
        val result = navidromeClient.loginAndFetchSongs(
            rawServerUrl = serverUrl,
            username = username,
            password = password,
            unknownArtistLabel = unknownArtist,
            unknownAlbumLabel = unknownAlbum,
        )
        dao.replaceNavidromeCatalog(result.account, result.tracks)
        return result
    }

    suspend fun syncNavidrome(): NavidromeSyncResult {
        val currentAccount = dao.getNavidromeAccount().first()
            ?: throw IOException("Nessun account Navidrome connesso")
        val unknownArtist = context.getString(R.string.unknown_artist)
        val unknownAlbum = context.getString(R.string.unknown_album)
        val result = navidromeClient.syncWithAccount(
            account = currentAccount,
            unknownArtistLabel = unknownArtist,
            unknownAlbumLabel = unknownAlbum,
        )
        dao.replaceNavidromeCatalog(result.account, result.tracks)
        return result
    }

    suspend fun logoutNavidrome() {
        NeonWeatherLog.log("NAVIDROME", "LOGOUT", "Disconnessione account Navidrome", flushPublicNow = true)
        dao.clearNavidromeData()
    }

    suspend fun syncWithNewPipe(
        artistTargets: List<ArtistSyncTarget> = emptyList(),
        onStatus: (String) -> Unit,
    ): NewPipeSyncPayload {
        ensureValidatedOnlineConnection(onStatus)

        val unknownArtist = context.getString(R.string.unknown_artist)
        val resolvedTargets = artistTargets.ifEmpty {
            buildArtistSyncTargets(
                songs = dao.getAllSongs().first(),
                unknownArtistLabel = unknownArtist,
            )
        }

        val payload = newPipeInterpreter.extractAndSync(
            artistTargets = resolvedTargets,
            unknownArtistLabel = unknownArtist,
            onStatus = onStatus,
        )
        dao.replaceYouTubeMetadata(
            account = payload.account,
            channels = payload.channels,
            subPlaylists = payload.subPlaylists,
            subPlaylistSongs = payload.subPlaylistSongs,
        )
        return payload
    }

    fun buildLocalIconIndex(): Map<String, String> = iconStore.buildIconIndex()

    fun findMatchingLocalIcon(
        artistName: String,
        artistKey: String,
        index: Map<String, String>,
    ): String? = iconStore.findMatchingIconPath(artistName, artistKey, index)

    suspend fun saveBrowserCapturedIcon(
        artistKey: String,
        artistDisplayName: String,
        channelTitle: String,
        dataUriOrUrl: String?,
    ): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val raw = dataUriOrUrl?.trim()?.takeIf { it.isNotBlank() } ?: return@withContext null
        val exactArtistName = artistDisplayName.ifBlank { channelTitle }
        var savedPath: String? = null

        if (raw.startsWith("data:image/", ignoreCase = true)) {
            val commaIdx = raw.indexOf(',')
            if (commaIdx > 0) {
                val meta = raw.substring(5, commaIdx)
                val mime = meta.substringBefore(';')
                val payload = raw.substring(commaIdx + 1)
                val bytes = runCatching {
                    android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
                }.getOrNull()
                if (bytes != null && bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024) {
                    savedPath = iconStore.saveChannelIcon(
                        channelName = exactArtistName,
                        artistDisplayName = exactArtistName,
                        bytes = bytes,
                        mimeType = mime,
                        exportToPublicFolder = true,
                    ).absolutePath
                }
            }
        } else if (raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)) {
            val downloaded = runCatching {
                val req = okhttp3.Request.Builder()
                    .url(raw)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                    )
                    .get()
                    .build()
                com.example.network.ResilientNetworkClient.sharedOkHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val mime = resp.header("Content-Type")
                    val bytes = resp.body?.bytes() ?: return@use null
                    if (bytes.isEmpty() || bytes.size > 8 * 1024 * 1024) return@use null
                    iconStore.saveChannelIcon(
                        channelName = exactArtistName,
                        artistDisplayName = exactArtistName,
                        bytes = bytes,
                        mimeType = mime,
                        exportToPublicFolder = true,
                    ).absolutePath
                }
            }.getOrNull()
            savedPath = downloaded ?: raw
        }

        val finalRef = savedPath ?: return@withContext null
        val now = System.currentTimeMillis()
        dao.upsertArtistChannel(
            ArtistChannelEntity(
                artistKey = artistKey,
                channelId = "browser::$artistKey",
                channelTitle = exactArtistName,
                avatarUrl = finalRef,
                bannerUrl = null,
                syncedAt = now,
            ),
        )
        NeonWeatherLog.log(
            "BROWSER",
            "ICON_SAVED",
            "artist=\"$artistDisplayName\" channel=\"$exactArtistName\" ref=$finalRef",
            flushPublicNow = true,
        )
        finalRef
    }

    suspend fun importIconUris(
        uris: List<Uri>,
        targetArtistKey: String?,
        targetArtistName: String?,
        availableTargets: List<ArtistSyncTarget>,
    ): Int = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext 0
        val now = System.currentTimeMillis()
        var importedCount = 0

        for (uri in uris) {
            val overrideName = if (uris.size == 1 && !targetArtistName.isNullOrBlank()) {
                targetArtistName
            } else {
                null
            }
            val saved = iconStore.saveIconFromUri(
                context = context,
                uri = uri,
                overrideChannelOrArtistName = overrideName,
            ) ?: continue

            importedCount++
            val savedKey = LocalChannelIconStore.normalizeMatchKey(
                LocalChannelIconStore.stripArtistNoise(saved.baseName),
            )
            val matchedTarget = when {
                overrideName != null && !targetArtistKey.isNullOrBlank() -> {
                    availableTargets.firstOrNull { it.artistKey == targetArtistKey }
                }
                else -> availableTargets.firstOrNull { target ->
                    val artistCleanKey = LocalChannelIconStore.normalizeMatchKey(
                        LocalChannelIconStore.stripArtistNoise(target.displayName),
                    )
                    savedKey == artistCleanKey ||
                        (savedKey.length >= 3 && artistCleanKey.length >= 3 &&
                            (savedKey.contains(artistCleanKey) || artistCleanKey.contains(savedKey)))
                }
            }

            if (matchedTarget != null) {
                dao.upsertArtistChannel(
                    ArtistChannelEntity(
                        artistKey = matchedTarget.artistKey,
                        channelId = "imported::${matchedTarget.artistKey}",
                        channelTitle = saved.baseName,
                        avatarUrl = saved.file.absolutePath,
                        bannerUrl = null,
                        syncedAt = now,
                    ),
                )
            }
            NeonWeatherLog.log(
                "BROWSER",
                "IMPORT_ICON_URI",
                "file=\"${saved.file.name}\" matchedArtist=\"${matchedTarget?.displayName ?: "auto-index"}\"",
            )
        }

        if (importedCount > 0) {
            NeonWeatherLog.flushNow()
        }
        importedCount
    }

    suspend fun runNetworkDiagnostics(): NetworkDiagnosticReport {
        return NetworkDiagnostics.run(context)
    }

    suspend fun clearExtractedMetadata() {
        NeonWeatherLog.log("NEWPIPE", "CLEAR_METADATA", "Rimozione icone locali e metadati", flushPublicNow = true)
        iconStore.clearAll()
        dao.clearYouTubeAccountData()
    }

    private suspend fun ensureValidatedOnlineConnection(onStatus: (String) -> Unit) {
        val current = connectivityTracker.refreshNow()
        NeonWeatherLog.log(
            "NET",
            "PRE_SYNC_CHECK",
            "online=${current.isOnline} connecting=${current.isConnecting} transport=${current.transport} " +
                "activeDefault=${current.hasActiveDefaultNetwork} boundFallback=${current.hasProcessBoundFallback}",
        )
        if (current.isOnline) return

        if (current.isConnecting) {
            onStatus("Verifica connessione Wi-Fi / rete mobile…")
            val settled = withTimeoutOrNull(3_000L) {
                connectivityTracker.state.first { it.isOnline || !it.isConnecting }
            }
            if (settled?.isOnline == true) return
            throw IOException(
                "Rete connessa ma accesso Internet non ancora verificato. Controlla Wi-Fi o dati mobili e riprova.",
            )
        }

        throw IOException(
            "Dispositivo offline. Attiva Wi-Fi o dati mobili per sincronizzare playlist e icone.",
        )
    }

    companion object {
        fun buildArtistSyncTargets(
            songs: List<SongEntity>,
            unknownArtistLabel: String,
        ): List<ArtistSyncTarget> {
            return songs
                .groupBy { it.artist.trim().ifEmpty { unknownArtistLabel }.lowercase() }
                .mapNotNull { (key, artistSongs) ->
                    if (key == unknownArtistLabel.lowercase() || artistSongs.isEmpty()) {
                        null
                    } else {
                        val displayArtist = artistSongs
                            .groupingBy { it.artist.trim().ifEmpty { unknownArtistLabel } }
                            .eachCount()
                            .maxByOrNull { it.value }
                            ?.key
                            ?: artistSongs.first().artist
                        ArtistSyncTarget(
                            artistKey = key,
                            displayName = displayArtist,
                            songs = artistSongs,
                        )
                    }
                }
        }
    }
}
