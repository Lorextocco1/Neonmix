package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Immutable
import com.example.data.local.SongEntity
import com.example.logging.NeonWeatherLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

@Immutable
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

@Immutable
data class PlaybackState(
    val currentSong: SongEntity? = null,
    val queue: List<SongEntity> = emptyList(),
    val queueType: String = "LIBRERIA",
    val queueTitle: String = "",
    val queueArtworkPath: String? = null,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val errorMessage: String? = null,
)

class NeonPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var coldStartJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null

    @Volatile
    private var onStateChangedListener: ((PlaybackState) -> Unit)? = null

    fun setOnStateChangedListener(listener: ((PlaybackState) -> Unit)?) {
        onStateChangedListener = listener
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pauseInternal()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runCatching { mediaPlayer?.setVolume(0.3f, 0.3f) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching { mediaPlayer?.setVolume(1f, 1f) }
            }
        }
    }

    private fun updateAndNotify(transform: (PlaybackState) -> PlaybackState) {
        var latest = _state.value
        _state.update { prev ->
            transform(prev).also { latest = it }
        }
        onStateChangedListener?.invoke(latest)
    }

    fun playSong(
        song: SongEntity,
        queue: List<SongEntity>,
        queueTitle: String = _state.value.queueTitle.ifBlank { "Libreria" },
        queueType: String = _state.value.queueType.ifBlank { "LIBRERIA" },
        queueArtworkPath: String? = _state.value.queueArtworkPath,
    ) {
        val activeQueue = if (queue.any { it.documentUri == song.documentUri }) {
            queue
        } else {
            listOf(song) + queue
        }

        if (_state.value.currentSong?.documentUri == song.documentUri && mediaPlayer != null) {
            NeonPlaybackHelper.saveLastPlayback(
                context = context,
                song = song,
                queue = activeQueue,
                queueType = queueType,
                queueTitle = queueTitle,
                queueArtworkPath = queueArtworkPath,
            )
            updateAndNotify {
                it.copy(
                    queue = activeQueue,
                    queueType = queueType,
                    queueTitle = queueTitle,
                    queueArtworkPath = queueArtworkPath,
                )
            }
            togglePlayPause()
            return
        }

        prepareAndPlay(
            song = song,
            queue = activeQueue,
            queueType = queueType,
            queueTitle = queueTitle,
            queueArtworkPath = queueArtworkPath,
        )
    }

    private fun prepareAndPlay(
        song: SongEntity,
        queue: List<SongEntity>,
        queueType: String = _state.value.queueType.ifBlank { "LIBRERIA" },
        queueTitle: String = _state.value.queueTitle.ifBlank { "Libreria" },
        queueArtworkPath: String? = _state.value.queueArtworkPath,
    ) {
        coldStartJob?.cancel()
        releasePlayerOnly()
        if (!requestAudioFocus()) {
            updateAndNotify { it.copy(errorMessage = "Audio non disponibile al momento") }
            return
        }

        NeonPlaybackHelper.saveLastPlayback(
            context = context,
            song = song,
            queue = queue,
            queueType = queueType,
            queueTitle = queueTitle,
            queueArtworkPath = queueArtworkPath,
        )

        updateAndNotify {
            it.copy(
                currentSong = song,
                queue = queue,
                queueType = queueType,
                queueTitle = queueTitle,
                queueArtworkPath = queueArtworkPath,
                isPlaying = false,
                isPreparing = true,
                errorMessage = null,
            )
        }
        _progress.value = PlaybackProgress(positionMs = 0L, durationMs = song.durationMs)

        val player = MediaPlayer()
        mediaPlayer = player
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build(),
            )
            player.setDataSource(context, Uri.parse(song.documentUri))
            player.setOnPreparedListener { prepared ->
                val actualDuration = prepared.duration.toLong().takeIf { it > 0L } ?: song.durationMs
                prepared.start()
                NeonWeatherLog.log("PLAYER", "PREPARED_START", "title=\"${song.title}\" durMs=$actualDuration")
                _progress.value = PlaybackProgress(positionMs = 0L, durationMs = actualDuration)
                updateAndNotify {
                    it.copy(
                        isPreparing = false,
                        isPlaying = true,
                    )
                }
                startProgressTicker()
            }
            player.setOnCompletionListener {
                handleTrackCompletion()
            }
            player.setOnErrorListener { _, what, extra ->
                NeonWeatherLog.log("PLAYER", "MEDIA_ERROR", "title=\"${song.title}\" what=$what extra=$extra")
                updateAndNotify {
                    it.copy(
                        isPlaying = false,
                        isPreparing = false,
                        errorMessage = "Impossibile riprodurre \"${song.title}\"",
                    )
                }
                stopProgressTicker()
                true
            }
            player.prepareAsync()
        } catch (e: Exception) {
            NeonWeatherLog.log("PLAYER", "PREPARE_EXCEPTION", "title=\"${song.title}\"", error = e)
            releasePlayerOnly()
            updateAndNotify {
                it.copy(
                    isPlaying = false,
                    isPreparing = false,
                    errorMessage = "Errore apertura file audio",
                )
            }
        }
    }

    fun playFromColdStart(direction: Int = 0) {
        if (coldStartJob?.isActive == true) return
        coldStartJob = scope.launch(Dispatchers.Main.immediate) {
            val resolved = NeonPlaybackHelper.resolveColdStartSong(context, direction)
            if (resolved != null) {
                prepareAndPlay(
                    song = resolved.song,
                    queue = resolved.queue,
                    queueType = resolved.queueType,
                    queueTitle = resolved.queueTitle,
                    queueArtworkPath = resolved.queueArtworkPath,
                )
            }
        }
    }

    fun playSongByUri(documentUri: String) {
        val state = _state.value
        val queue = state.queue
        val queueTitle = state.queueTitle.ifBlank { "Libreria" }
        val queueType = state.queueType.ifBlank { "LIBRERIA" }
        val inQueue = queue.firstOrNull { it.documentUri == documentUri }
        if (inQueue != null) {
            playSong(
                song = inQueue,
                queue = queue,
                queueTitle = queueTitle,
                queueType = queueType,
                queueArtworkPath = state.queueArtworkPath,
            )
            return
        }
        coldStartJob?.cancel()
        coldStartJob = scope.launch(Dispatchers.Main.immediate) {
            val saved = NeonPlaybackHelper.resolveSavedQueue(context)
            val matchInSaved = saved.queue.firstOrNull { it.documentUri == documentUri }
            if (matchInSaved != null) {
                prepareAndPlay(
                    song = matchInSaved,
                    queue = saved.queue,
                    queueType = saved.queueType,
                    queueTitle = saved.queueTitle,
                    queueArtworkPath = saved.queueArtworkPath,
                )
            } else {
                val catalog = NeonPlaybackHelper.resolveAllSongs(context)
                val match = catalog.firstOrNull { it.documentUri == documentUri }
                if (match != null) {
                    prepareAndPlay(
                        song = match,
                        queue = catalog,
                        queueType = "LIBRERIA",
                        queueTitle = "Libreria",
                        queueArtworkPath = match.artworkPath,
                    )
                }
            }
        }
    }

    fun play() {
        val player = mediaPlayer
        val current = _state.value
        if (current.isPreparing) return
        if (player == null) {
            val saved = current.currentSong
            if (saved != null) {
                prepareAndPlay(
                    song = saved,
                    queue = current.queue,
                    queueType = current.queueType,
                    queueTitle = current.queueTitle,
                    queueArtworkPath = current.queueArtworkPath,
                )
            } else {
                playFromColdStart(0)
            }
            return
        }
        if (!current.isPlaying && requestAudioFocus()) {
            runCatching {
                player.start()
                updateAndNotify { it.copy(isPlaying = true, errorMessage = null) }
                startProgressTicker()
            }
        }
    }

    fun pause() {
        pauseInternal()
    }

    fun stopPlayback() {
        pauseInternal()
        releasePlayerOnly()
        abandonAudioFocus()
        updateAndNotify { it.copy(isPlaying = false, isPreparing = false) }
    }

    fun togglePlayPause() {
        val current = _state.value
        if (current.isPreparing) return
        if (current.isPlaying) {
            pauseInternal()
        } else {
            play()
        }
    }

    fun seekTo(positionMs: Long) {
        val player = mediaPlayer ?: return
        if (_state.value.isPreparing) return
        val maxDuration = _progress.value.durationMs.coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, maxDuration)
        runCatching {
            player.seekTo(clamped.toInt())
            _progress.update { it.copy(positionMs = clamped) }
            onStateChangedListener?.invoke(_state.value)
        }
    }

    fun skipNext() {
        val current = _state.value
        val queue = current.queue
        if (queue.isEmpty()) {
            playFromColdStart(1)
            return
        }
        val currentIdx = queue.indexOfFirst { it.documentUri == current.currentSong?.documentUri }

        val nextSong = if (current.isShuffleEnabled && queue.size > 1) {
            val candidates = queue.filter { it.documentUri != current.currentSong?.documentUri }
            candidates.random()
        } else {
            val nextIdx = if (currentIdx < 0) 0 else (currentIdx + 1) % queue.size
            queue[nextIdx]
        }
        prepareAndPlay(nextSong, queue)
    }

    fun skipPrevious() {
        val current = _state.value
        if (mediaPlayer != null && _progress.value.positionMs > 3000L) {
            seekTo(0L)
            return
        }
        val queue = current.queue
        if (queue.isEmpty()) {
            playFromColdStart(-1)
            return
        }
        val currentIdx = queue.indexOfFirst { it.documentUri == current.currentSong?.documentUri }
        val prevIdx = if (currentIdx <= 0) queue.lastIndex else currentIdx - 1
        prepareAndPlay(queue[prevIdx], queue)
    }

    fun toggleShuffle() {
        updateAndNotify { it.copy(isShuffleEnabled = !it.isShuffleEnabled) }
    }

    fun cycleRepeatMode() {
        updateAndNotify { current ->
            val next = when (current.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            current.copy(repeatMode = next)
        }
    }

    fun clearError() {
        updateAndNotify { it.copy(errorMessage = null) }
    }

    fun syncWithAvailableSongs(songs: List<SongEntity>) {
        val current = _state.value.currentSong ?: return
        val songByUri = songs.associateBy { it.documentUri }
        val updatedCurrent = songByUri[current.documentUri]
        if (updatedCurrent == null) {
            release()
            _state.value = PlaybackState()
            _progress.value = PlaybackProgress()
            onStateChangedListener?.invoke(_state.value)
        } else {
            updateAndNotify { playback ->
                val updatedQueue = playback.queue
                    .mapNotNull { queued -> songByUri[queued.documentUri] }
                    .ifEmpty { songs }
                playback.copy(
                    currentSong = updatedCurrent,
                    queue = updatedQueue,
                )
            }
        }
    }

    private fun handleTrackCompletion() {
        val current = _state.value
        when (current.repeatMode) {
            RepeatMode.ONE -> {
                current.currentSong?.let { prepareAndPlay(it, current.queue) }
            }
            RepeatMode.ALL -> skipNext()
            RepeatMode.OFF -> {
                val queue = current.queue
                val currentIdx = queue.indexOfFirst { it.documentUri == current.currentSong?.documentUri }
                if (current.isShuffleEnabled && queue.size > 1) {
                    skipNext()
                } else if (currentIdx in 0 until queue.lastIndex) {
                    prepareAndPlay(queue[currentIdx + 1], queue)
                } else {
                    stopProgressTicker()
                    _progress.update { it.copy(positionMs = it.durationMs) }
                    updateAndNotify { it.copy(isPlaying = false) }
                }
            }
        }
    }

    private fun pauseInternal() {
        stopProgressTicker()
        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        }
        if (_state.value.isPlaying || _state.value.isPreparing) {
            updateAndNotify { it.copy(isPlaying = false, isPreparing = false) }
        }
    }

    private fun startProgressTicker() {
        stopProgressTicker()
        progressJob = scope.launch(Dispatchers.Main) {
            while (true) {
                val player = mediaPlayer
                if (player != null && _state.value.isPlaying && !_state.value.isPreparing) {
                    val pos = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
                    _progress.update { it.copy(positionMs = pos) }
                }
                delay(250L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusChangeListener)
        }
    }

    private fun releasePlayerOnly() {
        stopProgressTicker()
        runCatching {
            mediaPlayer?.reset()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    fun release() {
        coldStartJob?.cancel()
        releasePlayerOnly()
        abandonAudioFocus()
    }
}
