package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.compose.runtime.Immutable
import com.example.logging.NeonWeatherLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

enum class NetworkTransport {
    NONE,
    WIFI,
    CELLULAR,
    ETHERNET,
    OTHER,
}

@Immutable
data class ConnectivityState(
    val isOnline: Boolean = false,
    val isConnecting: Boolean = false,
    val isAppNetworkBlocked: Boolean = false,
    val transport: NetworkTransport = NetworkTransport.NONE,
    val hasWifi: Boolean = false,
    val hasCellular: Boolean = false,
    val isValidated: Boolean = false,
    val isMetered: Boolean = false,
    val hasActiveDefaultNetwork: Boolean = false,
    val hasProcessBoundFallback: Boolean = false,
)

class NetworkConnectivityTracker(context: Context) {

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val trackedNetworks = ConcurrentHashMap<Network, NetworkCapabilities>()

    @Volatile
    private var defaultNetwork: Network? = null

    @Volatile
    private var defaultCapabilities: NetworkCapabilities? = null

    @Volatile
    private var lastLoggedFallbackBind: Pair<String?, Boolean>? = null

    private val started = AtomicBoolean(false)

    private val _state = MutableStateFlow(evaluateCurrentState(logTransition = false))
    val state: StateFlow<ConnectivityState> = _state.asStateFlow()

    private val transportRequest: NetworkRequest = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        .build()

