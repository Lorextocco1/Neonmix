package com.example.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import coil.Coil
import coil.request.ImageRequest
import coil.size.Scale
import com.example.data.local.NeonMixDatabase
import com.example.data.local.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

data class LastPlaybackSnapshot(
    val documentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkPath: String?,
    val durationMs: Long,
    val queueType: String,
    val queueTitle: String,
    val queueArtworkPath: String?,
    val queueUris: List<String>,
)

data class ResolvedQueueResult(
    val queue: List<SongEntity>,
    val queueType: String,
    val queueTitle: String,
    val queueArtworkPath: String?,
    val currentUri: String?,
)

object NeonPlaybackHelper {

    private const val PREFS_NAME = "neonmix_playback_prefs"
    private const val KEY_URI = "last_uri"
    private const val KEY_TITLE = "last_title"
    private const val KEY_ARTIST = "last_artist"
    private const val KEY_ALBUM = "last_album"
    private const val KEY_ARTWORK = "last_artwork"
    private const val KEY_DURATION = "last_duration_ms"
    private const val KEY_QUEUE_TYPE = "last_queue_type"
    private const val KEY_QUEUE_TITLE = "last_queue_title"
    private const val KEY_QUEUE_ARTWORK = "last_queue_artwork"
    private const val KEY_QUEUE_URIS = "last_queue_uris"

    @Volatile
    private var cachedArtworkKey: String? = null

    @Volatile
    private var cachedSquareBitmap: Bitmap? = null

