package com.dozelix.flotador

import android.net.Network
import com.dozelix.flotador.data.InboundParseOutcome
import com.dozelix.flotador.data.ParsedInboundFrame
import com.dozelix.flotador.data.ProtocolCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

sealed interface ClientEvent {
    data class Connecting(val host: String, val port: Int) : ClientEvent
    data class Connected(val connectionId: Long, val apIp: String) : ClientEvent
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
        val apIp: String
    ) : ClientEvent

    data class CommandAck(
        val connectionId: Long,
        val seq: Long,
        val cmd: String,
        val detail: String,
        val uptimeMs: Long
    ) : ClientEvent

    data class CommandErr(
        val connectionId: Long,
        val seq: Long,
        val cmd: String,
        val reason: String,
        val uptimeMs: Long
    ) : ClientEvent

    data class InvalidFrame(val connectionId: Long, val reason: String) : ClientEvent
    data class Disconnected(
        val connectionId: Long,
        val apIp: String,
        val retryInSeconds: Int,
        val reason: String?
    ) : ClientEvent
}

class NivelClient(
    private val hostProvider: () -> String,
    private val portProvider: () -> Int,
    private val secretProvider: () -> String,
    private val wifiNetworkProvider: () -> Network?,
    private val onEvent: (ClientEvent) -> Unit
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val connectionSeq = AtomicLong(0L)
    private val reconnectSignal = Channel<Unit>(Channel.CONFLATED)

    private val socketLock = Any()
    private var activeSocket: Socket? = null
    private var activeConnectionId: Long? = null

    fun start() {
        scope.launch {
            var backoffMs = INITIAL_BACKOFF_MS

            while (isActive) {
                val host = hostProvider().trim().ifBlank { DEFAULT_AP_HOST }
                val port = portProvider().coerceIn(1024, 65535)
                val connId = connectionSeq.incrementAndGet()

                onEvent(ClientEvent.Connecting(host, port))

                var socket: Socket? = null
                var disconnectReason: String? = null
                var hadConnectedSession = false

                try {
                    val wifiNet = wifiNetworkProvider()
                    socket = if (wifiNet != null) {
                        wifiNet.socketFactory.createSocket()
                    } else {
                        Socket()
                    }
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                    socket.soTimeout = READ_TIMEOUT_MS

                    synchronized(socketLock) {
                        activeSocket = socket
                        activeConnectionId = connId
                    }
                    hadConnectedSession = true
                    backoffMs = INITIAL_BACKOFF_MS
                    onEvent(ClientEvent.Connected(connId, host))

                    val reader = BufferedReader(
                        InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)
                    )
                    while (isActive) {
                        val raw = reader.readLine()?.trim() ?: break
                        if (raw.isEmpty()) continue
                        dispatchInboundLine(connId, host, raw)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Desconexión en caliente del ESP32, caída de AP o timeout de socket: nunca propagar crash
                    disconnectReason = e.localizedMessage
                } finally {
                    synchronized(socketLock) {
                        if (activeConnectionId == connId) {
                            activeSocket = null
                            activeConnectionId = null
                        }
                    }
                    try {
                        socket?.close()
                    } catch (_: Exception) {
                    }
                }

                if (!isActive) break

                if (hadConnectedSession) {
                    backoffMs = INITIAL_BACKOFF_MS
                }
                val retrySec = (backoffMs / 1_000L).toInt().coerceAtLeast(1)
                onEvent(ClientEvent.Disconnected(connId, host, retrySec, disconnectReason))

                // Espera backoff exponencial, pero permite despertar al instante si vuelve el Wi-Fi o cambia config
                val wokenEarly = withTimeoutOrNull(backoffMs) {
                    reconnectSignal.receive()
                    true
                } ?: false
                backoffMs = if (wokenEarly) {
                    INITIAL_BACKOFF_MS
                } else {
                    (backoffMs * 2L).coerceAtMost(MAX_BACKOFF_MS)
                }
            }
        }
    }

    fun triggerImmediateReconnect() {
        val current = synchronized(socketLock) { activeSocket }
        if (current != null && current.isConnected && !current.isClosed) {
            return
        }
        reconnectSignal.trySend(Unit)
    }

    fun forceReconnect() {
        synchronized(socketLock) {
            try {
                activeSocket?.close()
            } catch (_: Exception) {
            }
            activeSocket = null
            activeConnectionId = null
        }
        reconnectSignal.trySend(Unit)
    }

    suspend fun sendCommandFrame(jsonLine: String): Boolean = withContext(Dispatchers.IO) {
        val socket = synchronized(socketLock) { activeSocket } ?: return@withContext false
        if (socket.isClosed || !socket.isConnected) return@withContext false
        return@withContext try {
            synchronized(socketLock) {
                val writer = OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)
                writer.write(jsonLine)
                writer.flush()
            }
            true
        } catch (_: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            false
        }
    }

    private fun dispatchInboundLine(connectionId: Long, apIp: String, raw: String) {
        when (val outcome = ProtocolCodec.parseInboundLine(raw, secretProvider())) {
            is InboundParseOutcome.Rejected -> {
                onEvent(ClientEvent.InvalidFrame(connectionId, outcome.reason))
            }
            is InboundParseOutcome.Valid -> {
                when (val frame = outcome.frame) {
                    is ParsedInboundFrame.Telemetry -> {
                        onEvent(
                            ClientEvent.TelemetryReading(
                                connectionId = connectionId,
                                seq = frame.seq,
                                nivel = frame.nivel,
                                flotadorArriba = frame.arriba,
                                flotadorAbajo = frame.abajo,
                                ledMode = frame.ledMode,
                                intervalMs = frame.intervalMs,
                                bufferedFromFlash = frame.bufferedFromFlash,
                                uptimeMs = frame.uptimeMs,
                                apIp = apIp
                            )
                        )
                    }
                    is ParsedInboundFrame.Ack -> {
                        onEvent(
                            ClientEvent.CommandAck(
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
                            ClientEvent.CommandErr(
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

    fun stop() {
        synchronized(socketLock) {
            try {
                activeSocket?.close()
            } catch (_: Exception) {
            }
            activeSocket = null
            activeConnectionId = null
        }
        reconnectSignal.close()
        scope.cancel()
    }

    companion object {
        const val DEFAULT_AP_HOST = "192.168.4.1"
        const val DEFAULT_PORT = 44820
        private const val CONNECT_TIMEOUT_MS = 3_000
        private const val READ_TIMEOUT_MS = 70_000
        private const val INITIAL_BACKOFF_MS = 1_000L
        private const val MAX_BACKOFF_MS = 30_000L
    }
}
