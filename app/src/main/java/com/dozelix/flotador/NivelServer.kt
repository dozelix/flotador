package com.dozelix.flotador

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

sealed interface ServerEvent {
    data object Listening : ServerEvent
    data class BindError(val reason: String) : ServerEvent
    data class ClientConnected(val clientIp: String) : ServerEvent
    data class Reading(val nivel: String, val clientIp: String) : ServerEvent
    data class ClientDisconnected(val clientIp: String) : ServerEvent
}

class NivelServer(
    private val port: Int = DEFAULT_PORT,
    private val onEvent: (ServerEvent) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun start() {
        scope.launch {
            try {
                val socket = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                serverSocket = socket
                onEvent(ServerEvent.Listening)

                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        if (!isActive || socket.isClosed) break
                        continue
                    }
                    launch { handleClient(client) }
                }
            } catch (e: Exception) {
                if (isActive) {
                    onEvent(ServerEvent.BindError(e.message ?: "Error de socket"))
                }
            }
        }
    }

    private fun handleClient(client: Socket) {
        val remoteIp = client.inetAddress?.hostAddress ?: "ESP32"
        onEvent(ServerEvent.ClientConnected(remoteIp))
        try {
            client.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val raw = line?.trim().orEmpty()
                if (raw.isEmpty()) continue
                try {
                    val json = JSONObject(raw)
                    val nivel = json.optString("nivel", "").uppercase()
                    if (nivel == "OK" || nivel == "SECO") {
                        onEvent(ServerEvent.Reading(nivel = nivel, clientIp = remoteIp))
                    }
                } catch (_: Exception) {
                    // Ignora líneas malformadas sin cerrar el enlace
                }
            }
        } catch (_: Exception) {
            // Timeout de socket o desconexión abrupta del cliente
        } finally {
            try {
                client.close()
            } catch (_: Exception) {
            }
            onEvent(ServerEvent.ClientDisconnected(remoteIp))
        }
    }

    fun stop() {
        scope.cancel()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    companion object {
        const val DEFAULT_PORT = 44820
    }
}
