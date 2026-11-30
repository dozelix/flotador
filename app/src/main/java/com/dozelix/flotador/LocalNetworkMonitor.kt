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

    private val _localWifiIp = MutableStateFlow(resolveCurrentWifiIpv4())
    val localWifiIp: StateFlow<String?> = _localWifiIp.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _localWifiIp.value = resolveCurrentWifiIpv4()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            _localWifiIp.value = extractIpv4(linkProperties) ?: resolveCurrentWifiIpv4()
        }

        override fun onLost(network: Network) {
            _localWifiIp.value = resolveCurrentWifiIpv4()
        }
    }

    fun start() {
        _localWifiIp.value = resolveCurrentWifiIpv4()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        try {
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            connectivityManager.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
        }
    }

    private fun resolveCurrentWifiIpv4(): String? {
        val activeNetwork = connectivityManager.activeNetwork
        if (activeNetwork != null) {
            val caps = connectivityManager.getNetworkCapabilities(activeNetwork)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                val props = connectivityManager.getLinkProperties(activeNetwork)
                extractIpv4(props)?.let { return it }
            }
        }

        // Fallback via NetworkInterface for wlan interfaces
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
