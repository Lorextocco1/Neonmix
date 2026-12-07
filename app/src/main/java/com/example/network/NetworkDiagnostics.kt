package com.example.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.example.logging.NeonWeatherLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.Request
import java.net.InetAddress
import kotlin.system.measureTimeMillis

enum class DiagnosticStatus {
    PASS,
    WARN,
    FAIL,
}

@Immutable
data class DiagnosticCheck(
    val id: String,
    val title: String,
    val detail: String,
    val status: DiagnosticStatus,
    val latencyMs: Long? = null,
)

@Immutable
data class NetworkDiagnosticReport(
    val checkedAtMs: Long,
    val overallOk: Boolean,
    val isAppFirewallBlock: Boolean = false,
    val summary: String,
    val checks: List<DiagnosticCheck>,
)

object NetworkDiagnostics {

    suspend fun run(context: Context): NetworkDiagnosticReport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        ResilientNetworkClient.init(appCtx)
        ResilientNetworkClient.clearDnsCache()
        NeonWeatherLog.log("DIAG", "RUN_START", "Avvio diagnostica completa rete & NewPipe")

        val checks = mutableListOf<DiagnosticCheck>()
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager

        // 1. OS activeNetwork vs validated fallback network + OEM/policy restrictions
        val activeNetwork = cm?.activeNetwork
        val boundNetwork = runCatching { cm?.boundNetworkForProcess }.getOrNull()
        val bestNetwork = ResilientNetworkClient.resolveBestNetwork()
        val inspectedNetwork = activeNetwork ?: boundNetwork ?: bestNetwork

        val caps = inspectedNetwork?.let { cm?.getNetworkCapabilities(it) }
        val linkProps = inspectedNetwork?.let { cm?.getLinkProperties(it) }
        val dnsServers = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()

