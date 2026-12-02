package com.dozelix.flotador

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

class LocalNetworkMonitor(context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _wifiNetwork = MutableStateFlow(resolveCurrentWifiNetwork())
    val wifiNetwork: StateFlow<Network?> = _wifiNetwork.asStateFlow()

    private val _localWifiIp = MutableStateFlow(resolveCurrentWifiIpv4())
    val localWifiIp: StateFlow<String?> = _localWifiIp.asStateFlow()

    private val _isInternetAvailable = MutableStateFlow(checkInternetAvailable())
    val isInternetAvailable: StateFlow<Boolean> = _isInternetAvailable.asStateFlow()

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _wifiNetwork.value = network
            _localWifiIp.value = extractIpv4(connectivityManager.getLinkProperties(network))
                ?: resolveCurrentWifiIpv4()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            _wifiNetwork.value = network
            _localWifiIp.value = extractIpv4(linkProperties) ?: resolveCurrentWifiIpv4()
        }

        override fun onLost(network: Network) {
            if (_wifiNetwork.value == network) {
                _wifiNetwork.value = resolveCurrentWifiNetwork()
            } else {
                _wifiNetwork.value = resolveCurrentWifiNetwork()
            }
            _localWifiIp.value = resolveCurrentWifiIpv4()
        }
    }

    private val internetCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _isInternetAvailable.value = checkInternetAvailable()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            _isInternetAvailable.value =
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

        override fun onLost(network: Network) {
            _isInternetAvailable.value = checkInternetAvailable()
        }
    }

    fun start() {
        _wifiNetwork.value = resolveCurrentWifiNetwork()
        _localWifiIp.value = resolveCurrentWifiIpv4()
        _isInternetAvailable.value = checkInternetAvailable()

        val wifiRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        try {
            connectivityManager.registerNetworkCallback(wifiRequest, wifiCallback)
        } catch (_: Exception) {
        }

        try {
            connectivityManager.registerDefaultNetworkCallback(internetCallback)
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            connectivityManager.unregisterNetworkCallback(wifiCallback)
        } catch (_: Exception) {
        }
        try {
            connectivityManager.unregisterNetworkCallback(internetCallback)
        } catch (_: Exception) {
        }
    }

    private fun checkInternetAvailable(): Boolean {
        val active = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    @Suppress("DEPRECATION")
    private fun resolveCurrentWifiNetwork(): Network? {
        val activeNetwork = connectivityManager.activeNetwork
        if (activeNetwork != null) {
            val caps = connectivityManager.getNetworkCapabilities(activeNetwork)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                return activeNetwork
            }
        }
        return try {
            connectivityManager.allNetworks.firstOrNull { net ->
                connectivityManager.getNetworkCapabilities(net)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveCurrentWifiIpv4(): String? {
        val wifiNet = resolveCurrentWifiNetwork()
        if (wifiNet != null) {
            extractIpv4(connectivityManager.getLinkProperties(wifiNet))?.let { return it }
        }

        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            interfaces.toList()
                .filter { it.isUp && !it.isLoopback && it.name.startsWith("wlan", ignoreCase = true) }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }

    private fun extractIpv4(linkProperties: LinkProperties?): String? {
        return linkProperties?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }
}