    fun saveLastPlayback(
        context: Context,
        song: SongEntity,
        queue: List<SongEntity>,
        queueType: String,
        queueTitle: String,
        queueArtworkPath: String?,
    ) {
        val serializedUris = queue
            .take(500)
            .joinToString(separator = "\n") { it.documentUri }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_URI, song.documentUri)
            .putString(KEY_TITLE, song.title)
            .putString(KEY_ARTIST, song.artist)
            .putString(KEY_ALBUM, song.album)
            .putString(KEY_ARTWORK, song.artworkPath)
            .putLong(KEY_DURATION, song.durationMs)
            .putString(KEY_QUEUE_TYPE, queueType)
            .putString(KEY_QUEUE_TITLE, queueTitle)
            .putString(KEY_QUEUE_ARTWORK, queueArtworkPath)
            .putString(KEY_QUEUE_URIS, serializedUris)
            .apply()
    }

    fun getLastSnapshot(context: Context): LastPlaybackSnapshot? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uri = prefs.getString(KEY_URI, null)?.takeIf { it.isNotBlank() } ?: return null
        val title = prefs.getString(KEY_TITLE, null)?.takeIf { it.isNotBlank() } ?: return null
        val rawUris = prefs.getString(KEY_QUEUE_URIS, null).orEmpty()
        val uris = if (rawUris.isBlank()) {
            emptyList()
        } else {
            rawUris.split('\n').filter { it.isNotBlank() }
        }
        return LastPlaybackSnapshot(
            documentUri = uri,
            title = title,
            artist = prefs.getString(KEY_ARTIST, "").orEmpty(),
            album = prefs.getString(KEY_ALBUM, "").orEmpty(),
            artworkPath = prefs.getString(KEY_ARTWORK, null),
            durationMs = prefs.getLong(KEY_DURATION, 0L),
            queueType = prefs.getString(KEY_QUEUE_TYPE, "LIBRERIA").orEmpty().ifBlank { "LIBRERIA" },
            queueTitle = prefs.getString(KEY_QUEUE_TITLE, "").orEmpty(),
            queueArtworkPath = prefs.getString(KEY_QUEUE_ARTWORK, null),
            queueUris = uris,
        )
    }

    suspend fun resolveAllSongs(context: Context): List<SongEntity> = withContext(Dispatchers.IO) {
        val dao = NeonMixDatabase.getInstance(context).neonMixDao()
        val localSongs = runCatching { dao.getAllSongs().first() }.getOrDefault(emptyList())
        val navidromeSongs = runCatching {
            dao.getAllNavidromeTracks().first().map { it.toSongEntity() }
        }.getOrDefault(emptyList())
        localSongs + navidromeSongs
    }

    suspend fun resolveSavedQueue(context: Context): ResolvedQueueResult =
        withContext(Dispatchers.IO) {
            val catalog = resolveAllSongs(context)
            val snapshot = getLastSnapshot(context)
            if (catalog.isEmpty()) {
                return@withContext ResolvedQueueResult(
                    queue = emptyList(),
                    queueType = snapshot?.queueType ?: "LIBRERIA",
                    queueTitle = snapshot?.queueTitle.orEmpty(),
                    queueArtworkPath = snapshot?.queueArtworkPath,
                    currentUri = snapshot?.documentUri,
                )
            }

            val byUri = catalog.associateBy { it.documentUri }
            val restoredQueue = snapshot?.queueUris
                .orEmpty()
                .mapNotNull { byUri[it] }
                .ifEmpty { catalog }

            val type = snapshot?.queueType?.takeIf { it.isNotBlank() } ?: "LIBRERIA"
            val title = snapshot?.queueTitle?.takeIf { it.isNotBlank() } ?: "Libreria"
            val artwork = snapshot?.queueArtworkPath
                ?: restoredQueue.firstOrNull { !it.artworkPath.isNullOrBlank() }?.artworkPath
            ResolvedQueueResult(
                queue = restoredQueue,
                queueType = type,
                queueTitle = title,
                queueArtworkPath = artwork,
                currentUri = snapshot?.documentUri,
            )
        }

    data class ColdStartResult(
        val song: SongEntity,
        val queue: List<SongEntity>,
        val queueType: String,
        val queueTitle: String,
        val queueArtworkPath: String?,
    )

    suspend fun resolveColdStartSong(
        context: Context,
        direction: Int = 0,
    ): ColdStartResult? = withContext(Dispatchers.IO) {
        val saved = resolveSavedQueue(context)
        if (saved.queue.isEmpty()) return@withContext null

        val baseIndex = saved.currentUri?.let { uri ->
            saved.queue.indexOfFirst { it.documentUri == uri }
        }?.takeIf { it >= 0 } ?: 0

        val targetIndex = when {
            direction > 0 -> (baseIndex + 1) % saved.queue.size
            direction < 0 -> if (baseIndex <= 0) saved.queue.lastIndex else baseIndex - 1
            else -> baseIndex
        }
        ColdStartResult(
            song = saved.queue[targetIndex],
            queue = saved.queue,
            queueType = saved.queueType,
            queueTitle = saved.queueTitle,
            queueArtworkPath = saved.queueArtworkPath,
        )
    }

    suspend fun loadSquareArtworkBitmap(
        context: Context,
        artworkPath: String?,
        sizePx: Int = 256,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (artworkPath.isNullOrBlank()) return@withContext null
        val cacheKey = "${artworkPath}_$sizePx"
        cachedSquareBitmap?.let { existing ->
            if (!existing.isRecycled && cachedArtworkKey == cacheKey) {
                return@withContext existing
            }
        }

        val square = loadSquareArtworkUncached(context, artworkPath, sizePx) ?: return@withContext null
        cachedArtworkKey = cacheKey
        cachedSquareBitmap = square
        square
    }

    suspend fun loadSquareArtworkUncached(
        context: Context,
        artworkPath: String?,
        sizePx: Int = 64,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (artworkPath.isNullOrBlank()) return@withContext null
        val dataModel: Any = if (
            artworkPath.startsWith("http://", ignoreCase = true) ||
            artworkPath.startsWith("https://", ignoreCase = true)
        ) {
            artworkPath
        } else {
            val file = File(artworkPath)
            if (!file.exists()) return@withContext null
            file
        }

        val imageLoader = Coil.imageLoader(context)
        val request = ImageRequest.Builder(context)
            .data(dataModel)
            .size(sizePx, sizePx)
            .scale(Scale.FILL)
            .allowHardware(false)
            .build()

        val result = runCatching { imageLoader.execute(request) }.getOrNull() ?: return@withContext null
        val rawBitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null
        centerCropSquare(rawBitmap, sizePx)
    }

    fun roundBitmapCorners(source: Bitmap, cornerRadiusPx: Float): Bitmap {
        if (source.isRecycled) return source
        val size = minOf(source.width, source.height).coerceAtLeast(1)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path().apply {
            addRoundRect(
                RectF(0f, 0f, size.toFloat(), size.toFloat()),
                cornerRadiusPx,
                cornerRadiusPx,
                Path.Direction.CW,
            )
        }
        canvas.clipPath(path)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun centerCropSquare(source: Bitmap, targetSize: Int): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val side = minOf(w, h)
        val x = (w - side) / 2
        val y = (h - side) / 2
        val cropped = Bitmap.createBitmap(source, x, y, side, side)
        if (side == targetSize) return cropped
        val scaled = Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
        if (cropped !== source && cropped !== scaled) {
            cropped.recycle()
        }
        return scaled
    }
}
