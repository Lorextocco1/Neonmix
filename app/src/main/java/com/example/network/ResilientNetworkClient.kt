package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import com.example.logging.NeonWeatherLog
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.Socket
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

data class DohProbeResult(
    val addresses: List<InetAddress>,
    val ttlSec: Long,
    val lastError: String? = null,
)

object ResilientNetworkClient {

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var fallbackValidatedNetwork: Network? = null

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    fun updateFallbackNetwork(network: Network?) {
        fallbackValidatedNetwork = network
    }

    private data class CachedDnsEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long,
    )

    private val dnsCache = ConcurrentHashMap<String, CachedDnsEntry>()

    data class TcpProbeResult(
        val ok: Boolean,
        val detail: String,
        val latencyMs: Long,
    )

    private val lastDnsFailLogMs = ConcurrentHashMap<String, Pair<Long, String>>()

    fun clearDnsCache() {
        dnsCache.clear()
        lastDnsFailLogMs.clear()
    }

    fun resolveBestNetwork(): Network? {
        val ctx = appContext ?: return fallbackValidatedNetwork
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return fallbackValidatedNetwork

        cm.activeNetwork?.let { return it }
        runCatching { cm.boundNetworkForProcess }.getOrNull()?.let { return it }
        fallbackValidatedNetwork?.let { return it }

        @Suppress("DEPRECATION")
        val allNets = runCatching { cm.allNetworks }.getOrNull()
        return allNets?.firstOrNull { net ->
            val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
            val notSuspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            } else {
                true
            }
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                notSuspended
        }
    }

    fun probeTcpConnect(useBoundNetwork: Boolean): TcpProbeResult {
        val start = System.currentTimeMillis()
        val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val targetNet = if (useBoundNetwork) resolveBestNetwork() else null
        if (useBoundNetwork && targetNet == null) {
            return TcpProbeResult(false, "Nessuna rete fallback disponibile", 0L)
        }
        return runCatching {
            val factory = targetNet?.socketFactory ?: SocketFactory.getDefault()
            factory.createSocket().use { socket ->
                socket.connect(java.net.InetSocketAddress("8.8.8.8", 443), 3_500)
            }
            val elapsed = System.currentTimeMillis() - start
            TcpProbeResult(
                ok = true,
                detail = if (targetNet != null) "TCP OK su rete $targetNet" else "TCP default OK (8.8.8.8:443)",
                latencyMs = elapsed,
            )
        }.getOrElse { err ->
            val elapsed = System.currentTimeMillis() - start
            val label = "${err.javaClass.simpleName}: ${err.localizedMessage ?: "errore socket"}"
            TcpProbeResult(false, label, elapsed)
        }
    }

    // Prefers system default SocketFactory unless activeNetwork == null and a fallback network exists.
    // Always falls back to SocketFactory.getDefault() if network.socketFactory throws during createSocket().
    private val fallbackSocketFactory = object : SocketFactory() {
        private inline fun createWithFallback(crossinline block: (SocketFactory) -> Socket): Socket {
            val ctx = appContext
            val cm = ctx?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm?.activeNetwork != null) {
                return block(getDefault())
            }
            val fallbackNet = resolveBestNetwork()
            if (fallbackNet != null) {
                val boundResult = runCatching { block(fallbackNet.socketFactory) }
                if (boundResult.isSuccess) {
                    return boundResult.getOrThrow()
                }
            }
            return block(getDefault())
        }

        override fun createSocket(): Socket = createWithFallback { it.createSocket() }

        override fun createSocket(host: String?, port: Int): Socket =
            createWithFallback { it.createSocket(host, port) }

        override fun createSocket(
            host: String?,
            port: Int,
            localHost: InetAddress?,
            localPort: Int,
        ): Socket = createWithFallback { it.createSocket(host, port, localHost, localPort) }

        override fun createSocket(host: InetAddress?, port: Int): Socket =
            createWithFallback { it.createSocket(host, port) }

        override fun createSocket(
            address: InetAddress?,
            port: Int,
            localAddress: InetAddress?,
            localPort: Int,
        ): Socket = createWithFallback { it.createSocket(address, port, localAddress, localPort) }
    }

    // Dedicated IP-only DoH client (no custom DNS -> avoids recursive DNS lookups)
    private val dohBootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .socketFactory(fallbackSocketFactory)
            .retryOnConnectionFailure(true)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    val resilientDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val key = hostname.lowercase()
            val now = System.currentTimeMillis()
            dnsCache[key]?.let { cached ->
                if (now < cached.expiresAtMs && cached.addresses.isNotEmpty()) {
                    return cached.addresses
                }
            }

            // 1. Standard system DNS first (direct OS resolution)
            var systemErr: Throwable? = null
            val systemResolved = runCatching {
                Dns.SYSTEM.lookup(hostname)
            }.onFailure { systemErr = it }.getOrNull()?.takeIf { it.isNotEmpty() }
            if (systemResolved != null) {
                dnsCache[key] = CachedDnsEntry(systemResolved, now + 120_000L)
                return systemResolved
            }

            // 2. Active/Fallback validated Network resolver directly
            var netErr: Throwable? = null
            val targetNet = resolveBestNetwork()
            val networkResolved = if (targetNet != null) {
                runCatching {
                    targetNet.getAllByName(hostname).toList()
                }.onFailure { netErr = it }.getOrNull()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            if (networkResolved != null) {
                NeonWeatherLog.log(
                    "DNS",
                    "NET_RESOLVE_OK",
                    "host=$hostname ips=${networkResolved.size} (via Network=$targetNet)",
                )
                dnsCache[key] = CachedDnsEntry(networkResolved, now + 120_000L)
                return networkResolved
            }

            // 3. Fallback: direct-IP DNS-over-HTTPS (8.8.8.8 / 1.1.1.1)
            val dohProbe = resolveViaDnsOverHttpsDetailed(hostname)
            if (dohProbe.addresses.isNotEmpty()) {
                val ttlMs = (dohProbe.ttlSec.coerceIn(60L, 300L)) * 1000L
                dnsCache[key] = CachedDnsEntry(dohProbe.addresses, now + ttlMs)
                NeonWeatherLog.log(
                    "DNS",
                    "DOH_RESOLVE_OK",
                    "host=$hostname ips=${dohProbe.addresses.size}",
                )
                return dohProbe.addresses
            }

            val failSignature = "${systemErr?.message}|${dohProbe.lastError}"
            val prevLog = lastDnsFailLogMs[key]
            if (prevLog == null || now - prevLog.first > 2_500L || prevLog.second != failSignature) {
                lastDnsFailLogMs[key] = now to failSignature
                NeonWeatherLog.log(
                    "DNS",
                    "RESOLVE_FAILED",
                    "host=$hostname targetNet=$targetNet sysErr=${systemErr?.message} " +
                        "netErr=${netErr?.message} dohErr=${dohProbe.lastError}",
                )
            }
            throw UnknownHostException(
                "Impossibile risolvere \"$hostname\" (DNS: ${systemErr?.message ?: "fail"}; DoH: ${dohProbe.lastError ?: "fail"})",
            )
        }
    }

    val sharedOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(resilientDns)
            .socketFactory(fallbackSocketFactory)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    fun resolveViaDnsOverHttps(hostname: String): Pair<List<InetAddress>, Long> {
        val result = resolveViaDnsOverHttpsDetailed(hostname)
        return result.addresses to result.ttlSec
    }

    fun resolveViaDnsOverHttpsDetailed(hostname: String): DohProbeResult {
        val encodedName = runCatching {
            URLEncoder.encode(hostname, "UTF-8")
        }.getOrElse { return DohProbeResult(emptyList(), 120L, it.localizedMessage) }

        var lastError: String? = null
        val dohUrlsA = listOf(
            "https://8.8.8.8/resolve?name=$encodedName&type=A",
            "https://1.1.1.1/dns-query?name=$encodedName&type=A",
            "https://8.8.4.4/resolve?name=$encodedName&type=A",
        )
        for (url in dohUrlsA) {
            val result = queryDohEndpoint(hostname, url, expectedType = 1)
            if (result.addresses.isNotEmpty()) return result
            if (!result.lastError.isNullOrBlank()) lastError = result.lastError
        }

        val dohUrlsAAAA = listOf(
            "https://[2001:4860:4860::8888]/resolve?name=$encodedName&type=AAAA",
            "https://8.8.8.8/resolve?name=$encodedName&type=AAAA",
            "https://1.1.1.1/dns-query?name=$encodedName&type=AAAA",
        )
        for (url in dohUrlsAAAA) {
            val result = queryDohEndpoint(hostname, url, expectedType = 28)
            if (result.addresses.isNotEmpty()) return result
            if (!result.lastError.isNullOrBlank()) lastError = result.lastError
        }

        return DohProbeResult(emptyList(), 120L, lastError)
    }

    private fun queryDohEndpoint(
        hostname: String,
        url: String,
        expectedType: Int,
    ): DohProbeResult {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
                .build()
            dohBootstrapClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return DohProbeResult(emptyList(), 120L, "HTTP ${response.code}")
                }
                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) {
                    return DohProbeResult(emptyList(), 120L, "Risposta DoH vuota")
                }
                val json = JSONObject(raw)
                val answers = json.optJSONArray("Answer")
                    ?: return DohProbeResult(emptyList(), 120L, "Nessun record DNS")
                val resolved = mutableListOf<InetAddress>()
                var minTtl = 300L
                for (i in 0 until answers.length()) {
                    val obj = answers.optJSONObject(i) ?: continue
                    if (obj.optInt("type") != expectedType) continue
                    val data = obj.optString("data").trim()
                    val ttl = obj.optLong("TTL", 180L)
                    if (ttl > 0) minTtl = minOf(minTtl, ttl)
                    val address = parseNumericInetAddress(hostname, data)
                    if (address != null) {
                        resolved.add(address)
                    }
                }
                DohProbeResult(resolved, minTtl, if (resolved.isEmpty()) "Nessun IP valido" else null)
            }
        }.getOrElse { err ->
            val msg = "${err.javaClass.simpleName}: ${err.localizedMessage ?: "errore socket"}"
            DohProbeResult(emptyList(), 120L, msg)
        }
    }

    private fun parseNumericInetAddress(hostname: String, ipLiteral: String): InetAddress? {
        if (ipLiteral.isBlank()) return null
        val ipv4Parts = ipLiteral.split('.')
        if (ipv4Parts.size == 4) {
            val bytes = ByteArray(4)
            for (i in 0 until 4) {
                val octet = ipv4Parts[i].toIntOrNull() ?: return null
                if (octet !in 0..255) return null
                bytes[i] = octet.toByte()
            }
            return runCatching { InetAddress.getByAddress(hostname, bytes) }.getOrNull()
        }
        return runCatching {
            val numericAddr = InetAddress.getByName(ipLiteral)
            InetAddress.getByAddress(hostname, numericAddr.address)
        }.getOrNull()
    }
}
