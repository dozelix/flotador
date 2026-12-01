package com.dozelix.flotador

import com.dozelix.flotador.data.InboundParseOutcome
import com.dozelix.flotador.data.ParsedInboundFrame
import com.dozelix.flotador.data.ProtocolCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

sealed interface ServerEvent {
    data object Listening : ServerEvent
    data class BindError(val reason: String) : ServerEvent
    data class ClientConnected(val connectionId: Long, val clientIp: String) : ServerEvent
    data class TelemetryReading(
        val connectionId: Long,
        val seq: Long,
        val nivel: String,
        val flotadorArriba: Boolean?,
        val flotadorAbajo: Boolean?,
        val ledMode: String?,
        val intervalMs: Int?,
        val bufferedFromFlash: Boolean,
        val uptimeMs: Long,
        val clientIp: String
    ) : ServerEvent

    data class CommandAck(
        val connectionId: Long,
        val seq: Long,
        val cmd: String,
        val detail: String,
        val uptimeMs: Long
    ) : ServerEvent

    data class CommandErr(
        val connectionId: Long,
        val seq: Long,
        val cmd: String,
        val reason: String,
        val uptimeMs: Long
    ) : ServerEvent

    data class InvalidFrame(val connectionId: Long, val reason: String) : ServerEvent
    data class ClientDisconnected(val connectionId: Long, val clientIp: String) : ServerEvent
}

class NivelServer(
    private val port: Int = DEFAULT_PORT,
    private val secretProvider: () -> String,
    private val onEvent: (ServerEvent) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val connectionSeq = AtomicLong(0L)

    private val clientLock = Any()
    private var activeClientSocket: Socket? = null
    private var activeClientConnectionId: Long? = null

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
                    val connId = connectionSeq.incrementAndGet()
                    launch { handleClient(connId, client) }
                }
            } catch (e: Exception) {
                if (isActive) {
                    onEvent(ServerEvent.BindError(e.message ?: "Error de socket"))
                }
            }
        }
    }

    suspend fun sendCommandFrame(jsonLine: String): Boolean = withContext(Dispatchers.IO) {
        val socket = synchronized(clientLock) { activeClientSocket } ?: return@withContext false
        if (socket.isClosed || !socket.isConnected) return@withContext false
        return@withContext try {
            synchronized(clientLock) {
                val writer = OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)
                writer.write(jsonLine)
                writer.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun handleClient(connectionId: Long, client: Socket) {
        val remoteIp = client.inetAddress?.hostAddress ?: "ESP32"
        synchronized(clientLock) {
            activeClientSocket = client
            activeClientConnectionId = connectionId
        }
        onEvent(ServerEvent.ClientConnected(connectionId, remoteIp))

        try {
            client.soTimeout = 15_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val raw = line?.trim().orEmpty()
                if (raw.isEmpty()) continue

                when (val outcome = ProtocolCodec.parseInboundLine(raw, secretProvider())) {
                    is InboundParseOutcome.Rejected -> {
                        onEvent(ServerEvent.InvalidFrame(connectionId, outcome.reason))
                    }
                    is InboundParseOutcome.Valid -> {
                        when (val frame = outcome.frame) {
                            is ParsedInboundFrame.Telemetry -> {
                                onEvent(
                                    ServerEvent.TelemetryReading(
                                        connectionId = connectionId,
                                        seq = frame.seq,
                                        nivel = frame.nivel,
                                        flotadorArriba = frame.arriba,
                                        flotadorAbajo = frame.abajo,
                                        ledMode = frame.ledMode,
                                        intervalMs = frame.intervalMs,
                                        bufferedFromFlash = frame.bufferedFromFlash,
                                        uptimeMs = frame.uptimeMs,
                                        clientIp = remoteIp
                                    )
                                )
                            }
                            is ParsedInboundFrame.Ack -> {
                                onEvent(
                                    ServerEvent.CommandAck(
                                        connectionId = connectionId,
                                        seq = frame.seq,
                                        cmd = frame.cmd,
                                        detail = frame.detail,
                                        uptimeMs = frame.uptimeMs
                                    )
                                )
                            }
                            is ParsedInboundFrame.Err -> {
                                onEvent(
                                    ServerEvent.CommandErr(
                                        connectionId = connectionId,
                                        seq = frame.seq,
                                        cmd = frame.cmd,
                                        reason = frame.reason,
                                        uptimeMs = frame.uptimeMs
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Timeout de socket, EOF o desconexión en caliente del ESP32: nunca propagar crash
        } finally {
            synchronized(clientLock) {
                if (activeClientConnectionId == connectionId) {
                    activeClientSocket = null
                    activeClientConnectionId = null
                }
            }
            try {
                client.close()
            } catch (_: Exception) {
            }
            onEvent(ServerEvent.ClientDisconnected(connectionId, remoteIp))
        }
    }

    fun stop() {
        synchronized(clientLock) {
            try {
                activeClientSocket?.close()
            } catch (_: Exception) {
            }
            activeClientSocket = null
            activeClientConnectionId = null
        }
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
