package com.dozelix.flotador.data

import android.content.Context
import com.dozelix.flotador.NivelClient
import org.json.JSONObject
import java.security.SecureRandom

data class LocalWifiConfig(
    val ssid: String = "",
    val hostOverride: String = DEFAULT_HOST,
    val useCustomHost: Boolean = false,
    val port: Int = DEFAULT_PORT,
    val hmacSecret: String = ""
) {
    val hasValidHmacSecret: Boolean
        get() = isStrongSecret(hmacSecret)

    val effectiveHost: String
        get() = if (useCustomHost) {
            hostOverride.trim().ifBlank { DEFAULT_HOST }
        } else {
            DEFAULT_HOST
        }

    companion object {
        const val DEFAULT_HOST = NivelClient.DEFAULT_AP_HOST
        const val DEFAULT_PORT = NivelClient.DEFAULT_PORT
        const val MIN_SECRET_LENGTH = 12
        private const val LEGACY_STATION_HOST = "192.168.1.50"

        private val FORBIDDEN_DEFAULTS = setOf(
            "1234",
            "0000",
            "123456",
            "12345678",
            "password",
            "admin",
            "flotador",
            "tu_clave",
            "tu_red"
        )

        fun isStrongSecret(candidate: String): Boolean {
            val clean = candidate.trim()
            if (clean.length < MIN_SECRET_LENGTH) return false
            if (clean.lowercase() in FORBIDDEN_DEFAULTS) return false
            if (clean.toSet().size < 4) return false
            return true
        }

        fun generateSecureSecret(): String {
            val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789-_"
            val rng = SecureRandom()
            return buildString(24) {
                repeat(24) {
                    append(alphabet[rng.nextInt(alphabet.length)])
                }
            }
        }

        internal fun normalizeLoadedHost(rawHost: String, useCustomHost: Boolean): String {
            val trimmed = rawHost.trim()
            if (trimmed.isBlank()) return DEFAULT_HOST
            if (!useCustomHost && trimmed == LEGACY_STATION_HOST) return DEFAULT_HOST
            return trimmed
        }
    }
}

class LocalWifiConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun load(): LocalWifiConfig {
        val encrypted = prefs.getString(KEY_ENCRYPTED_BLOB, null)
        if (!encrypted.isNullOrBlank()) {
            val decrypted = KeystoreCrypto.decrypt(encrypted)
            if (!decrypted.isNullOrBlank()) {
                try {
                    val json = JSONObject(decrypted)
                    val customHost = json.optBoolean("useCustomHost", false)
                    val loadedHost = LocalWifiConfig.normalizeLoadedHost(
                        rawHost = json.optString("hostOverride", LocalWifiConfig.DEFAULT_HOST),
                        useCustomHost = customHost
                    )
                    return LocalWifiConfig(
                        ssid = json.optString("ssid", ""),
                        hostOverride = loadedHost,
                        useCustomHost = customHost,
                        port = json.optInt("port", LocalWifiConfig.DEFAULT_PORT)
                            .takeIf { it in 1024..65535 } ?: LocalWifiConfig.DEFAULT_PORT,
                        hmacSecret = json.optString("hmacSecret", "")
                    )
                } catch (_: Exception) {
                }
            }
        }
        return LocalWifiConfig()
    }

    fun save(config: LocalWifiConfig) {
        val sanitized = LocalWifiConfig(
            ssid = config.ssid.trim(),
            hostOverride = config.hostOverride.trim().ifBlank { LocalWifiConfig.DEFAULT_HOST },
            useCustomHost = config.useCustomHost,
            port = config.port.coerceIn(1024, 65535),
            hmacSecret = config.hmacSecret.trim()
        )
        val payload = JSONObject().apply {
            put("ssid", sanitized.ssid)
            put("hostOverride", sanitized.hostOverride)
            put("useCustomHost", sanitized.useCustomHost)
            put("port", sanitized.port)
            put("hmacSecret", sanitized.hmacSecret)
        }.toString()

        val encrypted = KeystoreCrypto.encrypt(payload)
        prefs.edit().putString(KEY_ENCRYPTED_BLOB, encrypted).apply()
    }

    fun reset(): LocalWifiConfig {
        val defaults = LocalWifiConfig()
        save(defaults)
        return defaults
    }

    private companion object {
        const val PREFS_NAME = "flotador_keystore_wifi_prefs"
        const val KEY_ENCRYPTED_BLOB = "encrypted_config_v1"
    }
}
