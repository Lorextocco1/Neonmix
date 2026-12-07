package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.data.local.LocalChannelIconStore
import com.example.logging.NeonWeatherLog
import java.net.URLEncoder

enum class BrowserIconSource(
    val shortLabel: String,
    val subtitle: String,
) {
    INVIDIOUS("Invidious", "Ricerca diretta canali su clone YouTube"),
    ;

    fun buildSearchUrl(artistName: String, mirrorIndex: Int = 0): String {
        val cleanQuery = LocalChannelIconStore.stripArtistNoise(artistName).ifBlank { artistName }.trim()
        val encoded = runCatching { URLEncoder.encode(cleanQuery, "UTF-8") }.getOrDefault(cleanQuery)
        val base = INVIDIOUS_MIRRORS[mirrorIndex.mod(INVIDIOUS_MIRRORS.size)]
        return "$base/search?q=$encoded&type=channel"
    }

    fun mirrorCount(): Int = INVIDIOUS_MIRRORS.size

    fun currentMirrorHost(mirrorIndex: Int): String =
        INVIDIOUS_MIRRORS[mirrorIndex.mod(INVIDIOUS_MIRRORS.size)].removePrefix("https://")

    companion object {
        val INVIDIOUS_MIRRORS = listOf(
            "https://inv.nadeko.net",
            "https://invidious.nerdvpn.de",
            "https://invidious.tiekoetter.com",
            "https://yewtu.be",
        )
    }
}

fun launchExternalBrowserForSource(
    context: Context,
    source: BrowserIconSource,
    artistName: String,
    mirrorIndex: Int = 0,
) {
    val url = source.buildSearchUrl(artistName, mirrorIndex)
    NeonWeatherLog.log("BROWSER", "OPEN_EXTERNAL_${source.name}", "artist=\"$artistName\" url=$url")
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun openAppNetworkSettingsScreen(context: Context) {
    NeonWeatherLog.log("INPUT", "OPEN_APP_NETWORK_SETTINGS")
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun openInternetOrWifiPanel(context: Context) {
    NeonWeatherLog.log("INPUT", "OPEN_WIFI_INTERNET_PANEL")
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
    } else {
        Intent(Settings.ACTION_WIFI_SETTINGS)
    }.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching { context.startActivity(intent) }.isSuccess
    if (!launched) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
    }
}