    private val defaultNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            defaultNetwork = network
            defaultCapabilities = connectivityManager?.getNetworkCapabilities(network)
            defaultCapabilities?.let { trackedNetworks[network] = it }
            NeonWeatherLog.log("NET", "DEFAULT_AVAILABLE", "net=$network")
            emitState()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            defaultNetwork = network
            defaultCapabilities = networkCapabilities
            trackedNetworks[network] = networkCapabilities
            emitState()
        }

        override fun onLost(network: Network) {
            if (defaultNetwork == network) {
                defaultNetwork = null
                defaultCapabilities = null
            }
            trackedNetworks.remove(network)
            NeonWeatherLog.log("NET", "DEFAULT_LOST", "net=$network")
            emitState()
        }

        override fun onUnavailable() {
            defaultNetwork = null
            defaultCapabilities = null
            NeonWeatherLog.log("NET", "DEFAULT_UNAVAILABLE", "activeNetwork=null")
            emitState()
        }
    }

    private val transportNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            connectivityManager?.getNetworkCapabilities(network)?.let { caps ->
                trackedNetworks[network] = caps
            }
            NeonWeatherLog.log("NET", "TRANSPORT_AVAILABLE", "net=$network")
            emitState()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            trackedNetworks[network] = networkCapabilities
            if (defaultNetwork == network) {
                defaultCapabilities = networkCapabilities
            }
            emitState()
        }

        override fun onLost(network: Network) {
            trackedNetworks.remove(network)
            if (defaultNetwork == network) {
                defaultNetwork = null
                defaultCapabilities = null
            }
            NeonWeatherLog.log("NET", "TRANSPORT_LOST", "net=$network")
            emitState()
        }
    }

    fun start() {
        ResilientNetworkClient.init(appContext)
        val cm = connectivityManager ?: return
        if (!started.compareAndSet(false, true)) {
            refreshNow()
            return
        }
        runCatching {
            cm.registerDefaultNetworkCallback(defaultNetworkCallback)
        }.onFailure { err ->
            NeonWeatherLog.log("NET", "REGISTER_DEFAULT_ERR", error = err)
        }
        runCatching {
            cm.registerNetworkCallback(transportRequest, transportNetworkCallback)
        }.onFailure { err ->
            NeonWeatherLog.log("NET", "REGISTER_TRANSPORT_ERR", error = err)
        }
        refreshNow()
    }

    fun stop() {
        val cm = connectivityManager ?: return
        if (!started.compareAndSet(true, false)) return
        runCatching { cm.unregisterNetworkCallback(defaultNetworkCallback) }
        runCatching { cm.unregisterNetworkCallback(transportNetworkCallback) }
        trackedNetworks.clear()
        defaultNetwork = null
        defaultCapabilities = null
        lastLoggedFallbackBind = null
        ResilientNetworkClient.updateFallbackNetwork(null)
    }

    fun refreshNow(): ConnectivityState {
        val evaluated = evaluateCurrentState(logTransition = true)
        _state.value = evaluated
        return evaluated
    }

    private fun emitState() {
        val evaluated = evaluateCurrentState(logTransition = true)
        _state.value = evaluated
    }

    private fun evaluateCurrentState(logTransition: Boolean): ConnectivityState {
        val cm = connectivityManager ?: return ConnectivityState()

        val systemDefault = cm.activeNetwork
        val systemDefaultCaps = systemDefault?.let { cm.getNetworkCapabilities(it) }
        if (systemDefault != null && systemDefaultCaps != null) {
            defaultNetwork = systemDefault
            defaultCapabilities = systemDefaultCaps
            trackedNetworks[systemDefault] = systemDefaultCaps
        }

        val activeCaps = systemDefaultCaps ?: defaultCapabilities

        var hasWifi = false
        var hasCellular = false
        var bestValidatedNetwork: Network? = null
        var bestValidatedScore = -1
        var validatedFallbackCaps: NetworkCapabilities? = null
        var internetFallbackCaps: NetworkCapabilities? = null

        for ((network, cachedCaps) in trackedNetworks) {
            val liveCaps = cm.getNetworkCapabilities(network) ?: cachedCaps
            val hasInternet = liveCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val notSuspended = isNotSuspended(liveCaps)
            if (hasInternet && notSuspended) {
                val isWifi = liveCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val isCell = liveCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                val isEth = liveCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                if (isWifi) hasWifi = true
                if (isCell) hasCellular = true
                if (liveCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    val score = when {
                        isEth -> 3
                        isWifi -> 2
                        isCell -> 1
                        else -> 0
                    }
                    if (score > bestValidatedScore) {
                        bestValidatedScore = score
                        bestValidatedNetwork = network
                        validatedFallbackCaps = liveCaps
                    }
                } else if (internetFallbackCaps == null) {
                    internetFallbackCaps = liveCaps
                }
            }
        }

        // Keep ResilientNetworkClient aware of any validated transport network even if activeNetwork is null
        ResilientNetworkClient.updateFallbackNetwork(bestValidatedNetwork)

        var boundFallback = false
        if (systemDefault == null && bestValidatedNetwork != null) {
            val alreadyBound = runCatching { cm.boundNetworkForProcess }.getOrNull()
            if (alreadyBound == null) {
                boundFallback = runCatching { cm.bindProcessToNetwork(bestValidatedNetwork) }
                    .getOrDefault(false)
                val attemptKey = bestValidatedNetwork.toString() to boundFallback
                if (logTransition && lastLoggedFallbackBind != attemptKey) {
                    lastLoggedFallbackBind = attemptKey
                    NeonWeatherLog.log(
                        "NET",
                        "BIND_FALLBACK_NET",
                        "activeNetwork=null bestValidated=$bestValidatedNetwork bound=$boundFallback",
                    )
                }
            } else {
                boundFallback = true
            }
        } else if (systemDefault != null) {
            lastLoggedFallbackBind = null
            // Clear stale manual binding when OS assigns a proper default network
            val bound = runCatching { cm.boundNetworkForProcess }.getOrNull()
            if (bound != null) {
                runCatching { cm.bindProcessToNetwork(null) }
            }
        }

        val primaryCaps = when {
            activeCaps != null && isCapableOnline(activeCaps) -> activeCaps
            validatedFallbackCaps != null -> validatedFallbackCaps
            activeCaps != null -> activeCaps
            else -> internetFallbackCaps
        }

        if (primaryCaps == null) {
            val offlineState = ConnectivityState(
                isOnline = false,
                isConnecting = false,
                isAppNetworkBlocked = false,
                transport = NetworkTransport.NONE,
                hasWifi = false,
                hasCellular = false,
                isValidated = false,
                isMetered = false,
                hasActiveDefaultNetwork = systemDefault != null,
                hasProcessBoundFallback = false,
            )
            if (logTransition && _state.value != offlineState) {
                NeonWeatherLog.log("NET", "STATE_CHANGE", "offline activeNetwork=${systemDefault ?: "null"}")
            }
            return offlineState
        }

        val hasInternet = primaryCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = primaryCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val notSuspended = isNotSuspended(primaryCaps)
        val isOnline = hasInternet && isValidated && notSuspended
        val isConnecting = !isOnline && (hasInternet || hasWifi || hasCellular)
        val isAppNetworkBlocked = isOnline && systemDefault == null && !boundFallback

        if (hasInternet && notSuspended) {
            if (primaryCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) hasWifi = true
            if (primaryCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) hasCellular = true
        }

        val transport = when {
            !hasInternet && !hasWifi && !hasCellular -> NetworkTransport.NONE
            primaryCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransport.WIFI
            primaryCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransport.CELLULAR
            primaryCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransport.ETHERNET
            hasWifi -> NetworkTransport.WIFI
            hasCellular -> NetworkTransport.CELLULAR
            hasInternet -> NetworkTransport.OTHER
            else -> NetworkTransport.NONE
        }

        val isMetered = !primaryCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        val next = ConnectivityState(
            isOnline = isOnline,
            isConnecting = isConnecting,
            isAppNetworkBlocked = isAppNetworkBlocked,
            transport = transport,
            hasWifi = hasWifi,
            hasCellular = hasCellular,
            isValidated = isValidated,
            isMetered = isMetered,
            hasActiveDefaultNetwork = systemDefault != null,
            hasProcessBoundFallback = boundFallback,
        )
        if (logTransition && _state.value != next) {
            NeonWeatherLog.log(
                "NET",
                "STATE_CHANGE",
                "online=${next.isOnline} blocked=${next.isAppNetworkBlocked} transport=${next.transport} " +
                    "validated=${next.isValidated} activeDefault=${next.hasActiveDefaultNetwork} boundFallback=${next.hasProcessBoundFallback}",
            )
        }
        return next
    }

    private fun isCapableOnline(caps: NetworkCapabilities): Boolean {
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            isNotSuspended(caps)
    }

    private fun isNotSuspended(caps: NetworkCapabilities): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        } else {
            true
        }
    }
}
