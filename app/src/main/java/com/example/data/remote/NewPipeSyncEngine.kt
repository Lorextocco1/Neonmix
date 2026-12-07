package com.example.data.remote

import android.content.Context
import com.example.data.local.ArtistChannelEntity
import com.example.data.local.ArtistSubPlaylistEntity
import com.example.data.local.ArtistSubPlaylistSongEntity
import com.example.data.local.GoogleAccountEntity
import com.example.data.local.LocalChannelIconStore
import com.example.data.local.SongEntity
import com.example.logging.NeonWeatherLog
import com.example.network.ResilientNetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.atomic.AtomicBoolean

data class ArtistSyncTarget(
    val artistKey: String,
    val displayName: String,
    val songs: List<SongEntity>,
)

data class NewPipeSyncPayload(
    val account: GoogleAccountEntity,
    val channels: List<ArtistChannelEntity>,
    val subPlaylists: List<ArtistSubPlaylistEntity>,
    val subPlaylistSongs: List<ArtistSubPlaylistSongEntity>,
    val downloadedIconsCount: Int,
)

class NewPipeOkHttpDownloader(
    private val clientProvider: () -> OkHttpClient = { ResilientNetworkClient.sharedOkHttpClient },
) : Downloader() {

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBody = when {
            dataToSend != null -> {
                val contentType = headers["Content-Type"]?.firstOrNull()
                    ?: "application/json; charset=utf-8"
                dataToSend.toRequestBody(contentType.toMediaType())
            }
            httpMethod == "POST" || httpMethod == "PUT" -> {
                ByteArray(0).toRequestBody(null)
            }
            else -> null
        }

        val okHeadersMap = mutableMapOf<String, String>()
        for ((key, values) in headers) {
            if (values.isNotEmpty()) {
                okHeadersMap[key] = values.joinToString(", ")
            }
        }
        if (!okHeadersMap.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
            okHeadersMap["User-Agent"] = USER_AGENT
        }

        val okRequest = okhttp3.Request.Builder()
            .url(url)
            .headers(okHeadersMap.toHeaders())
            .method(httpMethod, requestBody)
            .build()

        try {
            clientProvider().newCall(okRequest).execute().use { okResponse ->
                if (okResponse.code == 429) {
                    NeonWeatherLog.log("NEWPIPE", "HTTP_429", "url=$url")
                    throw ReCaptchaException("Richiesta limitata (HTTP 429)", url)
                }
                if (!okResponse.isSuccessful) {
                    NeonWeatherLog.log("NEWPIPE", "HTTP_STATUS", "code=${okResponse.code} method=$httpMethod url=$url")
                }
                val bodyString = okResponse.body?.string().orEmpty()
                val latestUrl = okResponse.request.url.toString()
                return Response(
                    okResponse.code,
                    okResponse.message,
                    okResponse.headers.toMultimap(),
                    bodyString,
                    latestUrl,
                )
            }
        } catch (e: IOException) {
            NeonWeatherLog.log("NEWPIPE", "HTTP_IO_ERR", "method=$httpMethod url=$url", error = e)
            throw e
        }
    }

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}

