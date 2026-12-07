package com.example.data.remote

import com.example.data.local.NavidromeAccountEntity
import com.example.data.local.NavidromeTrackEntity
import com.example.logging.NeonWeatherLog
import com.example.network.ResilientNetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class NavidromeSyncResult(
    val account: NavidromeAccountEntity,
    val tracks: List<NavidromeTrackEntity>,
)

class NavidromeClient {

    suspend fun loginAndFetchSongs(
        rawServerUrl: String,
        username: String,
        password: String,
        unknownArtistLabel: String,
        unknownAlbumLabel: String,
    ): NavidromeSyncResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawServerUrl)
        val cleanUser = username.trim()
        if (baseUrl.isBlank()) {
            throw IOException("Inserisci l'indirizzo del server Navidrome (es. http://192.168.1.50:4533)")
        }
        if (cleanUser.isBlank() || password.isEmpty()) {
            throw IOException("Inserisci nome utente e password di Navidrome")
        }

        NeonWeatherLog.log("NAVIDROME", "LOGIN_START", "url=$baseUrl user=$cleanUser")

        val authAttempt = authenticateViaNavidromeApi(baseUrl, cleanUser, password)
        val effectiveUser: String
        val salt: String
        val token: String
        val jwtToken: String

        if (authAttempt != null) {
            effectiveUser = authAttempt.username.ifBlank { cleanUser }
            salt = authAttempt.subsonicSalt
            token = authAttempt.subsonicToken.ifBlank { md5Hex(password + salt) }
            jwtToken = authAttempt.jwtToken
        } else {
            effectiveUser = cleanUser
            salt = generateSalt()
            token = md5Hex(password + salt)
            jwtToken = ""
        }

        val pingInfo = pingSubsonic(baseUrl, effectiveUser, salt, token)
        val starredIds = fetchStarredTrackIds(
            baseUrl = baseUrl,
            username = effectiveUser,
            salt = salt,
            token = token,
            jwtToken = jwtToken,
        )
        val recentOrderMap = fetchRecentTrackOrder(baseUrl, effectiveUser, salt, token)
        val tracks = fetchAllTracks(
            baseUrl = baseUrl,
            username = effectiveUser,
            salt = salt,
            token = token,
            unknownArtistLabel = unknownArtistLabel,
            unknownAlbumLabel = unknownAlbumLabel,
            starredIds = starredIds,
            recentOrderMap = recentOrderMap,
        )

        val account = NavidromeAccountEntity(
            id = 0,
            serverUrl = baseUrl,
            username = effectiveUser,
            subsonicSalt = salt,
            subsonicToken = token,
            serverVersion = pingInfo,
            trackCount = tracks.size,
            lastSyncedAt = System.currentTimeMillis(),
        )

        NeonWeatherLog.log(
            "NAVIDROME",
            "LOGIN_OK",
            "url=$baseUrl user=$effectiveUser tracks=${tracks.size} starred=${starredIds.size} recent=${recentOrderMap.size} server=$pingInfo",
            flushPublicNow = true,
        )
        NavidromeSyncResult(account = account, tracks = tracks)
    }

    suspend fun syncWithAccount(
        account: NavidromeAccountEntity,
        unknownArtistLabel: String,
        unknownAlbumLabel: String,
    ): NavidromeSyncResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(account.serverUrl)
        val pingInfo = pingSubsonic(baseUrl, account.username, account.subsonicSalt, account.subsonicToken)
        val starredIds = fetchStarredTrackIds(
            baseUrl = baseUrl,
            username = account.username,
            salt = account.subsonicSalt,
            token = account.subsonicToken,
            jwtToken = "",
        )
        val recentOrderMap = fetchRecentTrackOrder(baseUrl, account.username, account.subsonicSalt, account.subsonicToken)
        val tracks = fetchAllTracks(
            baseUrl = baseUrl,
            username = account.username,
            salt = account.subsonicSalt,
            token = account.subsonicToken,
            unknownArtistLabel = unknownArtistLabel,
            unknownAlbumLabel = unknownAlbumLabel,
            starredIds = starredIds,
            recentOrderMap = recentOrderMap,
        )
        val updatedAccount = account.copy(
            serverUrl = baseUrl,
            serverVersion = pingInfo.ifBlank { account.serverVersion },
            trackCount = tracks.size,
            lastSyncedAt = System.currentTimeMillis(),
        )
        NeonWeatherLog.log(
            "NAVIDROME",
            "SYNC_OK",
            "url=$baseUrl user=${account.username} tracks=${tracks.size} starred=${starredIds.size} recent=${recentOrderMap.size}",
            flushPublicNow = true,
        )
        NavidromeSyncResult(account = updatedAccount, tracks = tracks)
    }

    suspend fun setSongStarred(
        account: NavidromeAccountEntity,
        trackId: String,
        starred: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        if (trackId.isBlank()) return@withContext false
        val baseUrl = normalizeServerUrl(account.serverUrl)
        val endpoint = if (starred) "star.view" else "unstar.view"
        val url = buildSubsonicUrl(
            baseUrl = baseUrl,
            endpoint = endpoint,
            username = account.username,
            salt = account.subsonicSalt,
            token = account.subsonicToken,
            extraParams = mapOf("id" to trackId),
        )
        runCatching {
            executeSubsonicJson(url)
            true
        }.getOrDefault(false)
    }

    private data class NavidromeAuthResponse(
        val username: String,
        val subsonicSalt: String,
        val subsonicToken: String,
        val jwtToken: String,
    )

    private fun authenticateViaNavidromeApi(
        baseUrl: String,
        username: String,
        password: String,
    ): NavidromeAuthResponse? {
        val bodyJson = JSONObject()
            .put("username", username)
            .put("password", password)
            .toString()
        val request = Request.Builder()
            .url("$baseUrl/auth/login")
            .header("Accept", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            ResilientNetworkClient.sharedOkHttpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.code == 401 || response.code == 403) {
                    throw IOException("Credenziali Navidrome non valide (utente o password errati)")
                }
                if (!response.isSuccessful) {
                    NeonWeatherLog.log(
                        "NAVIDROME",
                        "AUTH_LOGIN_FALLBACK",
                        "code=${response.code} body=${raw.take(120)}",
                    )
                    return null
                }
                val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
                val salt = json.optString("subsonicSalt").trim()
                val token = json.optString("subsonicToken").trim()
                val returnedUser = json.optString("username").trim()
                val jwt = json.optString("token").trim()
                if (salt.isBlank()) {
                    return null
                }
                NavidromeAuthResponse(
                    username = returnedUser,
                    subsonicSalt = salt,
                    subsonicToken = token,
                    jwtToken = jwt,
                )
            }
        } catch (io: IOException) {
            if (io.message?.contains("Credenziali", ignoreCase = true) == true) {
                throw io
            }
            throw IOException(
                "Impossibile raggiungere il server Navidrome ($baseUrl): ${io.localizedMessage ?: "errore di rete"}",
                io,
            )
        }
    }

    private fun pingSubsonic(
        baseUrl: String,
        username: String,
        salt: String,
        token: String,
    ): String {
        val url = buildSubsonicUrl(baseUrl, "ping.view", username, salt, token)
        val root = executeSubsonicJson(url)
        val type = root.optString("type").trim()
        val serverVer = root.optString("serverVersion").trim().ifBlank { root.optString("version").trim() }
        return listOf(type, serverVer).filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun fetchStarredTrackIds(
        baseUrl: String,
        username: String,
        salt: String,
        token: String,
        jwtToken: String,
    ): Set<String> {
        val ids = LinkedHashSet<String>()

        fun collectStarredNode(node: JSONObject?) {
            if (node == null) return
            for (songObj in optObjectArray(node, "song")) {
                val id = songObj.optString("id").trim()
                if (id.isNotBlank()) ids.add(id)
            }
            var albumExpanded = 0
            for (albumObj in optObjectArray(node, "album")) {
                if (albumExpanded >= 30) break
                val albumId = albumObj.optString("id").trim()
                if (albumId.isBlank()) continue
                albumExpanded++
                val albumUrl = buildSubsonicUrl(
                    baseUrl = baseUrl,
                    endpoint = "getAlbum.view",
                    username = username,
                    salt = salt,
                    token = token,
                    extraParams = mapOf("id" to albumId),
                )
                val albumResp = runCatching { executeSubsonicJson(albumUrl) }.getOrNull() ?: continue
                for (songObj in optObjectArray(albumResp.optJSONObject("album"), "song")) {
                    val songId = songObj.optString("id").trim()
                    if (songId.isNotBlank()) ids.add(songId)
                }
            }
        }

        val url2 = buildSubsonicUrl(baseUrl, "getStarred2.view", username, salt, token)
        val resp2 = runCatching { executeSubsonicJson(url2) }.getOrNull()
        collectStarredNode(resp2?.optJSONObject("starred2"))

        if (ids.isEmpty()) {
            val url1 = buildSubsonicUrl(baseUrl, "getStarred.view", username, salt, token)
            val resp1 = runCatching { executeSubsonicJson(url1) }.getOrNull()
            collectStarredNode(resp1?.optJSONObject("starred"))
        }

        // Also check any playlist on the server explicitly named "Favourites", "Favorites", or "Preferiti"
        val playlistsUrl = buildSubsonicUrl(baseUrl, "getPlaylists.view", username, salt, token)
        val playlistsResp = runCatching { executeSubsonicJson(playlistsUrl) }.getOrNull()
        val playlists = optObjectArray(playlistsResp?.optJSONObject("playlists"), "playlist")
        for (playlistObj in playlists) {
            val name = playlistObj.optString("name").trim().lowercase()
            if (name == "favourites" || name == "favorites" || name == "preferiti" || name == "starred") {
                val playlistId = playlistObj.optString("id").trim()
                if (playlistId.isBlank()) continue
                val detailUrl = buildSubsonicUrl(
                    baseUrl = baseUrl,
                    endpoint = "getPlaylist.view",
                    username = username,
                    salt = salt,
                    token = token,
                    extraParams = mapOf("id" to playlistId),
                )
                val detailResp = runCatching { executeSubsonicJson(detailUrl) }.getOrNull() ?: continue
                for (entryObj in optObjectArray(detailResp.optJSONObject("playlist"), "entry")) {
                    val songId = entryObj.optString("id").trim()
                    if (songId.isNotBlank()) ids.add(songId)
                }
            }
        }

        // If Navidrome JWT is available, also check Navidrome native REST /api/song?starred=true
        if (jwtToken.isNotBlank()) {
            runCatching {
                val req = Request.Builder()
                    .url("$baseUrl/api/song?_start=0&_end=10000&starred=true")
                    .header("Accept", "application/json")
                    .header("X-ND-Authorization", "Bearer $jwtToken")
                    .get()
                    .build()
                ResilientNetworkClient.sharedOkHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty().trim()
                        if (raw.startsWith("[")) {
                            val arr = JSONArray(raw)
                            for (i in 0 until arr.length()) {
                                val id = arr.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                                if (id.isNotBlank()) ids.add(id)
                            }
                        }
                    }
                }
            }
        }

        return ids
    }

    private fun fetchRecentTrackOrder(
        baseUrl: String,
        username: String,
        salt: String,
        token: String,
    ): Map<String, Int> {
        val rankMap = LinkedHashMap<String, Int>()
        val seenAlbums = HashSet<String>()

        for (listType in listOf("recent", "newest")) {
            val listUrl = buildSubsonicUrl(
                baseUrl = baseUrl,
                endpoint = "getAlbumList2.view",
                username = username,
                salt = salt,
                token = token,
                extraParams = mapOf(
                    "type" to listType,
                    "size" to "20",
                    "offset" to "0",
                ),
            )
            val listResp = runCatching { executeSubsonicJson(listUrl) }.getOrNull() ?: continue
            val albums = optObjectArray(listResp.optJSONObject("albumList2"), "album")
            for (albumObj in albums) {
                if (seenAlbums.size >= 30) break
                val albumId = albumObj.optString("id").trim()
                if (albumId.isBlank() || !seenAlbums.add(albumId)) continue
                val albumUrl = buildSubsonicUrl(
                    baseUrl = baseUrl,
                    endpoint = "getAlbum.view",
                    username = username,
                    salt = salt,
                    token = token,
                    extraParams = mapOf("id" to albumId),
                )
                val albumResp = runCatching { executeSubsonicJson(albumUrl) }.getOrNull() ?: continue
                val songs = optObjectArray(albumResp.optJSONObject("album"), "song")
                for (songObj in songs) {
                    val songId = songObj.optString("id").trim()
                    if (songId.isNotBlank() && !rankMap.containsKey(songId)) {
                        rankMap[songId] = rankMap.size
                    }
                }
            }
        }

        return rankMap
    }

    private fun fetchAllTracks(
        baseUrl: String,
        username: String,
        salt: String,
        token: String,
        unknownArtistLabel: String,
        unknownAlbumLabel: String,
        starredIds: Set<String>,
        recentOrderMap: Map<String, Int>,
    ): List<NavidromeTrackEntity> {
        val seenIds = LinkedHashSet<String>()
        val collected = mutableListOf<NavidromeTrackEntity>()

        var offset = 0
        val pageSize = 500
        while (offset < MAX_TRACKS_CAP) {
            val url = buildSubsonicUrl(
                baseUrl = baseUrl,
                endpoint = "search3.view",
                username = username,
                salt = salt,
                token = token,
                extraParams = mapOf(
                    "query" to "",
                    "artistCount" to "0",
                    "albumCount" to "0",
                    "songCount" to pageSize.toString(),
                    "songOffset" to offset.toString(),
                ),
            )
            val responseObj = executeSubsonicJson(url)
            val searchResult = responseObj.optJSONObject("searchResult3")
            val pageSongs = optObjectArray(searchResult, "song")
            if (pageSongs.isEmpty()) break

            for (songObj in pageSongs) {
                val track = parseTrack(
                    songObj = songObj,
                    baseUrl = baseUrl,
                    username = username,
                    salt = salt,
                    token = token,
                    unknownArtistLabel = unknownArtistLabel,
                    unknownAlbumLabel = unknownAlbumLabel,
                    starredIds = starredIds,
                    recentOrderMap = recentOrderMap,
                ) ?: continue
                if (seenIds.add(track.id)) {
                    collected.add(track)
                }
            }

            if (pageSongs.size < pageSize) break
            offset += pageSongs.size
        }

        if (collected.isEmpty()) {
            fetchViaAlbumListFallback(
                baseUrl = baseUrl,
                username = username,
                salt = salt,
                token = token,
                unknownArtistLabel = unknownArtistLabel,
                unknownAlbumLabel = unknownAlbumLabel,
                starredIds = starredIds,
                recentOrderMap = recentOrderMap,
                seenIds = seenIds,
                outTracks = collected,
            )
        }

        return collected
    }

    private fun fetchViaAlbumListFallback(
        baseUrl: String,
        username: String,
        salt: String,
        token: String,
        unknownArtistLabel: String,
        unknownAlbumLabel: String,
        starredIds: Set<String>,
        recentOrderMap: Map<String, Int>,
        seenIds: LinkedHashSet<String>,
        outTracks: MutableList<NavidromeTrackEntity>,
    ) {
        var albumOffset = 0
        val albumPageSize = 200
        while (albumOffset < 2000 && outTracks.size < MAX_TRACKS_CAP) {
            val listUrl = buildSubsonicUrl(
                baseUrl = baseUrl,
                endpoint = "getAlbumList2.view",
                username = username,
                salt = salt,
                token = token,
                extraParams = mapOf(
                    "type" to "alphabeticalByName",
                    "size" to albumPageSize.toString(),
                    "offset" to albumOffset.toString(),
                ),
            )
            val listResp = executeSubsonicJson(listUrl)
            val albumListObj = listResp.optJSONObject("albumList2")
            val albums = optObjectArray(albumListObj, "album")
            if (albums.isEmpty()) break

            for (albumObj in albums) {
                val albumId = albumObj.optString("id").trim()
                if (albumId.isBlank()) continue
                val albumUrl = buildSubsonicUrl(
                    baseUrl = baseUrl,
                    endpoint = "getAlbum.view",
                    username = username,
                    salt = salt,
                    token = token,
                    extraParams = mapOf("id" to albumId),
                )
                val albumResp = runCatching { executeSubsonicJson(albumUrl) }.getOrNull() ?: continue
                val albumNode = albumResp.optJSONObject("album")
                val songs = optObjectArray(albumNode, "song")
                for (songObj in songs) {
                    val track = parseTrack(
                        songObj = songObj,
                        baseUrl = baseUrl,
                        username = username,
                        salt = salt,
                        token = token,
                        unknownArtistLabel = unknownArtistLabel,
                        unknownAlbumLabel = unknownAlbumLabel,
                        starredIds = starredIds,
                        recentOrderMap = recentOrderMap,
                    ) ?: continue
                    if (seenIds.add(track.id)) {
                        outTracks.add(track)
                    }
                }
            }

            if (albums.size < albumPageSize) break
            albumOffset += albums.size
        }
    }

    private fun parseTrack(
        songObj: JSONObject,
        baseUrl: String,
        username: String,
        salt: String,
        token: String,
        unknownArtistLabel: String,
        unknownAlbumLabel: String,
        starredIds: Set<String>,
        recentOrderMap: Map<String, Int>,
    ): NavidromeTrackEntity? {
        val id = songObj.optString("id").trim()
        if (id.isBlank()) return null

        val title = songObj.optString("title").trim().ifBlank { "Brano senza titolo" }
        val artist = songObj.optString("artist").trim().ifBlank { unknownArtistLabel }
        val album = songObj.optString("album").trim().ifBlank { unknownAlbumLabel }
        val durationSec = songObj.optLong("duration", 0L).coerceAtLeast(0L)
        val mimeType = songObj.optString("contentType").trim().ifBlank { "audio/*" }
        val sizeBytes = songObj.optLong("size", 0L).coerceAtLeast(0L)
        val createdAt = maxOf(
            parseIsoTimestampMs(songObj.optString("created")),
            parseIsoTimestampMs(songObj.optString("played")),
        )
        val isServerStarred = (!songObj.isNull("starred") &&
            songObj.optString("starred").trim().let { it.isNotBlank() && !it.equals("false", ignoreCase = true) }) ||
            id in starredIds
        val recentOrder = recentOrderMap[id] ?: Int.MAX_VALUE
        val coverArtId = songObj.optString("coverArt").trim().takeIf { it.isNotBlank() }

        val streamUrl = buildSubsonicUrl(
            baseUrl = baseUrl,
            endpoint = "stream.view",
            username = username,
            salt = salt,
            token = token,
            extraParams = mapOf("id" to id),
            includeFormatJson = false,
        )
        val coverArtUrl = coverArtId?.let { coverId ->
            buildSubsonicUrl(
                baseUrl = baseUrl,
                endpoint = "getCoverArt.view",
                username = username,
                salt = salt,
                token = token,
                extraParams = mapOf(
                    "id" to coverId,
                    "size" to "256",
                ),
                includeFormatJson = false,
            )
        }

        return NavidromeTrackEntity(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationSec * 1000L,
            streamUrl = streamUrl,
            coverArtUrl = coverArtUrl,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            createdAt = createdAt,
            isFavorite = isServerStarred,
            recentOrder = recentOrder,
        )
    }

    private fun executeSubsonicJson(url: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        ResilientNetworkClient.sharedOkHttpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Errore server Navidrome (HTTP ${response.code})")
            }
            val rootJson = runCatching { JSONObject(raw) }.getOrElse {
                throw IOException("Il server non ha risposto con JSON Subsonic/Navidrome valido")
            }
            val subsonic = rootJson.optJSONObject("subsonic-response")
                ?: throw IOException("Risposta Navidrome non riconosciuta")
            val status = subsonic.optString("status")
            if (!status.equals("ok", ignoreCase = true)) {
                val errObj = subsonic.optJSONObject("error")
                val code = errObj?.optInt("code") ?: 0
                val msg = errObj?.optString("message").orEmpty()
                if (code == 40 || code == 41) {
                    throw IOException("Credenziali Navidrome non valide (utente o password errati)")
                }
                throw IOException(
                    if (msg.isNotBlank()) "Errore Navidrome: $msg" else "Accesso Navidrome rifiutato",
                )
            }
            return subsonic
        }
    }

    private fun optObjectArray(parent: JSONObject?, key: String): List<JSONObject> {
        if (parent == null || !parent.has(key)) return emptyList()
        val array = parent.optJSONArray(key)
        if (array != null) {
            return buildList(array.length()) {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let(::add)
                }
            }
        }
        val single = parent.optJSONObject(key)
        return if (single != null) listOf(single) else emptyList()
    }

    private fun buildSubsonicUrl(
        baseUrl: String,
        endpoint: String,
        username: String,
        salt: String,
        token: String,
        extraParams: Map<String, String> = emptyMap(),
        includeFormatJson: Boolean = true,
    ): String {
        val sb = StringBuilder()
        sb.append(baseUrl).append("/rest/").append(endpoint)
        sb.append("?u=").append(urlEncode(username))
        sb.append("&t=").append(urlEncode(token))
        sb.append("&s=").append(urlEncode(salt))
        sb.append("&v=").append(SUBSONIC_API_VERSION)
        sb.append("&c=").append(CLIENT_NAME)
        if (includeFormatJson) {
            sb.append("&f=json")
        }
        for ((k, v) in extraParams) {
            sb.append('&').append(urlEncode(k)).append('=').append(urlEncode(v))
        }
        return sb.toString()
    }

    private fun parseIsoTimestampMs(raw: String?): Long {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                fmt.parse(text)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }

    companion object {
        private const val SUBSONIC_API_VERSION = "1.16.1"
        private const val CLIENT_NAME = "NeonMix"
        private const val MAX_TRACKS_CAP = 10_000
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val secureRandom = SecureRandom()

        fun normalizeServerUrl(raw: String): String {
            var trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed = "http://$trimmed"
            }
            while (trimmed.endsWith('/')) {
                trimmed = trimmed.dropLast(1)
            }
            return trimmed
        }

        private fun generateSalt(): String {
            val bytes = ByteArray(6)
            secureRandom.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        private fun md5Hex(input: String): String {
            val digest = MessageDigest.getInstance("MD5")
                .digest(input.toByteArray(StandardCharsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        private fun urlEncode(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name())
    }
}
