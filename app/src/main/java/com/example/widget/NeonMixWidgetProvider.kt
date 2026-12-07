package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.NeonMixApplication
import com.example.R
import com.example.data.local.SongEntity
import com.example.player.NeonPlaybackHelper
import com.example.player.NeonPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class RenderedWidgetAssets(
    val cacheKey: String,
    val palette: WidgetPalette,
    val compactBg: Bitmap,
    val mediumBg: Bitmap,
    val largeBg: Bitmap,
    val playBtnBg: Bitmap,
    val circleBtnBg: Bitmap,
    val expandedArtwork: Bitmap,
    val compactArtwork: Bitmap,
    val contextArtwork: Bitmap,
    val defaultRowThumb: Bitmap,
    val rowThumbsByPath: Map<String, Bitmap>,
)

private data class WidgetQueueSlice(
    val startIndex: Int,
    val items: List<SongEntity>,
)

class NeonMixWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PLAY_PAUSE -> {
                NeonPlaybackService.dispatchControlAction(context, NeonPlaybackService.ACTION_TOGGLE)
            }
            ACTION_NEXT -> {
                NeonPlaybackService.dispatchControlAction(context, NeonPlaybackService.ACTION_NEXT)
            }
            ACTION_PREV -> {
                NeonPlaybackService.dispatchControlAction(context, NeonPlaybackService.ACTION_PREV)
            }
            ACTION_PLAY_SONG -> {
                val uri = intent.getStringExtra(EXTRA_SONG_URI)
                if (!uri.isNullOrBlank()) {
                    NeonPlaybackService.dispatchPlayUri(context, uri)
                }
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                updateWidgetsInternal(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                updateWidgetsInternal(context, appWidgetManager, intArrayOf(appWidgetId))
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.example.neonmix.widget.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.neonmix.widget.ACTION_NEXT"
        const val ACTION_PREV = "com.example.neonmix.widget.ACTION_PREV"
        const val ACTION_PLAY_SONG = "com.example.neonmix.widget.ACTION_PLAY_SONG"
        const val EXTRA_SONG_URI = "extra_widget_song_uri"

        private const val MAX_INLINE_LIST_ITEMS = 32
        private const val MAX_DISTINCT_ROW_COVERS = 14

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        @Volatile
        private var cachedAssets: RenderedWidgetAssets? = null

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, NeonMixWidgetProvider::class.java)
            val ids = runCatching { appWidgetManager.getAppWidgetIds(componentName) }
                .getOrNull() ?: return
            if (ids.isEmpty()) return
            widgetScope.launch {
                updateWidgetsInternal(context, appWidgetManager, ids)
            }
        }

        private suspend fun updateWidgetsInternal(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
        ) {
            val controllerState = (context.applicationContext as? NeonMixApplication)
                ?.playerController
                ?.state
                ?.value
            val currentSong = controllerState?.currentSong
            val savedSnapshot = if (currentSong == null) {
                NeonPlaybackHelper.getLastSnapshot(context)
            } else {
                null
            }

            val title = currentSong?.title
                ?: savedSnapshot?.title
                ?: context.getString(R.string.widget_idle_title)
            val artist = currentSong?.artist
                ?: savedSnapshot?.artist?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.widget_idle_subtitle)
            val isPlaying = controllerState?.isPlaying == true
            val artPath = currentSong?.artworkPath ?: savedSnapshot?.artworkPath

            val liveQueue = controllerState?.queue.orEmpty()
            val queueSongs: List<SongEntity>
            val queueType: String
            val queueTitle: String
            val queueArtworkPath: String?
            val currentUri: String?

            if (liveQueue.isNotEmpty()) {
                queueSongs = liveQueue
                queueType = controllerState?.queueType?.ifBlank { "LIBRERIA" } ?: "LIBRERIA"
                queueTitle = controllerState?.queueTitle?.ifBlank { "Libreria" } ?: "Libreria"
                queueArtworkPath = controllerState?.queueArtworkPath
                    ?: artPath
                    ?: liveQueue.firstOrNull { !it.artworkPath.isNullOrBlank() }?.artworkPath
                currentUri = currentSong?.documentUri
            } else {
                val restored = withContext(Dispatchers.IO) {
                    NeonPlaybackHelper.resolveSavedQueue(context)
                }
                queueSongs = restored.queue
                queueType = restored.queueType
                queueTitle = restored.queueTitle
                queueArtworkPath = restored.queueArtworkPath ?: artPath
                currentUri = currentSong?.documentUri ?: restored.currentUri
            }

            val queueSlice = sliceQueueAroundCurrent(
                queue = queueSongs,
                currentUri = currentUri,
                maxItems = MAX_INLINE_LIST_ITEMS,
            )

            val assets = resolveDynamicAssets(
                context = context,
                artPath = artPath,
                contextArtPath = queueArtworkPath,
                visibleSongs = queueSlice.items,
                isPlaying = isPlaying,
            )

            for (appWidgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                val views = buildResponsiveRemoteViews(
                    context = context,
                    appWidgetId = appWidgetId,
                    options = options,
                    title = title,
                    artist = artist,
                    queueType = queueType,
                    queueTitle = queueTitle,
                    totalQueueCount = queueSongs.size,
                    queueSlice = queueSlice,
                    currentUri = currentUri,
                    isPlaying = isPlaying,
                    assets = assets,
                )
                runCatching {
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            }

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                runCatching {
                    appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_song_list)
                }
            }
        }

        private fun sliceQueueAroundCurrent(
            queue: List<SongEntity>,
            currentUri: String?,
            maxItems: Int,
        ): WidgetQueueSlice {
            if (queue.isEmpty()) return WidgetQueueSlice(0, emptyList())
            if (queue.size <= maxItems) return WidgetQueueSlice(0, queue)
            val currentIdx = currentUri?.let { uri ->
                queue.indexOfFirst { it.documentUri == uri }
            }?.takeIf { it >= 0 } ?: 0
            val start = (currentIdx - 2)
                .coerceAtLeast(0)
                .coerceAtMost(queue.size - maxItems)
            return WidgetQueueSlice(
                startIndex = start,
                items = queue.subList(start, start + maxItems),
            )
        }

        private suspend fun resolveDynamicAssets(
            context: Context,
            artPath: String?,
            contextArtPath: String?,
            visibleSongs: List<SongEntity>,
            isPlaying: Boolean,
        ): RenderedWidgetAssets = withContext(Dispatchers.IO) {
            val palette = WidgetThemeRenderer.resolveSystemPalette(context)
            val distinctPaths = visibleSongs
                .mapNotNull { it.artworkPath?.takeIf(String::isNotBlank) }
                .distinct()
                .take(MAX_DISTINCT_ROW_COVERS)
            val pathsKey = distinctPaths.joinToString(",")
            val cacheKey = "${palette.signatureKey}|$isPlaying|${artPath.orEmpty()}|${contextArtPath.orEmpty()}|$pathsKey"

            val existing = cachedAssets
            if (existing != null && existing.cacheKey == cacheKey && !existing.largeBg.isRecycled) {
                return@withContext existing
            }

            val rawArtwork = if (!artPath.isNullOrBlank()) {
                NeonPlaybackHelper.loadSquareArtworkUncached(
                    context = context,
                    artworkPath = artPath,
                    sizePx = 160,
                )
            } else {
                null
            }

            val rawContextArt = when {
                contextArtPath.isNullOrBlank() -> rawArtwork
                contextArtPath == artPath -> rawArtwork
                else -> NeonPlaybackHelper.loadSquareArtworkUncached(
                    context = context,
                    artworkPath = contextArtPath,
                    sizePx = 96,
                ) ?: rawArtwork
            }

            val compactBg = WidgetThemeRenderer.drawMarbleNeonPanelBitmap(
                widthPx = 220,
                heightPx = 68,
                cornerRadiusPx = 15f,
                palette = palette,
                isPlaying = isPlaying,
            )
            val mediumBg = WidgetThemeRenderer.drawMarbleNeonPanelBitmap(
                widthPx = 200,
                heightPx = 160,
                cornerRadiusPx = 16f,
                palette = palette,
                isPlaying = isPlaying,
            )
            val largeBg = WidgetThemeRenderer.drawMarbleNeonPanelBitmap(
                widthPx = 200,
                heightPx = 310,
                cornerRadiusPx = 14f,
                palette = palette,
                isPlaying = isPlaying,
            )
            val playBtnBg = WidgetThemeRenderer.drawNeonPlayButtonBitmap(
                sizePx = 64,
                palette = palette,
                isPlaying = isPlaying,
            )
            val circleBtnBg = WidgetThemeRenderer.drawGlassCircleButtonBitmap(
                sizePx = 44,
                palette = palette,
            )
            val expandedArtwork = WidgetThemeRenderer.drawArtworkWithNeonFrame(
                artworkBitmap = rawArtwork,
                sizePx = 128,
                cornerRadiusPx = 20f,
                palette = palette,
                isPlaying = isPlaying,
            )
            val compactArtwork = WidgetThemeRenderer.drawRowThumbnailBitmap(
                artworkBitmap = rawArtwork,
                sizePx = 96,
                cornerRadiusPx = 16f,
                palette = palette,
                isCurrent = isPlaying,
            )
            val contextArtwork = WidgetThemeRenderer.drawRowThumbnailBitmap(
                artworkBitmap = rawContextArt,
                sizePx = 64,
                cornerRadiusPx = 12f,
                palette = palette,
                isCurrent = true,
            )
            val defaultRowThumb = WidgetThemeRenderer.drawRowThumbnailBitmap(
                artworkBitmap = null,
                sizePx = 56,
                cornerRadiusPx = 10f,
                palette = palette,
                isCurrent = false,
            )

            val rowThumbs = LinkedHashMap<String, Bitmap>(distinctPaths.size)
            for (path in distinctPaths) {
                val rawRow = when (path) {
                    artPath -> rawArtwork
                    contextArtPath -> rawContextArt
                    else -> NeonPlaybackHelper.loadSquareArtworkUncached(
                        context = context,
                        artworkPath = path,
                        sizePx = 56,
                    )
                }
                if (rawRow != null) {
                    rowThumbs[path] = WidgetThemeRenderer.drawRowThumbnailBitmap(
                        artworkBitmap = rawRow,
                        sizePx = 56,
                        cornerRadiusPx = 10f,
                        palette = palette,
                        isCurrent = false,
                    )
                }
            }

            RenderedWidgetAssets(
                cacheKey = cacheKey,
                palette = palette,
                compactBg = compactBg,
                mediumBg = mediumBg,
                largeBg = largeBg,
                playBtnBg = playBtnBg,
                circleBtnBg = circleBtnBg,
                expandedArtwork = expandedArtwork,
                compactArtwork = compactArtwork,
                contextArtwork = contextArtwork,
                defaultRowThumb = defaultRowThumb,
                rowThumbsByPath = rowThumbs,
            ).also { cachedAssets = it }
        }

        private fun buildResponsiveRemoteViews(
            context: Context,
            appWidgetId: Int,
            options: Bundle?,
            title: String,
            artist: String,
            queueType: String,
            queueTitle: String,
            totalQueueCount: Int,
            queueSlice: WidgetQueueSlice,
            currentUri: String?,
            isPlaying: Boolean,
            assets: RenderedWidgetAssets,
        ): RemoteViews {
            val compactNarrow = buildCompactRemoteViews(
                context = context,
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                assets = assets,
                showText = false,
            )
            val compactWide = buildCompactRemoteViews(
                context = context,
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                assets = assets,
                showText = true,
            )
            val mediumCompact = buildMediumRemoteViews(
                context = context,
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                assets = assets,
                artworkSizeDp = 56f,
            )
            val mediumTall = buildMediumRemoteViews(
                context = context,
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                assets = assets,
                artworkSizeDp = 112f,
            )
            val large = buildLargeRemoteViews(
                context = context,
                appWidgetId = appWidgetId,
                title = title,
                artist = artist,
                queueType = queueType,
                queueTitle = queueTitle,
                totalQueueCount = totalQueueCount,
                queueSlice = queueSlice,
                currentUri = currentUri,
                isPlaying = isPlaying,
                assets = assets,
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val sizeMapping = mapOf(
                    SizeF(140f, 52f) to compactNarrow,
                    SizeF(255f, 52f) to compactWide,
                    SizeF(170f, 120f) to mediumCompact,
                    SizeF(185f, 220f) to mediumTall,
                    SizeF(210f, 440f) to large,
                )
                return RemoteViews(sizeMapping)
            }

            val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250) ?: 250
            val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 120) ?: 120
            return when {
                minH >= 440 && minW >= 210 -> large
                minH >= 220 && minW >= 180 -> mediumTall
                minH >= 120 && minW >= 165 -> mediumCompact
                minW >= 255 -> compactWide
                else -> compactNarrow
            }
        }

        private fun buildCompactRemoteViews(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            assets: RenderedWidgetAssets,
            showText: Boolean,
        ): RemoteViews {
            return RemoteViews(context.packageName, R.layout.widget_neonmix_compact).apply {
                setImageViewBitmap(R.id.widget_bg_layer, assets.compactBg)
                setImageViewBitmap(R.id.widget_artwork, assets.compactArtwork)
                setViewVisibility(
                    R.id.widget_compact_text_group,
                    if (showText) View.VISIBLE else View.GONE,
                )
                setViewVisibility(
                    R.id.widget_compact_spacer,
                    if (showText) View.GONE else View.VISIBLE,
                )
                bindCommonControls(
                    context = context,
                    rv = this,
                    title = title,
                    artist = artist,
                    isPlaying = isPlaying,
                    assets = assets,
                )
            }
        }

        private fun buildMediumRemoteViews(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            assets: RenderedWidgetAssets,
            artworkSizeDp: Float,
        ): RemoteViews {
            return RemoteViews(context.packageName, R.layout.widget_neonmix_expanded).apply {
                setImageViewBitmap(R.id.widget_bg_layer, assets.mediumBg)
                setImageViewBitmap(R.id.widget_artwork, assets.expandedArtwork)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setViewLayoutWidth(R.id.widget_artwork, artworkSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                    setViewLayoutHeight(R.id.widget_artwork, artworkSizeDp, TypedValue.COMPLEX_UNIT_DIP)
                }
                bindCommonControls(
                    context = context,
                    rv = this,
                    title = title,
                    artist = artist,
                    isPlaying = isPlaying,
                    assets = assets,
                )
            }
        }

        private fun buildLargeRemoteViews(
            context: Context,
            appWidgetId: Int,
            title: String,
            artist: String,
            queueType: String,
            queueTitle: String,
            totalQueueCount: Int,
            queueSlice: WidgetQueueSlice,
            currentUri: String?,
            isPlaying: Boolean,
            assets: RenderedWidgetAssets,
        ): RemoteViews {
            return RemoteViews(context.packageName, R.layout.widget_neonmix_large).apply {
                val palette = assets.palette
                setImageViewBitmap(R.id.widget_bg_layer, assets.largeBg)
                setImageViewBitmap(R.id.widget_artwork, assets.expandedArtwork)

                val contextBgRes = if (palette.isDark) {
                    R.drawable.widget_context_banner_bg_dark
                } else {
                    R.drawable.widget_context_banner_bg_light
                }
                setInt(R.id.widget_context_card, "setBackgroundResource", contextBgRes)
                setImageViewBitmap(R.id.widget_context_art, assets.contextArtwork)

                val formattedType = queueType.uppercase(Locale.getDefault())
                setTextViewText(
                    R.id.widget_context_badge,
                    context.getString(R.string.widget_context_eyebrow, formattedType),
                )
                setTextColor(R.id.widget_context_badge, palette.primary)

                val queueLabel = when {
                    queueTitle.isNotBlank() && totalQueueCount > 0 ->
                        context.getString(R.string.widget_queue_title_count, queueTitle, totalQueueCount)
                    totalQueueCount > 0 ->
                        context.getString(R.string.widget_queue_count, totalQueueCount)
                    queueTitle.isNotBlank() ->
                        queueTitle
                    else ->
                        context.getString(R.string.widget_queue_header)
                }
                setTextViewText(R.id.widget_queue_label, queueLabel)
                setTextColor(R.id.widget_queue_label, palette.onSurface)
                setTextColor(R.id.widget_empty_list, palette.onSurfaceVariant)

                bindCommonControls(
                    context = context,
                    rv = this,
                    title = title,
                    artist = artist,
                    isPlaying = isPlaying,
                    assets = assets,
                )

                val rowTemplateIntent = Intent(context, NeonMixWidgetProvider::class.java).apply {
                    action = ACTION_PLAY_SONG
                }
                val mutableFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val rowTemplatePending = PendingIntent.getBroadcast(
                    context,
                    300 + appWidgetId,
                    rowTemplateIntent,
                    mutableFlags,
                )
                setPendingIntentTemplate(R.id.widget_song_list, rowTemplatePending)
                setEmptyView(R.id.widget_song_list, R.id.widget_empty_list)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val itemsBuilder = RemoteViews.RemoteCollectionItems.Builder()
                        .setHasStableIds(true)
                        .setViewTypeCount(1)

                    queueSlice.items.forEachIndexed { offset, song ->
                        val isCurrent = currentUri != null && song.documentUri == currentUri
                        val thumb = assets.rowThumbsByPath[song.artworkPath] ?: assets.defaultRowThumb
                        val rowRv = buildWidgetSongRowRemoteViews(
                            context = context,
                            song = song,
                            positionNumber = queueSlice.startIndex + offset + 1,
                            isCurrent = isCurrent,
                            isPlaying = isPlaying,
                            palette = palette,
                            rowThumbnail = thumb,
                        )
                        itemsBuilder.addItem(song.documentUri.hashCode().toLong(), rowRv)
                    }
                    setRemoteAdapter(R.id.widget_song_list, itemsBuilder.build())
                } else {
                    val serviceIntent = Intent(context, NeonMixWidgetListService::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
                    }
                    @Suppress("DEPRECATION")
                    setRemoteAdapter(R.id.widget_song_list, serviceIntent)
                }
            }
        }

        private fun bindCommonControls(
            context: Context,
            rv: RemoteViews,
            title: String,
            artist: String,
            isPlaying: Boolean,
            assets: RenderedWidgetAssets,
        ) {
            val palette = assets.palette

            rv.setTextViewText(R.id.widget_title, title)
            rv.setTextColor(R.id.widget_title, palette.onSurface)

            rv.setTextViewText(R.id.widget_artist, artist)
            rv.setTextColor(R.id.widget_artist, palette.onSurfaceVariant)

            rv.setImageViewBitmap(R.id.widget_btn_play_bg, assets.playBtnBg)
            rv.setImageViewBitmap(R.id.widget_btn_prev_bg, assets.circleBtnBg)
            rv.setImageViewBitmap(R.id.widget_btn_next_bg, assets.circleBtnBg)

            rv.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
            )
            rv.setInt(R.id.widget_btn_play_pause, "setColorFilter", palette.onPrimary)
            rv.setInt(R.id.widget_btn_prev, "setColorFilter", palette.onSurface)
            rv.setInt(R.id.widget_btn_next, "setColorFilter", palette.onSurface)

            rv.setContentDescription(
                R.id.widget_btn_play_pause,
                context.getString(if (isPlaying) R.string.pause else R.string.play),
            )

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                200,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            rv.setOnClickPendingIntent(R.id.widget_artwork, openAppPending)
            rv.setOnClickPendingIntent(R.id.widget_root, openAppPending)

            rv.setOnClickPendingIntent(
                R.id.widget_btn_prev,
                widgetActionPendingIntent(context, ACTION_PREV, 201),
            )
            rv.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                widgetActionPendingIntent(context, ACTION_PLAY_PAUSE, 202),
            )
            rv.setOnClickPendingIntent(
                R.id.widget_btn_next,
                widgetActionPendingIntent(context, ACTION_NEXT, 203),
            )
        }

        private fun widgetActionPendingIntent(
            context: Context,
            action: String,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, NeonMixWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
