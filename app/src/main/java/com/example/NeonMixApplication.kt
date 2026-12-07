package com.example

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.remote.NewPipeInterpreter
import com.example.logging.NeonWeatherLog
import com.example.network.ResilientNetworkClient
import com.example.player.NeonPlaybackService
import com.example.player.NeonPlayerController
import com.example.widget.NeonMixWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class NeonMixApplication : Application(), ImageLoaderFactory {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val playerController: NeonPlayerController by lazy {
        NeonPlayerController(
            context = this,
            scope = applicationScope,
        ).apply {
            setOnStateChangedListener { playbackState ->
                NeonPlaybackService.syncFromPlaybackState(this@NeonMixApplication, playbackState)
                NeonMixWidgetProvider.updateAllWidgets(this@NeonMixApplication)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        NeonWeatherLog.init(this)
        ResilientNetworkClient.init(this)
        NewPipeInterpreter.ensureInitialized()
        // Initialize singleton player controller and refresh any active widgets
        playerController
        NeonMixWidgetProvider.updateAllWidgets(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        NeonMixWidgetProvider.updateAllWidgets(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { ResilientNetworkClient.sharedOkHttpClient }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizeBytes(48L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .crossfade(false)
            .build()
    }
}