class NewPipeInterpreter(
    context: Context,
    private val iconStore: LocalChannelIconStore = LocalChannelIconStore(context),
) {

    companion object {
        private val initialized = AtomicBoolean(false)
        private const val MAX_ICON_BYTES = 8 * 1024 * 1024

        fun ensureInitialized() {
            if (initialized.compareAndSet(false, true)) {
                NewPipe.init(
                    NewPipeOkHttpDownloader(),
                    Localization("it", "IT"),
                )
            }
        }
    }

    suspend fun extractAndSync(
        artistTargets: List<ArtistSyncTarget>,
        unknownArtistLabel: String,
        onStatus: (String) -> Unit,
    ): NewPipeSyncPayload = withContext(Dispatchers.IO) {
        ensureInitialized()
        ResilientNetworkClient.clearDnsCache()

        val now = System.currentTimeMillis()
        val npService = ServiceList.YouTube

        val validTargets = artistTargets.filter { target ->
            target.artistKey.isNotBlank() &&
                target.artistKey != unknownArtistLabel.lowercase() &&
                target.songs.isNotEmpty()
        }

        val channels = mutableListOf<ArtistChannelEntity>()
        val subPlaylists = mutableListOf<ArtistSubPlaylistEntity>()
        val subPlaylistSongs = mutableListOf<ArtistSubPlaylistSongEntity>()
        val seenPlaylistIds = mutableSetOf<String>()

        var downloadedIconsCount = 0
        var lastError: Throwable? = null
        var consecutiveNetworkErrors = 0

        NeonWeatherLog.log(
            "NEWPIPE",
            "SYNC_START",
            "targets=${validTargets.size} totalInput=${artistTargets.size}",
        )
        onStatus("Interprete NewPipe: scansione di ${validTargets.size} artisti…")

        for ((index, target) in validTargets.withIndex()) {
            onStatus("Interprete NewPipe (${index + 1}/${validTargets.size}): ricerca ${target.displayName}")

            val candidates = extractArtistSearchCandidates(target.displayName)
            var matchedChannelUrl: String? = null
            var fallbackChannelName: String = target.displayName
            val fallbackAvatarUrls = LinkedHashSet<String>()
            var networkErrorThisArtist = false
            var anySearchSucceeded = false

            // 1. Direct NewPipe CHANNELS search
            for (query in candidates.take(2)) {
                val searchRes = runCatching {
                    val handler = npService.searchQHFactory.fromQuery(
                        query,
                        listOf(YoutubeSearchQueryHandlerFactory.CHANNELS),
                        "",
                    )
                    SearchInfo.getInfo(npService, handler)
                }.onFailure { err ->
                    lastError = err
                    if (findCause<IOException>(err) != null) {
                        networkErrorThisArtist = true
                    }
                }.getOrNull() ?: continue

                anySearchSucceeded = true
                consecutiveNetworkErrors = 0
                val channelItems = searchRes.relatedItems.filterIsInstance<ChannelInfoItem>()
                val picked = pickBestChannelItem(query, channelItems)
                if (picked != null && !picked.url.isNullOrBlank()) {
                    matchedChannelUrl = picked.url
                    fallbackChannelName = picked.name.ifBlank { target.displayName }
                    collectCandidateUrls(picked.thumbnails, upgradeAvatar = true, out = fallbackAvatarUrls)
                    break
                }
            }

            // 2. Fallback: unfiltered NewPipe search or VIDEOS search using artist + sample song
            if (matchedChannelUrl == null && !networkErrorThisArtist) {
                val sampleTitle = target.songs.firstOrNull()?.title?.trim().orEmpty()
                val baseArtist = candidates.firstOrNull().orEmpty()
                val videoQuery = "$baseArtist $sampleTitle".trim().ifBlank { baseArtist }
                if (videoQuery.isNotBlank()) {
                    val videoSearch = runCatching {
                        val handler = npService.searchQHFactory.fromQuery(
                            videoQuery,
                            listOf(YoutubeSearchQueryHandlerFactory.VIDEOS),
                            "",
                        )
                        SearchInfo.getInfo(npService, handler)
                    }.onFailure { err ->
                        lastError = err
                        if (findCause<IOException>(err) != null) {
                            networkErrorThisArtist = true
                        }
                    }.getOrNull()

                    if (videoSearch != null) {
                        anySearchSucceeded = true
                        consecutiveNetworkErrors = 0
                    }

                    val streamItems = videoSearch?.relatedItems?.filterIsInstance<StreamInfoItem>().orEmpty()
                    val pickedStream = pickBestStreamUploader(baseArtist, streamItems)
                    if (pickedStream != null && !pickedStream.uploaderUrl.isNullOrBlank()) {
                        matchedChannelUrl = pickedStream.uploaderUrl
                        fallbackChannelName = pickedStream.uploaderName.ifBlank { target.displayName }
                        collectCandidateUrls(
                            pickedStream.uploaderAvatars,
                            upgradeAvatar = true,
                            out = fallbackAvatarUrls,
                        )
                    }
                }
            }

            // 2.5 Alternative non-YouTube mirror & artist fallback (Invidious API -> Deezer Artist API)
            if (matchedChannelUrl == null && fallbackAvatarUrls.isEmpty()) {
                val baseArtist = candidates.firstOrNull().orEmpty()
                if (baseArtist.isNotBlank()) {
                    val altMatch = fetchAlternativeChannelMatch(
                        query = baseArtist,
                        onError = { err ->
                            lastError = err
                            if (findCause<IOException>(err) != null) {
                                networkErrorThisArtist = true
                            }
                        },
                    )
                    if (altMatch != null) {
                        anySearchSucceeded = true
                        consecutiveNetworkErrors = 0
                        fallbackChannelName = altMatch.channelTitle.ifBlank { target.displayName }
                        fallbackAvatarUrls.addAll(altMatch.avatarUrls)
                        matchedChannelUrl = altMatch.channelUrl
                    }
                }
            }

            if (!anySearchSucceeded && networkErrorThisArtist) {
                consecutiveNetworkErrors++
                if (channels.isEmpty() && consecutiveNetworkErrors >= 2 && lastError != null) {
                    val msg = describeSyncFailure(lastError!!)
                    NeonWeatherLog.log(
                        "ERROR",
                        "NEWPIPE_ABORT_NETWORK",
                        "Interrotto dopo $consecutiveNetworkErrors errori di rete consecutivi: $msg",
                        error = lastError,
                        flushPublicNow = true,
                    )
                    throw IOException(msg, lastError)
                }
            } else if (anySearchSucceeded) {
                consecutiveNetworkErrors = 0
            }

            val channelUrl = matchedChannelUrl
            if (channelUrl == null && fallbackAvatarUrls.isEmpty()) {
                NeonWeatherLog.log("NEWPIPE", "CHANNEL_MISS", "artist=${target.displayName}")
                continue
            }

            // 3. Extract full channel metadata from NewPipe (if channelUrl is a real YouTube/NewPipe URL)
            val isYouTubeChannelUrl = channelUrl != null &&
                (channelUrl.contains("youtube.com", ignoreCase = true) || channelUrl.contains("youtu.be", ignoreCase = true))
            val channelInfo = if (isYouTubeChannelUrl) {
                runCatching {
                    ChannelInfo.getInfo(npService, channelUrl!!)
                }.onFailure { err ->
                    lastError = err
                    NeonWeatherLog.log("NEWPIPE", "CHANNEL_INFO_ERR", "url=$channelUrl", error = err)
                }.getOrNull()
            } else {
                null
            }

            val channelTitle = channelInfo?.name?.takeIf { it.isNotBlank() } ?: fallbackChannelName
            val channelId = channelInfo?.id?.takeIf { it.isNotBlank() } ?: (channelUrl ?: target.artistKey)

            val avatarCandidates = LinkedHashSet<String>()
            if (channelInfo != null) {
                collectCandidateUrls(channelInfo.avatars, upgradeAvatar = true, out = avatarCandidates)
            }
            avatarCandidates.addAll(fallbackAvatarUrls)

            // 4. Interpreter downloads the channel icon locally & names it after the channel/playlist
            onStatus("Scaricamento icona canale: $channelTitle")
            val downloadedFile = downloadIconToStore(
                urls = avatarCandidates.toList(),
                channelName = channelTitle,
                artistDisplayName = target.displayName,
            )
            val resolvedAvatarRef = if (downloadedFile != null) {
                downloadedIconsCount++
                NeonWeatherLog.log(
                    "ICON",
                    "SAVED",
                    "channel=\"$channelTitle\" artist=\"${target.displayName}\" file=\"${downloadedFile.name}\" bytes=${downloadedFile.length()}",
                )
                downloadedFile.absolutePath
            } else {
                NeonWeatherLog.log(
                    "ICON",
                    "DOWNLOAD_MISS",
                    "channel=\"$channelTitle\" candidates=${avatarCandidates.size}",
                )
                avatarCandidates.firstOrNull()
            }

            val bannerCandidates = LinkedHashSet<String>()
            if (channelInfo != null) {
                collectCandidateUrls(channelInfo.banners, upgradeAvatar = false, out = bannerCandidates)
            }
            val bannerUrl = bannerCandidates.firstOrNull()

            channels.add(
                ArtistChannelEntity(
                    artistKey = target.artistKey,
                    channelId = channelId,
                    channelTitle = channelTitle,
                    avatarUrl = resolvedAvatarRef,
                    bannerUrl = bannerUrl,
                    syncedAt = now,
                ),
            )

            // 5. Extract channel playlists from NewPipe and cross-reference local songs
            val playlistsTab = channelInfo?.tabs?.firstOrNull { tab ->
                tab.contentFilters.contains(ChannelTabs.PLAYLISTS)
            } ?: continue

            val tabInfo = runCatching {
                ChannelTabInfo.getInfo(npService, playlistsTab)
            }.onFailure { err ->
                lastError = err
            }.getOrNull() ?: continue

            val channelPlaylists = tabInfo.relatedItems
                .filterIsInstance<PlaylistInfoItem>()
                .take(6)

            for (plItem in channelPlaylists) {
                val plUrl = plItem.url?.takeIf { it.isNotBlank() } ?: continue
                val playlistUniqueKey = "${target.artistKey}::$plUrl"
                if (!seenPlaylistIds.add(playlistUniqueKey)) continue

                val playlistInfo = runCatching {
                    PlaylistInfo.getInfo(npService, plUrl)
                }.getOrNull() ?: continue

                val streamTitles = playlistInfo.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .mapNotNull { it.name?.takeIf { name -> name.isNotBlank() } }

                val matchedSongs = matchPlaylistTitlesToLocalSongs(streamTitles, target.songs)
                if (matchedSongs.isNotEmpty()) {
                    val plThumbCandidates = LinkedHashSet<String>()
                    collectCandidateUrls(plItem.thumbnails, upgradeAvatar = false, out = plThumbCandidates)
                    val plThumb = plThumbCandidates.firstOrNull() ?: resolvedAvatarRef

                    subPlaylists.add(
                        ArtistSubPlaylistEntity(
                            playlistId = playlistUniqueKey,
                            artistKey = target.artistKey,
                            title = plItem.name.ifBlank { playlistInfo.name.ifBlank { "Playlist" } },
                            thumbnailUrl = plThumb,
                            sourceType = "newpipe",
                            syncedAt = now,
                        ),
                    )
                    matchedSongs.forEachIndexed { songIdx, song ->
                        subPlaylistSongs.add(
                            ArtistSubPlaylistSongEntity(
                                playlistId = playlistUniqueKey,
                                artistKey = target.artistKey,
                                songDocumentUri = song.documentUri,
                                position = songIdx,
                            ),
                        )
                    }
                }
            }
        }

        if (validTargets.isNotEmpty() && channels.isEmpty() && lastError != null) {
            val msg = describeSyncFailure(lastError)
            NeonWeatherLog.log("ERROR", "NEWPIPE_SYNC_FAILED", msg, error = lastError, flushPublicNow = true)
            throw IOException(msg, lastError)
        }

        NeonWeatherLog.log(
            "NEWPIPE",
            "SYNC_END",
            "channels=${channels.size} iconsSaved=$downloadedIconsCount playlists=${subPlaylists.size}",
            flushPublicNow = true,
        )

        val summaryEntity = GoogleAccountEntity(
            id = 0,
            email = "NewPipe Extractor",
            displayName = "Interprete NewPipe",
            photoUrl = null,
            lastSyncedAt = now,
            matchedChannelsCount = channels.size,
            createdPlaylistsCount = subPlaylists.size,
        )

        NewPipeSyncPayload(
            account = summaryEntity,
            channels = channels,
            subPlaylists = subPlaylists,
            subPlaylistSongs = subPlaylistSongs,
            downloadedIconsCount = downloadedIconsCount,
        )
    }

    private fun downloadIconToStore(
        urls: List<String>,
        channelName: String,
        artistDisplayName: String,
    ) = urls.asSequence()
        .mapNotNull { url ->
            runCatching {
                val request = okhttp3.Request.Builder()
                    .url(url)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                    )
                    .get()
                    .build()
                ResilientNetworkClient.sharedOkHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val contentType = response.header("Content-Type")
                    val bytes = response.body?.bytes() ?: return@use null
                    if (bytes.isEmpty() || bytes.size > MAX_ICON_BYTES) return@use null
                    if (contentType != null && !contentType.startsWith("image/", ignoreCase = true)) {
                        return@use null
                    }
                    iconStore.saveChannelIcon(
                        channelName = channelName,
                        artistDisplayName = artistDisplayName,
                        bytes = bytes,
                        mimeType = contentType,
                    )
                }
            }.getOrNull()
        }
        .firstOrNull()

    private data class AltChannelMatch(
        val channelUrl: String?,
        val channelTitle: String,
        val avatarUrls: List<String>,
    )

    private fun fetchAlternativeChannelMatch(
        query: String,
        onError: (Throwable) -> Unit,
    ): AltChannelMatch? {
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrNull() ?: return null

        // 1. Try public Invidious mirror API (/api/v1/search?type=channel)
        for (mirrorBase in BrowserIconSource.INVIDIOUS_MIRRORS.take(2)) {
            val apiUrl = "$mirrorBase/api/v1/search?q=$encoded&type=channel"
            val invMatch = runCatching {
                val req = okhttp3.Request.Builder()
                    .url(apiUrl)
                    .header("Accept", "application/json")
                    .header("User-Agent", "NeonMix/1.0")
                    .get()
                    .build()
                ResilientNetworkClient.sharedOkHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank() || !body.trimStart().startsWith("[")) return@use null
                    val arr = JSONArray(body)
                    if (arr.length() == 0) return@use null
                    val obj = arr.optJSONObject(0) ?: return@use null
                    val author = obj.optString("author").ifBlank { query }
                    val authorId = obj.optString("authorId").takeIf { it.isNotBlank() }
                    val thumbs = obj.optJSONArray("authorThumbnails")
                    val urls = mutableListOf<String>()
                    if (thumbs != null) {
                        for (i in 0 until thumbs.length()) {
                            val rawUrl = thumbs.optJSONObject(i)?.optString("url")?.trim().orEmpty()
                            val expanded = if (rawUrl.startsWith("/") && !rawUrl.startsWith("//")) {
                                "$mirrorBase$rawUrl"
                            } else {
                                rawUrl
                            }
                            normalizeHttpsUrl(expanded)?.let { urls.add(it) }
                        }
                    }
                    if (urls.isEmpty()) return@use null
                    NeonWeatherLog.log("ALT_SRC", "INVIDIOUS_OK", "mirror=$mirrorBase query=\"$query\" channel=\"$author\"")
                    AltChannelMatch(
                        channelUrl = authorId?.let { "https://www.youtube.com/channel/$it" },
                        channelTitle = author,
                        avatarUrls = urls.reversed(),
                    )
                }
            }.onFailure(onError).getOrNull()
            if (invMatch != null) return invMatch
        }

        // 2. Try Deezer public artist API (no auth required, high-res picture_xl)
        val deezerUrl = "https://api.deezer.com/search/artist?q=$encoded&limit=3"
        val deezerMatch = runCatching {
            val req = okhttp3.Request.Builder()
                .url(deezerUrl)
                .header("Accept", "application/json")
                .get()
                .build()
            ResilientNetworkClient.sharedOkHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val data = JSONObject(body).optJSONArray("data") ?: return@use null
                if (data.length() == 0) return@use null
                val obj = data.optJSONObject(0) ?: return@use null
                val name = obj.optString("name").ifBlank { query }
                val pics = listOfNotNull(
                    normalizeHttpsUrl(obj.optString("picture_xl")),
                    normalizeHttpsUrl(obj.optString("picture_big")),
                    normalizeHttpsUrl(obj.optString("picture_medium")),
                ).distinct()
                if (pics.isEmpty()) return@use null
                NeonWeatherLog.log("ALT_SRC", "DEEZER_OK", "query=\"$query\" artist=\"$name\"")
                AltChannelMatch(
                    channelUrl = normalizeHttpsUrl(obj.optString("link")),
                    channelTitle = name,
                    avatarUrls = pics,
                )
            }
        }.onFailure(onError).getOrNull()

        return deezerMatch
    }

    private fun describeSyncFailure(error: Throwable): String {
        val recaptcha = findCause<ReCaptchaException>(error)
        if (recaptcha != null) {
            return "NewPipe Extractor temporaneamente limitato (HTTP 429). Esegui la diagnostica o riprova tra poco."
        }
        val io = findCause<IOException>(error)
        if (io != null) {
            val detail = io.localizedMessage?.takeIf { it.isNotBlank() } ?: io.javaClass.simpleName
            return "Errore di rete NewPipe ($detail). Avvia la diagnostica connessione."
        }
        val extraction = findCause<ExtractionException>(error)
        if (extraction != null) {
            val detail = extraction.localizedMessage?.takeIf { it.isNotBlank() } ?: extraction.javaClass.simpleName
            return "Errore interprete NewPipe: $detail"
        }
        return error.localizedMessage ?: "Errore durante l'estrazione con NewPipe Extractor"
    }

    private fun collectCandidateUrls(
        images: List<Image>,
        upgradeAvatar: Boolean,
        out: MutableSet<String>,
    ) {
        val sorted = images
            .sortedWith(compareByDescending<Image> { it.width }.thenByDescending { it.height })
            .mapNotNull { normalizeHttpsUrl(it.url) }

        if (upgradeAvatar) {
            for (url in sorted) {
                if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
                    out.add(url.replace(Regex("=s\\d+(-[a-z0-9-]+)*"), "=s512-c-k-c0x00ffffff-no-rj"))
                }
            }
        }
        out.addAll(sorted)
    }

    private fun normalizeHttpsUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val httpsUrl = when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            else -> trimmed
        }
        return httpsUrl.takeIf { it.startsWith("https://", ignoreCase = true) }
    }

    private fun pickBestChannelItem(
        targetQuery: String,
        items: List<ChannelInfoItem>,
    ): ChannelInfoItem? {
        if (items.isEmpty()) return null
        val targetNorm = normalizeKey(targetQuery)
        return items.firstOrNull { item ->
            val cleanName = normalizeKey(stripArtistNoise(item.name))
            val rawName = normalizeKey(item.name)
            cleanName == targetNorm ||
                rawName == targetNorm ||
                (targetNorm.length >= 3 && (cleanName.contains(targetNorm) || targetNorm.contains(cleanName)))
        } ?: items.first()
    }

    private fun pickBestStreamUploader(
        artistName: String,
        streams: List<StreamInfoItem>,
    ): StreamInfoItem? {
        if (streams.isEmpty()) return null
        val targetNorm = normalizeKey(artistName)
        return streams.firstOrNull { item ->
            val uploaderNorm = normalizeKey(stripArtistNoise(item.uploaderName))
            !item.uploaderUrl.isNullOrBlank() && (
                uploaderNorm == targetNorm ||
                    (targetNorm.length >= 3 && (uploaderNorm.contains(targetNorm) || targetNorm.contains(uploaderNorm)))
                )
        } ?: streams.firstOrNull { !it.uploaderUrl.isNullOrBlank() }
    }

    private fun matchPlaylistTitlesToLocalSongs(
        videoTitles: List<String>,
        artistSongs: List<SongEntity>,
    ): List<SongEntity> {
        if (videoTitles.isEmpty() || artistSongs.isEmpty()) return emptyList()

        val matched = LinkedHashSet<SongEntity>()
        val normalizedLocal = artistSongs.map { song ->
            song to normalizeVideoTitle(song.title)
        }

        for (rawTitle in videoTitles) {
            val npTitleNorm = normalizeVideoTitle(rawTitle)
            if (npTitleNorm.length < 2) continue

            val found = normalizedLocal.firstOrNull { (_, localNorm) ->
                localNorm.isNotEmpty() && (
                    localNorm == npTitleNorm ||
                        (localNorm.length >= 4 && npTitleNorm.contains(localNorm)) ||
                        (npTitleNorm.length >= 4 && localNorm.contains(npTitleNorm)) ||
                        tokenOverlapRatio(localNorm, npTitleNorm) >= 0.7f
                    )
            }?.first

            if (found != null) {
                matched.add(found)
            }
        }
        return matched.toList()
    }

    private fun extractArtistSearchCandidates(rawArtist: String): List<String> {
        val result = LinkedHashSet<String>()
        val cleaned = stripArtistNoise(rawArtist)
        if (cleaned.isNotBlank()) result.add(cleaned)
        if (rawArtist.isNotBlank()) result.add(rawArtist.trim())
        val primary = cleaned
            .split(Regex("\\s*(?:,|&|\\bx\\b|\\bfeat\\.?\\b|\\bft\\.?\\b)\\s*", RegexOption.IGNORE_CASE))
            .firstOrNull()
            ?.trim()
            .orEmpty()
        if (primary.isNotBlank()) result.add(primary)
        return result.toList()
    }

    private fun stripArtistNoise(input: String): String = LocalChannelIconStore.stripArtistNoise(input)

    private fun normalizeKey(input: String): String = LocalChannelIconStore.normalizeMatchKey(input)

    private fun normalizeVideoTitle(input: String): String {
        val noAccents = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return noAccents
            .lowercase()
            .replace(Regex("\\((official|music|lyric|lyrics|audio|video|hd|4k)[^)]*\\)"), " ")
            .replace(Regex("\\[(official|music|lyric|lyrics|audio|video|hd|4k)[^]]*]"), " ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun tokenOverlapRatio(a: String, b: String): Float {
        val tokensA = a.split(' ').filter { it.length > 1 }.toSet()
        val tokensB = b.split(' ').filter { it.length > 1 }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0f
        val intersection = tokensA.intersect(tokensB).size.toFloat()
        val smaller = minOf(tokensA.size, tokensB.size).toFloat()
        return intersection / smaller
    }

    private inline fun <reified T : Throwable> findCause(error: Throwable): T? {
        var current: Throwable? = error
        while (current != null) {
            if (current is T) return current
            current = current.cause
        }
        return null
    }
}
