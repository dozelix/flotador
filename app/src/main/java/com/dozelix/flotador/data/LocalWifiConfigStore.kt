package com.dozelix.flotador.data

import android.content.Context
import com.dozelix.flotador.NivelServer

data class LocalWifiConfig(
    val ssid: String = DEFAULT_SSID,
    val hostOverride: String = DEFAULT_HOST,
    val useCustomHost: Boolean = false,
    val port: Int = NivelServer.DEFAULT_PORT
) {
    companion object {
        const val DEFAULT_SSID = "TU_RED"
        const val DEFAULT_HOST = "192.168.1.50"
        const val DEFAULT_PORT = NivelServer.DEFAULT_PORT
    }
}

class LocalWifiConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun load(): LocalWifiConfig {
        val ssid = prefs.getString(KEY_SSID, LocalWifiConfig.DEFAULT_SSID)
            ?.ifBlank { LocalWifiConfig.DEFAULT_SSID }
            ?: LocalWifiConfig.DEFAULT_SSID
        val hostOverride = prefs.getString(KEY_HOST_OVERRIDE, LocalWifiConfig.DEFAULT_HOST)
            ?.ifBlank { LocalWifiConfig.DEFAULT_HOST }
            ?: LocalWifiConfig.DEFAULT_HOST
        val useCustomHost = prefs.getBoolean(KEY_USE_CUSTOM_HOST, false)
        val port = prefs.getInt(KEY_PORT, LocalWifiConfig.DEFAULT_PORT)
            .takeIf { it in 1024..65535 }
            ?: LocalWifiConfig.DEFAULT_PORT
        return LocalWifiConfig(
            ssid = ssid,
            hostOverride = hostOverride,
            useCustomHost = useCustomHost,
            port = port
        )
    }

    fun save(config: LocalWifiConfig) {
        prefs.edit()
            .putString(KEY_SSID, config.ssid.trim().ifBlank { LocalWifiConfig.DEFAULT_SSID })
            .putString(KEY_HOST_OVERRIDE, config.hostOverride.trim().ifBlank { LocalWifiConfig.DEFAULT_HOST })
            .putBoolean(KEY_USE_CUSTOM_HOST, config.useCustomHost)
            .putInt(KEY_PORT, config.port.coerceIn(1024, 65535))
            .apply()
    }

    fun reset(): LocalWifiConfig {
        val defaults = LocalWifiConfig()
        save(defaults)
        return defaults
    }

    private companion object {
        const val PREFS_NAME = "flotador_wifi_prefs"
        const val KEY_SSID = "ssid"
        const val KEY_HOST_OVERRIDE = "host_override"
        const val KEY_USE_CUSTOM_HOST = "use_custom_host"
        const val KEY_PORT = "port"
    }
}
