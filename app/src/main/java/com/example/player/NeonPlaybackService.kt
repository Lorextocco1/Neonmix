package com.example.player

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as PlatformPlaybackState
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.NeonMixApplication
import com.example.R
import com.example.logging.NeonWeatherLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NeonPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSession
    private lateinit var notificationManager: NotificationManager
    private var artworkJob: Job? = null
    private var noisyReceiverRegistered = false
    private var isInForeground = false

    @Volatile
    private var cachedArtPath: String? = null

    @Volatile
    private var cachedArtBitmap: Bitmap? = null

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                playerController().pause()
            }
        }
    }

    private fun playerController(): NeonPlayerController {
        return (application as NeonMixApplication).playerController
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()

        mediaSession = MediaSession(this, "NeonMixMediaSession").apply {
            @Suppress("DEPRECATION")
            setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS,
            )
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    playerController().play()
                }

                override fun onPause() {
                    playerController().pause()
                }

                override fun onSkipToNext() {
                    playerController().skipNext()
                }

                override fun onSkipToPrevious() {
                    playerController().skipPrevious()
                }

                override fun onSeekTo(pos: Long) {
                    playerController().seekTo(pos)
                }

                override fun onStop() {
                    handleStopRequest()
                }

                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                    }
                    if (keyEvent?.action == KeyEvent.ACTION_DOWN) {
                        when (keyEvent.keyCode) {
                            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                playerController().play()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                playerController().pause()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                            KeyEvent.KEYCODE_HEADSETHOOK -> {
                                playerController().togglePlayPause()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                                playerController().skipNext()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                playerController().skipPrevious()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_STOP -> {
                                handleStopRequest()
                                return true
                            }
                        }
                    }
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }
            })
        }

        val noisyFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(becomingNoisyReceiver, noisyFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(becomingNoisyReceiver, noisyFilter)
        }
        noisyReceiverRegistered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val controller = playerController()

        when (action) {
            ACTION_PLAY -> controller.play()
            ACTION_PAUSE -> controller.pause()
            ACTION_TOGGLE -> controller.togglePlayPause()
            ACTION_NEXT -> controller.skipNext()
            ACTION_PREV -> controller.skipPrevious()
            ACTION_PLAY_URI -> {
                val uri = intent.getStringExtra(EXTRA_SONG_URI)
                if (!uri.isNullOrBlank()) {
                    controller.playSongByUri(uri)
                }
            }
            ACTION_STOP -> {
                // Ensure foreground requirement is satisfied if started via startForegroundService before stopping
                syncNotificationAndSession(controller.state.value, forceForegroundIfRequested = true)
                handleStopRequest()
                return START_NOT_STICKY
            }
            Intent.ACTION_MEDIA_BUTTON -> {
                intent.getKeyEventCompat()?.let { keyEvent ->
                    mediaSession.controller.dispatchMediaButtonEvent(keyEvent)
                }
            }
        }

        syncNotificationAndSession(
            state = controller.state.value,
            forceForegroundIfRequested = action != null && action != ACTION_PAUSE,
        )
        return START_STICKY
    }

    fun syncPlaybackState(state: PlaybackState) {
        syncNotificationAndSession(state = state, forceForegroundIfRequested = false)
    }

    private fun syncNotificationAndSession(
        state: PlaybackState,
        forceForegroundIfRequested: Boolean,
    ) {
        val song = state.currentSong
        if (song == null) {
            mediaSession.isActive = false
            updateMediaSessionPlaybackState(state)
            if (forceForegroundIfRequested && !isInForeground) {
                val placeholder = buildPlaceholderNotification()
                promoteToForeground(placeholder)
            }
            demoteAndRemoveForeground()
            stopSelf()
            return
        }

        mediaSession.isActive = true
        updateMediaSessionPlaybackState(state)

        val immediateArt = if (song.artworkPath != null && song.artworkPath == cachedArtPath) {
            cachedArtBitmap
        } else {
            null
        }
        updateMediaSessionMetadata(song, immediateArt)

        val notification = buildMediaNotification(song, state, immediateArt)
        val shouldRunForeground = state.isPlaying || state.isPreparing || forceForegroundIfRequested

        if (shouldRunForeground) {
            promoteToForeground(notification)
        } else {
            if (isInForeground) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(false)
                }
                isInForeground = false
            }
            postNotificationSafely(notification)
        }

        if (song.artworkPath != cachedArtPath) {
            loadAndRefreshArtwork(song, state)
        }
    }

    private fun loadAndRefreshArtwork(
        song: com.example.data.local.SongEntity,
        stateSnapshot: PlaybackState,
    ) {
        artworkJob?.cancel()
        val artPath = song.artworkPath
        if (artPath.isNullOrBlank()) {
            cachedArtPath = null
            cachedArtBitmap = null
            return
        }
        artworkJob = serviceScope.launch {
            val loaded = NeonPlaybackHelper.loadSquareArtworkBitmap(
                context = this@NeonPlaybackService,
                artworkPath = artPath,
                sizePx = 512,
            )
            cachedArtPath = artPath
            cachedArtBitmap = loaded
            val currentState = playerController().state.value
            val currentSong = currentState.currentSong ?: stateSnapshot.currentSong
            if (currentSong != null && currentSong.documentUri == song.documentUri) {
                updateMediaSessionMetadata(currentSong, loaded)
                val updatedNotification = buildMediaNotification(currentSong, currentState, loaded)
                postNotificationSafely(updatedNotification)
            }
        }
    }

    private fun updateMediaSessionMetadata(
        song: com.example.data.local.SongEntity,
        artwork: Bitmap?,
    ) {
        val duration = playerController().progress.value.durationMs
            .takeIf { it > 0L } ?: song.durationMs
        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, song.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, duration.coerceAtLeast(0L))
        if (artwork != null && !artwork.isRecycled) {
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
        }
        mediaSession.setMetadata(builder.build())
    }

    private fun updateMediaSessionPlaybackState(state: PlaybackState) {
        val platformState = when {
            state.currentSong == null -> PlatformPlaybackState.STATE_NONE
            state.isPreparing -> PlatformPlaybackState.STATE_BUFFERING
            state.isPlaying -> PlatformPlaybackState.STATE_PLAYING
            else -> PlatformPlaybackState.STATE_PAUSED
        }
        val pos = playerController().progress.value.positionMs.coerceAtLeast(0L)
        val speed = if (state.isPlaying) 1.0f else 0.0f
        val actions = PlatformPlaybackState.ACTION_PLAY or
            PlatformPlaybackState.ACTION_PAUSE or
            PlatformPlaybackState.ACTION_PLAY_PAUSE or
            PlatformPlaybackState.ACTION_SKIP_TO_NEXT or
            PlatformPlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlatformPlaybackState.ACTION_SEEK_TO or
            PlatformPlaybackState.ACTION_STOP

        mediaSession.setPlaybackState(
            PlatformPlaybackState.Builder()
                .setActions(actions)
                .setState(platformState, pos, speed, SystemClock.elapsedRealtime())
                .build(),
        )
    }

    private fun buildMediaNotification(
        song: com.example.data.local.SongEntity,
        state: PlaybackState,
        artBitmap: Bitmap?,
    ): Notification {
        val prevIntent = servicePendingIntent(ACTION_PREV, 101)
        val playPauseIntent = servicePendingIntent(
            if (state.isPlaying) ACTION_PAUSE else ACTION_PLAY,
            102,
        )
        val nextIntent = servicePendingIntent(ACTION_NEXT, 103)
        val stopIntent = servicePendingIntent(ACTION_STOP, 104)

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_widget_prev),
            getString(R.string.previous_track),
            prevIntent,
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (state.isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
            ),
            getString(if (state.isPlaying) R.string.pause else R.string.play),
            playPauseIntent,
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_widget_next),
            getString(R.string.next_track),
            nextIntent,
        ).build()

        builder
            .setSmallIcon(R.drawable.ic_stat_neonmix)
            .setContentTitle(song.title)
            .setContentText(song.artist)
            .setSubText(song.album.takeIf { it.isNotBlank() })
            .setContentIntent(contentPendingIntent)
            .setDeleteIntent(stopIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(state.isPlaying || state.isPreparing)
            .setShowWhen(false)
            .setColor(0xFF00F5D4.toInt())
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )

        if (artBitmap != null && !artBitmap.isRecycled) {
            builder.setLargeIcon(artBitmap)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setColorized(true)
        }

        return builder.build()
    }

    private fun buildPlaceholderNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_stat_neonmix)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notification_channel_desc))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .build()
    }

    private fun promoteToForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isInForeground = true
        } catch (e: Exception) {
            NeonWeatherLog.log("SERVICE", "START_FOREGROUND_ERR", error = e)
        }
    }

    private fun demoteAndRemoveForeground() {
        if (isInForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            isInForeground = false
        }
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
    }

    private fun postNotificationSafely(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
    }

    private fun handleStopRequest() {
        playerController().pause()
        mediaSession.isActive = false
        demoteAndRemoveForeground()
        stopSelf()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, NeonPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.notification_channel_desc)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
    }

    private fun Intent.getKeyEventCompat(): KeyEvent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        artworkJob?.cancel()
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        runCatching {
            mediaSession.isActive = false
            mediaSession.release()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "neonmix_media_playback"
        const val NOTIFICATION_ID = 4107

        const val ACTION_SYNC = "com.example.neonmix.action.SYNC"
        const val ACTION_PLAY = "com.example.neonmix.action.PLAY"
        const val ACTION_PAUSE = "com.example.neonmix.action.PAUSE"
        const val ACTION_TOGGLE = "com.example.neonmix.action.TOGGLE"
        const val ACTION_NEXT = "com.example.neonmix.action.NEXT"
        const val ACTION_PREV = "com.example.neonmix.action.PREV"
        const val ACTION_PLAY_URI = "com.example.neonmix.action.PLAY_URI"
        const val ACTION_STOP = "com.example.neonmix.action.STOP"
        const val EXTRA_SONG_URI = "extra_song_uri"

        @Volatile
        private var activeInstance: NeonPlaybackService? = null

        fun syncFromPlaybackState(context: Context, state: PlaybackState) {
            val running = activeInstance
            if (running != null) {
                running.syncPlaybackState(state)
                return
            }
            if (state.isPlaying || state.isPreparing) {
                val intent = Intent(context, NeonPlaybackService::class.java).apply {
                    action = ACTION_SYNC
                }
                runCatching {
                    ContextCompat.startForegroundService(context, intent)
                }
            }
        }

        fun dispatchControlAction(context: Context, action: String) {
            val running = activeInstance
            val controller = (context.applicationContext as? NeonMixApplication)?.playerController
            if (running != null && controller != null) {
                when (action) {
                    ACTION_TOGGLE -> controller.togglePlayPause()
                    ACTION_PLAY -> controller.play()
                    ACTION_PAUSE -> controller.pause()
                    ACTION_NEXT -> controller.skipNext()
                    ACTION_PREV -> controller.skipPrevious()
                    ACTION_STOP -> running.handleStopRequest()
                }
                return
            }
            val intent = Intent(context, NeonPlaybackService::class.java).apply {
                this.action = action
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun dispatchPlayUri(context: Context, documentUri: String) {
            val running = activeInstance
            val controller = (context.applicationContext as? NeonMixApplication)?.playerController
            if (running != null && controller != null) {
                controller.playSongByUri(documentUri)
                return
            }
            val intent = Intent(context, NeonPlaybackService::class.java).apply {
                this.action = ACTION_PLAY_URI
                putExtra(EXTRA_SONG_URI, documentUri)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