        val hasInternetPerm = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.INTERNET,
        ) == PackageManager.PERMISSION_GRANTED
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val notSuspended = if (caps == null) {
            false
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        } else {
            true
        }
        val transportLabel = when {
            caps == null -> "Nessuna rete"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Dati mobili"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Rete attiva"
        }

        @Suppress("DEPRECATION")
        val allNetworks = runCatching { cm?.allNetworks?.toList().orEmpty() }.getOrDefault(emptyList())
        val hasVpnTransport = allNetworks.any { net ->
            cm?.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
        val networkSummary = allNetworks.joinToString(",") { net ->
            val c = cm?.getNetworkCapabilities(net)
            val tag = when {
                c == null -> "?"
                c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELL"
                else -> "OTH"
            }
            val v = if (c?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) "V" else "-"
            "$net:$tag/$v"
        }
        val bgRestrictStatus = runCatching { cm?.restrictBackgroundStatus }.getOrNull()
        val dataSaverEnabled = bgRestrictStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        val powerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val batteryIgnored = runCatching {
            pm?.isIgnoringBatteryOptimizations(appCtx.packageName) == true
        }.getOrDefault(false)

        val osStatus = when {
            activeNetwork != null && hasInternet && isValidated && notSuspended -> DiagnosticStatus.PASS
            bestNetwork != null && hasInternet -> DiagnosticStatus.WARN
            else -> DiagnosticStatus.FAIL
        }
        val dnsListText = if (dnsServers.isNotEmpty()) {
            "DNS: ${dnsServers.take(2).joinToString(", ")}"
        } else {
            "Nessun DNS"
        }
        val osDetail = buildString {
            append(
                when {
                    activeNetwork != null && isValidated -> "activeNetwork OK"
                    bestNetwork != null -> "activeNetwork=null (rete fallback $bestNetwork, bindProcess=negato)"
                    hasInternet -> "Rete non validata"
                    else -> "Offline (reti=${allNetworks.size})"
                },
            )
            append(" · ").append(dnsListText)
            if (hasVpnTransport) append(" · VPN attiva")
            if (dataSaverEnabled) append(" · Risparmio dati attivo")
            if (powerSave) append(" · Risparmio batteria")
        }
        checks += DiagnosticCheck(
            id = "os_network",
            title = "Rete dispositivo ($transportLabel)",
            detail = osDetail,
            status = osStatus,
        )
        NeonWeatherLog.log(
            "DIAG",
            "CHECK_OS",
            "$transportLabel | permInternet=$hasInternetPerm bgRestrict=$bgRestrictStatus " +
                "powerSave=$powerSave batteryIgnored=$batteryIgnored vpn=$hasVpnTransport " +
                "nets=[$networkSummary] | $osDetail",
        )

        // 2. Raw TCP socket checks (default vs network-bound) to isolate OEM/eBPF UID block
        val defaultTcp = ResilientNetworkClient.probeTcpConnect(useBoundNetwork = false)
        val boundTcp = ResilientNetworkClient.probeTcpConnect(useBoundNetwork = true)
        val tcpOk = defaultTcp.ok || boundTcp.ok
        val tcpDetail = if (tcpOk) {
            listOfNotNull(
                defaultTcp.detail.takeIf { defaultTcp.ok },
                boundTcp.detail.takeIf { boundTcp.ok },
            ).joinToString(" · ")
        } else {
            "Default: ${defaultTcp.detail} | Bound: ${boundTcp.detail}"
        }
        checks += DiagnosticCheck(
            id = "tcp_socket",
            title = "Socket TCP diretto (8.8.8.8:443)",
            detail = tcpDetail,
            status = if (tcpOk) DiagnosticStatus.PASS else DiagnosticStatus.FAIL,
            latencyMs = minOf(defaultTcp.latencyMs, boundTcp.latencyMs),
        )
        NeonWeatherLog.log(
            "DIAG",
            "CHECK_SOCKET",
            "defaultOk=${defaultTcp.ok}(${defaultTcp.latencyMs}ms:${defaultTcp.detail}) " +
                "boundOk=${boundTcp.ok}(${boundTcp.latencyMs}ms:${boundTcp.detail})",
        )

        // 3. System DNS + Network.getAllByName check
        var systemDnsOk = false
        var systemDnsError: String? = null
        var systemIps: List<InetAddress> = emptyList()
        val systemDnsLatency = measureTimeMillis {
            runCatching {
                Dns.SYSTEM.lookup("www.youtube.com")
            }.onSuccess { ips ->
                systemIps = ips
                systemDnsOk = ips.isNotEmpty()
            }.onFailure { err ->
                systemDnsError = "${err.javaClass.simpleName}: ${err.localizedMessage ?: "errore"}"
                if (bestNetwork != null) {
                    runCatching {
                        bestNetwork.getAllByName("www.youtube.com").toList()
                    }.onSuccess { netIps ->
                        if (netIps.isNotEmpty()) {
                            systemIps = netIps
                            systemDnsOk = true
                        }
                    }.onFailure { netErr ->
                        systemDnsError = "$systemDnsError | net=$netErr"
                    }
                }
            }
        }
        val dnsCheckDetail = if (systemDnsOk) {
            "Risolto (${systemIps.firstOrNull()?.hostAddress ?: "OK"})"
        } else {
            systemDnsError ?: "nessun indirizzo"
        }
        checks += DiagnosticCheck(
            id = "system_dns",
            title = "DNS di sistema",
            detail = dnsCheckDetail,
            status = if (systemDnsOk) DiagnosticStatus.PASS else DiagnosticStatus.WARN,
            latencyMs = systemDnsLatency,
        )
        NeonWeatherLog.log("DIAG", "CHECK_DNS", "${systemDnsLatency}ms | ok=$systemDnsOk | $dnsCheckDetail")

        // 4. DoH fallback probe
        var dohProbe = DohProbeResult(emptyList(), 120L, null)
        val dohLatency = measureTimeMillis {
            dohProbe = ResilientNetworkClient.resolveViaDnsOverHttpsDetailed("www.youtube.com")
        }
        val dohOk = dohProbe.addresses.isNotEmpty()
        val dohDetail = if (dohOk) {
            "Attivo (${dohProbe.addresses.firstOrNull()?.hostAddress ?: "OK"})"
        } else {
            dohProbe.lastError ?: "DoH non raggiungibile"
        }
        checks += DiagnosticCheck(
            id = "doh_dns",
            title = "Risoluzione DoH (8.8.8.8 / 1.1.1.1)",
            detail = dohDetail,
            status = when {
                dohOk -> DiagnosticStatus.PASS
                systemDnsOk -> DiagnosticStatus.WARN
                else -> DiagnosticStatus.FAIL
            },
            latencyMs = dohLatency,
        )
        NeonWeatherLog.log("DIAG", "CHECK_DOH", "${dohLatency}ms | ok=$dohOk | $dohDetail")

        // 5. Direct HTTPS reachability for NewPipe source
        var sourceCode = -1
        var sourceError: String? = null
        val sourceLatency = measureTimeMillis {
            runCatching {
                val req = Request.Builder()
                    .url("https://www.youtube.com/generate_204")
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                    )
                    .get()
                    .build()
                ResilientNetworkClient.sharedOkHttpClient.newCall(req).execute().use { resp ->
                    sourceCode = resp.code
                }
            }.onFailure { err ->
                sourceError = "${err.javaClass.simpleName}: ${err.localizedMessage ?: "connessione fallita"}"
            }
        }
        val sourceReachable = sourceCode in 200..399
        val sourceDetail = if (sourceReachable) {
            "HTTPS raggiungibile (HTTP $sourceCode)"
        } else {
            sourceError ?: "Risposta HTTP $sourceCode"
        }
        checks += DiagnosticCheck(
            id = "newpipe_source",
            title = "Connessione fonte NewPipe",
            detail = sourceDetail,
            status = if (sourceReachable) DiagnosticStatus.PASS else DiagnosticStatus.FAIL,
            latencyMs = sourceLatency,
        )
        NeonWeatherLog.log("DIAG", "CHECK_SOURCE", "${sourceLatency}ms | ok=$sourceReachable | $sourceDetail")

        // 6. Image CDN reachability (avatars/thumbnails)
        var cdnCode = -1
        var cdnError: String? = null
        val cdnLatency = measureTimeMillis {
            runCatching {
                val req = Request.Builder()
                    .url("https://i.ytimg.com/generate_204")
                    .get()
                    .build()
                ResilientNetworkClient.sharedOkHttpClient.newCall(req).execute().use { resp ->
                    cdnCode = resp.code
                }
            }.onFailure { err ->
                cdnError = "${err.javaClass.simpleName}: ${err.localizedMessage ?: "connessione fallita"}"
            }
        }
        val cdnReachable = cdnCode in 200..499
        val cdnDetail = if (cdnReachable) {
            "Server icone raggiungibile (HTTP $cdnCode)"
        } else {
            cdnError ?: "CDN non raggiungibile"
        }
        checks += DiagnosticCheck(
            id = "cdn_icons",
            title = "Download miniature (CDN immagini)",
            detail = cdnDetail,
            status = if (cdnReachable) DiagnosticStatus.PASS else DiagnosticStatus.FAIL,
            latencyMs = cdnLatency,
        )
        NeonWeatherLog.log("DIAG", "CHECK_CDN", "${cdnLatency}ms | ok=$cdnReachable | $cdnDetail")

        val allErrorStrings = listOfNotNull(
            defaultTcp.detail,
            boundTcp.detail,
            dohProbe.lastError,
            sourceError,
            cdnError,
        ).joinToString(" ")
        val socketBlockedByPolicy = !tcpOk && (
            allErrorStrings.contains("ECONNREFUSED", ignoreCase = true) ||
                allErrorStrings.contains("EPERM", ignoreCase = true) ||
                allErrorStrings.contains("EACCES", ignoreCase = true) ||
                allErrorStrings.contains("Operation not permitted", ignoreCase = true)
            )
        val isPerAppFirewallBlock = activeNetwork == null && bestNetwork != null &&
            (socketBlockedByPolicy || (!sourceReachable && !dohOk))

        val overallOk = sourceReachable && cdnReachable && (systemDnsOk || dohOk)
        val summary = when {
            overallOk && activeNetwork != null && systemDnsOk ->
                "Rete diretta attiva e pronta per NewPipe Extractor"
            overallOk && activeNetwork == null ->
                "Rete attiva tramite routing fallback · NewPipe pronto"
            overallOk ->
                "Rete attiva tramite DNS DoH · NewPipe Extractor pronto"
            isPerAppFirewallBlock ->
                "Accesso rete bloccato per NeonMix dal sistema/firewall (socket ECONNREFUSED). Apri Impostazioni rete app o usa la Modalità Browser."
            !hasInternet ->
                "Dispositivo offline: attiva Wi-Fi o dati mobili"
            !systemDnsOk && !dohOk ->
                "DNS bloccato sul dispositivo: controlla VPN o DNS privato"
            else ->
                "Connessione verso la fonte NewPipe bloccata o scaduta"
        }

        NeonWeatherLog.log(
            "DIAG",
            "RUN_END",
            "overallOk=$overallOk firewallBlock=$isPerAppFirewallBlock summary=\"$summary\"",
            flushPublicNow = true,
        )

        NetworkDiagnosticReport(
            checkedAtMs = System.currentTimeMillis(),
            overallOk = overallOk,
            isAppFirewallBlock = isPerAppFirewallBlock,
            summary = summary,
            checks = checks,
        )
    }
}
