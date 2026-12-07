package com.example.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.example.NeonMixApplication
import com.example.R
import com.example.data.local.SongEntity
import com.example.player.NeonPlaybackHelper
import kotlinx.coroutines.runBlocking
import java.util.Locale

class NeonMixWidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return NeonMixWidgetListFactory(applicationContext)
    }
}

internal fun buildWidgetSongRowRemoteViews(
    context: Context,
    song: SongEntity,
    positionNumber: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    palette: WidgetPalette,
    rowThumbnail: Bitmap?,
): RemoteViews {
    val rv = RemoteViews(context.packageName, R.layout.widget_song_list_item)

    val rowBgRes = when {
        isCurrent && palette.isDark -> R.drawable.widget_row_card_active_dark
        isCurrent && !palette.isDark -> R.drawable.widget_row_card_active_light
        !isCurrent && palette.isDark -> R.drawable.widget_row_card_idle_dark
        else -> R.drawable.widget_row_card_idle_light
    }
    rv.setInt(R.id.widget_row_root, "setBackgroundResource", rowBgRes)

    if (rowThumbnail != null && !rowThumbnail.isRecycled) {
        rv.setImageViewBitmap(R.id.widget_row_art, rowThumbnail)
    } else {
        rv.setImageViewResource(R.id.widget_row_art, R.drawable.ic_widget_music_note)
    }

    val indexLabel = if (isCurrent) {
        if (isPlaying) "▶ NOW" else "⏸ NOW"
    } else {
        String.format(Locale.US, "#%02d", positionNumber)
    }
    rv.setTextViewText(R.id.widget_row_index, indexLabel)
    rv.setTextColor(
        R.id.widget_row_index,
        if (isCurrent) palette.primary else palette.onSurfaceVariant,
    )

    rv.setTextViewText(R.id.widget_row_title, song.title)
    rv.setTextColor(
        R.id.widget_row_title,
        if (isCurrent) palette.primary else palette.onSurface,
    )

    rv.setTextViewText(R.id.widget_row_artist, song.artist)
    rv.setTextColor(R.id.widget_row_artist, palette.onSurfaceVariant)

    rv.setTextViewText(R.id.widget_row_duration, formatWidgetDuration(song.durationMs))
    rv.setTextColor(
        R.id.widget_row_duration,
        if (isCurrent) palette.primary else palette.onSurfaceVariant,
    )

    val fillInIntent = Intent().apply {
        putExtra(NeonMixWidgetProvider.EXTRA_SONG_URI, song.documentUri)
    }
    rv.setOnClickFillInIntent(R.id.widget_row_root, fillInIntent)

    return rv
}

private fun formatWidgetDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "--:--"
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private class NeonMixWidgetListFactory(
    private val context: Context,
) : RemoteViewsService.RemoteViewsFactory {

    private var songs: List<SongEntity> = emptyList()
    private var currentUri: String? = null
    private var isPlaying: Boolean = false
    private var palette: WidgetPalette = WidgetThemeRenderer.resolveSystemPalette(context)
    private var fallbackThumb: Bitmap? = null
    private var activeFallbackThumb: Bitmap? = null

    override fun onCreate() {
        loadSnapshot()
    }

    override fun onDataSetChanged() {
        loadSnapshot()
    }

    private fun loadSnapshot() {
        palette = WidgetThemeRenderer.resolveSystemPalette(context)
        val state = (context.applicationContext as? NeonMixApplication)
            ?.playerController
            ?.state
            ?.value

        val liveQueue = state?.queue.orEmpty()
        if (liveQueue.isNotEmpty()) {
            songs = liveQueue
            currentUri = state?.currentSong?.documentUri
            isPlaying = state?.isPlaying == true
        } else {
            val resolved = runCatching {
                runBlocking { NeonPlaybackHelper.resolveSavedQueue(context) }
            }.getOrNull()
            songs = resolved?.queue.orEmpty()
            currentUri = resolved?.currentUri ?: songs.firstOrNull()?.documentUri
            isPlaying = false
        }

        fallbackThumb = WidgetThemeRenderer.drawRowThumbnailBitmap(
            artworkBitmap = null,
            sizePx = 56,
            cornerRadiusPx = 11f,
            palette = palette,
            isCurrent = false,
        )
        activeFallbackThumb = WidgetThemeRenderer.drawRowThumbnailBitmap(
            artworkBitmap = null,
            sizePx = 56,
            cornerRadiusPx = 11f,
            palette = palette,
            isCurrent = true,
        )
    }

    override fun onDestroy() {
        songs = emptyList()
        fallbackThumb = null
        activeFallbackThumb = null
    }

    override fun getCount(): Int = songs.size

    override fun getViewAt(position: Int): RemoteViews {
        if (position !in songs.indices) {
            return RemoteViews(context.packageName, R.layout.widget_song_list_item)
        }
        val song = songs[position]
        val isCurrent = currentUri != null && song.documentUri == currentUri
        return buildWidgetSongRowRemoteViews(
            context = context,
            song = song,
            positionNumber = position + 1,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            palette = palette,
            rowThumbnail = if (isCurrent) activeFallbackThumb else fallbackThumb,
        )
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long {
        val song = songs.getOrNull(position) ?: return position.toLong()
        return song.documentUri.hashCode().toLong()
    }

    override fun hasStableIds(): Boolean = true
}
