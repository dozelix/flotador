package com.dozelix.flotador

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dozelix.flotador.data.LocalWifiConfig
import com.dozelix.flotador.data.LocalWifiConfigStore
import com.dozelix.flotador.data.ProtocolCodec
import com.dozelix.flotador.data.UserTankProfile
import com.dozelix.flotador.data.UserTankRepository
import com.dozelix.flotador.data.local.CommandLogEntity
import com.dozelix.flotador.data.local.ReadingEntity
import com.dozelix.flotador.data.local.TelemetrySyncRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicLong

enum class NivelEstado {
    ESPERANDO,
    LLENO,
    MEDIO,
    SECO,
    FALLA,
    SIN_SENAL
}

sealed interface ProfileState {
    data object Loading : ProfileState
    data object NeedsOnboarding : ProfileState
    data class Ready(val profile: UserTankProfile) : ProfileState
    data class Error(val message: String) : ProfileState
}

data class LastCommandFeedback(
    val seq: Long,
    val command: String,
    val status: String, // PENDING, ACK, ERR, NO_LINK
    val detail: String,
    val timeFormatted: String
)

data class MonitorUiState(
    val nivelEstado: NivelEstado = NivelEstado.ESPERANDO,
    val flotadorArriba: Boolean? = null,
    val flotadorAbajo: Boolean? = null,
    val activeLedMode: String = "AUTO",
    val activeIntervalMs: Int = 5_000,
    val lastReadingFromFlash: Boolean = false,
    val ultimoNivelConocido: String? = null,
    val ultimaLecturaFormatted: String? = null,
    val segundosDesdeUltimaLectura: Long? = null,
    val servidorActivo: Boolean = false,
    val servidorError: String? = null,
    val clienteIp: String? = null,
    val reconnectInSeconds: Int? = null,
    val ipLocalWifi: String? = null,
    val internetDisponible: Boolean = false,
    val syncBackoffSeconds: Int? = null,
    val invalidFramesCount: Int = 0,
    val lastInvalidReason: String? = null,
    val lastCommandFeedback: LastCommandFeedback? = null,
    val wifiConfig: LocalWifiConfig = LocalWifiConfig(),
    val wifiPermisosConcedidos: Boolean = false,
    val notifPermisoConcedido: Boolean = false,
    val permisosSolicitadosAlgunaVez: Boolean = false,
    val isSavingOnboarding: Boolean = false,
    val onboardingError: String? = null
) {
    val todosPermisosConcedidos: Boolean
        get() = wifiPermisosConcedidos && notifPermisoConcedido
}

class PermissionChecker(context: Context) {
    private val appContext = context.applicationContext
    fun isWifiGranted(): Boolean = Permissions.isWifiGroupGranted(appContext)
    fun isNotificationsGranted(): Boolean = Permissions.isNotificationsGranted(appContext)
}

@OptIn(ExperimentalCoroutinesApi::class)
class MonitorViewModel(
    private val userTankRepository: UserTankRepository,
    private val telemetrySyncRepository: TelemetrySyncRepository,
    private val currentUserId: String,
    private val networkMonitor: LocalNetworkMonitor,
    private val notifier: NivelNotifier,
    private val wifiConfigStore: LocalWifiConfigStore,
    private val permissionChecker: PermissionChecker
) : ViewModel() {

    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

    private var lastReadingMillis: Long? = null
    private var activeConnectionId: Long? = null
    private var activeClient: NivelClient? = null
    private val commandSeq = AtomicLong(100L)
    private var syncRetryDelayMs = INITIAL_BACKOFF_MS

    private val profileRetryTrigger = MutableStateFlow(0)

    val profileState: StateFlow<ProfileState> = profileRetryTrigger
        .flatMapLatest {
            userTankRepository.observeProfile(currentUserId)
                .map<UserTankProfile?, ProfileState> { profile ->
                    if (profile == null) {
                        ProfileState.NeedsOnboarding
                    } else {
                        ProfileState.Ready(profile)
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing profile", rootError)
                    emit(ProfileState.Error(rootError.message ?: "Error al cargar el perfil"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ProfileState.Loading
        )

    val recentReadings: StateFlow<List<ReadingEntity>> = telemetrySyncRepository
        .observeRecentReadings(currentUserId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val recentCommands: StateFlow<List<CommandLogEntity>> = telemetrySyncRepository
        .observeRecentCommands(currentUserId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val pendingSyncCount: StateFlow<Int> = telemetrySyncRepository
        .observePendingSyncCount(currentUserId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = 0
        )

    private val initialWifiConfig = wifiConfigStore.load()

    private val _uiState = MutableStateFlow(
        MonitorUiState(
            wifiConfig = initialWifiConfig,
            wifiPermisosConcedidos = permissionChecker.isWifiGranted(),
            notifPermisoConcedido = permissionChecker.isNotificationsGranted()
        )
    )
    val uiState: StateFlow<MonitorUiState> = _uiState.asStateFlow()

    init {
        networkMonitor.start()

        viewModelScope.launch {
            networkMonitor.localWifiIp.collect { ip ->
                _uiState.update { it.copy(ipLocalWifi = ip) }
            }
        }

        viewModelScope.launch {
            networkMonitor.wifiNetwork.collect { net ->
                if (net != null && profileState.value is ProfileState.Ready) {
                    activeClient?.triggerImmediateReconnect()
                }
            }
        }

        viewModelScope.launch {
            networkMonitor.isInternetAvailable.collect { online ->
                _uiState.update { it.copy(internetDisponible = online) }
                if (online && profileState.value is ProfileState.Ready) {
                    syncRetryDelayMs = INITIAL_BACKOFF_MS
                    triggerPendingSync()
                }
            }
        }

        viewModelScope.launch {
            profileState.collect { state ->
                if (state is ProfileState.Ready) {
                    ensureClientRunning()
                    triggerPendingSync()
                } else {
                    stopLink()
                }
            }
        }

        // Watchdog de señal del ESP32 adaptado al intervalo configurado
        viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                val lastMs = lastReadingMillis ?: continue
                val elapsedMs = (System.currentTimeMillis() - lastMs).coerceAtLeast(0L)
                val elapsedSec = elapsedMs / 1_000L

                _uiState.update { current ->
                    val dynamicTimeoutMs = maxOf(
                        MIN_SIGNAL_TIMEOUT_MS,
                        current.activeIntervalMs * 2L + 3_000L
                    )
                    val hasActiveReadingState = current.nivelEstado == NivelEstado.LLENO ||
                        current.nivelEstado == NivelEstado.MEDIO ||
                        current.nivelEstado == NivelEstado.SECO ||
                        current.nivelEstado == NivelEstado.FALLA
                    val timedOut = elapsedMs > dynamicTimeoutMs && hasActiveReadingState
                    if (timedOut) {
                        activeConnectionId = null
                    }
                    current.copy(
                        segundosDesdeUltimaLectura = elapsedSec,
                        nivelEstado = if (timedOut) NivelEstado.SIN_SENAL else current.nivelEstado,
                        flotadorArriba = if (timedOut) null else current.flotadorArriba,
                        flotadorAbajo = if (timedOut) null else current.flotadorAbajo,
                        clienteIp = if (timedOut) null else current.clienteIp
                    )
                }
            }
        }

        // Sincronización periódica con backoff exponencial si hay cola offline pendiente en Room
        viewModelScope.launch {
            while (isActive) {
                val pending = pendingSyncCount.value
                if (pending > 0 && profileState.value is ProfileState.Ready && _uiState.value.internetDisponible) {
                    val result = telemetrySyncRepository.syncPendingReadings(currentUserId)
                    if (result.isSuccess) {
                        syncRetryDelayMs = INITIAL_BACKOFF_MS
                        _uiState.update { it.copy(syncBackoffSeconds = null) }
                        delay(5_000L)
                    } else {
                        val waitSec = (syncRetryDelayMs / 1_000L).toInt()
                        _uiState.update { it.copy(syncBackoffSeconds = waitSec) }
                        delay(syncRetryDelayMs)
                        syncRetryDelayMs = (syncRetryDelayMs * 2L).coerceAtMost(MAX_BACKOFF_MS)
                    }
                } else {
                    syncRetryDelayMs = INITIAL_BACKOFF_MS
                    _uiState.update { it.copy(syncBackoffSeconds = null) }
                    delay(3_000L)
                }
            }
        }
    }

    fun retryProfile() {
        profileRetryTrigger.update { it + 1 }
    }

    fun triggerPendingSync() {
        if (profileState.value !is ProfileState.Ready) return
        viewModelScope.launch {
            val result = telemetrySyncRepository.syncPendingReadings(currentUserId)
            if (result.isSuccess) {
                syncRetryDelayMs = INITIAL_BACKOFF_MS
                _uiState.update { it.copy(syncBackoffSeconds = null) }
            }
        }
    }

    fun sendLedMode(mode: String) {
        sendCommand(cmd = "SET_LED", value = mode.trim().uppercase())
    }

    fun sendTelemetryInterval(intervalMs: Int) {
        sendCommand(cmd = "SET_INTERVAL", value = intervalMs.toString())
    }

    fun sendPing() {
        sendCommand(cmd = "PING", value = "CHECK")
    }

    fun sendRawTestCommand(cmd: String, value: String) {
        sendCommand(cmd = cmd, value = value)
    }

    private fun sendCommand(cmd: String, value: String) {
        val secret = _uiState.value.wifiConfig.hmacSecret
        val now = System.currentTimeMillis()
        val timeText = timeFormatter.format(Instant.ofEpochMilli(now))
        val seq = commandSeq.incrementAndGet()

        if (!_uiState.value.wifiConfig.hasValidHmacSecret) {
            viewModelScope.launch {
                telemetrySyncRepository.recordOutboundCommand(
                    userId = currentUserId,
                    seq = seq,
                    command = cmd,
                    value = value,
                    status = "ERR",
                    detail = "Configura token HMAC (>=12 chars)",
                    createdAtMillis = now
                )
            }
            _uiState.update {
                it.copy(
                    lastCommandFeedback = LastCommandFeedback(
                        seq = seq,
                        command = cmd,
                        status = "ERR",
                        detail = "Configura token HMAC en Red local",
                        timeFormatted = timeText
                    )
                )
            }
            return
        }

        val client = activeClient
        if (client == null || _uiState.value.clienteIp == null) {
            viewModelScope.launch {
                telemetrySyncRepository.recordOutboundCommand(
                    userId = currentUserId,
                    seq = seq,
                    command = cmd,
                    value = value,
                    status = "NO_LINK",
                    detail = "ESP32 desconectado",
                    createdAtMillis = now
                )
            }
            _uiState.update {
                it.copy(
                    lastCommandFeedback = LastCommandFeedback(
                        seq = seq,
                        command = cmd,
                        status = "NO_LINK",
                        detail = "ESP32 sin enlace TCP activo",
                        timeFormatted = timeText
                    )
                )
            }
            return
        }

        val frame = ProtocolCodec.buildSignedCommandFrame(
            seq = seq,
            cmd = cmd,
            value = value,
            secret = secret
        )

        viewModelScope.launch {
            telemetrySyncRepository.recordOutboundCommand(
                userId = currentUserId,
                seq = seq,
                command = cmd,
                value = value,
                status = "PENDING",
                detail = "Enviado ($value)",
                createdAtMillis = now
            )
            _uiState.update {
                it.copy(
                    lastCommandFeedback = LastCommandFeedback(
                        seq = seq,
                        command = cmd,
                        status = "PENDING",
                        detail = "Enviando $cmd ($value)...",
                        timeFormatted = timeText
                    )
                )
            }

            val sent = client.sendCommandFrame(frame)
            if (!sent) {
                val errAt = System.currentTimeMillis()
                val errTime = timeFormatter.format(Instant.ofEpochMilli(errAt))
                telemetrySyncRepository.recordCommandResponse(
                    userId = currentUserId,
                    seq = seq,
                    status = "NO_LINK",
                    detail = "Desconexión al transmitir orden",
                    respondedAtMillis = errAt
                )
                _uiState.update {
                    it.copy(
                        clienteIp = null,
                        lastCommandFeedback = LastCommandFeedback(
                            seq = seq,
                            command = cmd,
                            status = "NO_LINK",
                            detail = "Desconexión al transmitir orden",
                            timeFormatted = errTime
                        )
                    )
                }
            }
        }
    }

    private fun ensureClientRunning() {
        if (activeClient != null) return
        val client = NivelClient(
            hostProvider = { _uiState.value.wifiConfig.effectiveHost },
            portProvider = { _uiState.value.wifiConfig.port },
            secretProvider = { _uiState.value.wifiConfig.hmacSecret },
            wifiNetworkProvider = { networkMonitor.wifiNetwork.value }
        ) { event ->
            handleClientEvent(event)
        }
        activeClient = client
        client.start()
    }

    fun stopLink() {
        activeClient?.stop()
        activeClient = null
        activeConnectionId = null
        _uiState.update {
            it.copy(
                servidorActivo = false,
                clienteIp = null,
                reconnectInSeconds = null
            )
        }
    }

    private fun handleClientEvent(event: ClientEvent) {
        when (event) {
            is ClientEvent.Connecting -> {
                _uiState.update { it.copy(servidorActivo = true, servidorError = null) }
            }
            is ClientEvent.Connected -> {
                activeConnectionId = event.connectionId
                _uiState.update {
                    it.copy(
                        servidorActivo = true,
                        servidorError = null,
                        clienteIp = event.apIp,
                        reconnectInSeconds = null
                    )
                }
            }
            is ClientEvent.InvalidFrame -> {
                _uiState.update {
                    it.copy(
                        invalidFramesCount = it.invalidFramesCount + 1,
                        lastInvalidReason = event.reason
                    )
                }
            }
            is ClientEvent.CommandAck -> {
                val now = System.currentTimeMillis()
                val timeText = timeFormatter.format(Instant.ofEpochMilli(now))
                viewModelScope.launch {
                    telemetrySyncRepository.recordCommandResponse(
                        userId = currentUserId,
                        seq = event.seq,
                        status = "ACK",
                        detail = event.detail,
                        respondedAtMillis = now
                    )
                }
                _uiState.update { current ->
                    val updatedLed = if (event.cmd == "SET_LED" && event.detail.startsWith("LED=")) {
                        event.detail.removePrefix("LED=")
                    } else current.activeLedMode
                    val updatedInterval = if (event.cmd == "SET_INTERVAL" && event.detail.startsWith("INTERVAL_MS=")) {
                        event.detail.removePrefix("INTERVAL_MS=").toIntOrNull() ?: current.activeIntervalMs
                    } else current.activeIntervalMs

                    current.copy(
                        activeLedMode = updatedLed,
                        activeIntervalMs = updatedInterval,
                        lastCommandFeedback = LastCommandFeedback(
                            seq = event.seq,
                            command = event.cmd,
                            status = "ACK",
                            detail = event.detail,
                            timeFormatted = timeText
                        )
                    )
                }
            }
            is ClientEvent.CommandErr -> {
                val now = System.currentTimeMillis()
                val timeText = timeFormatter.format(Instant.ofEpochMilli(now))
                viewModelScope.launch {
                    telemetrySyncRepository.recordCommandResponse(
                        userId = currentUserId,
                        seq = event.seq,
                        status = "ERR",
                        detail = event.reason,
                        respondedAtMillis = now
                    )
                }
                _uiState.update { current ->
                    current.copy(
                        lastCommandFeedback = LastCommandFeedback(
                            seq = event.seq,
                            command = event.cmd,
                            status = "ERR",
                            detail = event.reason,
                            timeFormatted = timeText
                        )
                    )
                }
            }
            is ClientEvent.TelemetryReading -> {
                activeConnectionId = event.connectionId
                val now = System.currentTimeMillis()
                lastReadingMillis = now
                val timeText = timeFormatter.format(Instant.ofEpochMilli(now))
                val nextEstado = when (event.nivel) {
                    "LLENO" -> NivelEstado.LLENO
                    "MEDIO", "OK" -> NivelEstado.MEDIO
                    "SECO" -> NivelEstado.SECO
                    "FALLA" -> NivelEstado.FALLA
                    else -> NivelEstado.ESPERANDO
                }

                var shouldNotifySeco = false
                var shouldClearSeco = false

                _uiState.update { current ->
                    if (nextEstado == NivelEstado.SECO && current.nivelEstado != NivelEstado.SECO) {
                        shouldNotifySeco = true
                    } else if ((nextEstado == NivelEstado.LLENO || nextEstado == NivelEstado.MEDIO) &&
                        current.nivelEstado != nextEstado
                    ) {
                        shouldClearSeco = true
                    }
                    current.copy(
                        nivelEstado = nextEstado,
                        flotadorArriba = event.flotadorArriba,
                        flotadorAbajo = event.flotadorAbajo,
                        activeLedMode = event.ledMode ?: current.activeLedMode,
                        activeIntervalMs = event.intervalMs ?: current.activeIntervalMs,
                        lastReadingFromFlash = event.bufferedFromFlash,
                        ultimoNivelConocido = event.nivel,
                        ultimaLecturaFormatted = timeText,
                        segundosDesdeUltimaLectura = 0L,
                        clienteIp = event.apIp,
                        reconnectInSeconds = null
                    )
                }

                if (shouldNotifySeco) {
                    notifier.notifySeco(timeText)
                } else if (shouldClearSeco) {
                    notifier.clearSecoNotification()
                }

                viewModelScope.launch {
                    telemetrySyncRepository.recordTelemetry(
                        userId = currentUserId,
                        seq = event.seq,
                        nivel = event.nivel,
                        arriba = event.flotadorArriba,
                        abajo = event.flotadorAbajo,
                        ledMode = event.ledMode,
                        intervalMs = event.intervalMs,
                        bufferedFromFlash = event.bufferedFromFlash,
                        uptimeMs = event.uptimeMs,
                        recordedAtMillis = now
                    )
                    if (profileState.value is ProfileState.Ready && _uiState.value.internetDisponible) {
                        telemetrySyncRepository.syncPendingReadings(currentUserId)
                    }
                }
            }
            is ClientEvent.Disconnected -> {
                if (activeConnectionId == event.connectionId || activeConnectionId == null) {
                    activeConnectionId = null
                    _uiState.update { current ->
                        val switchedToNoSignal = current.nivelEstado == NivelEstado.LLENO ||
                            current.nivelEstado == NivelEstado.MEDIO ||
                            current.nivelEstado == NivelEstado.SECO ||
                            current.nivelEstado == NivelEstado.FALLA
                        current.copy(
                            clienteIp = null,
                            reconnectInSeconds = event.retryInSeconds,
                            servidorError = event.reason,
                            nivelEstado = if (switchedToNoSignal) NivelEstado.SIN_SENAL else current.nivelEstado
                        )
                    }
                }
            }
        }
    }

    fun completeOnboarding(displayName: String, tankName: String) {
        val cleanName = displayName.trim()
        val cleanTank = tankName.trim()
        if (cleanName.length !in 2..50 || cleanTank.length !in 2..50) {
            _uiState.update {
                it.copy(onboardingError = "Ingresa entre 2 y 50 caracteres en ambos campos.")
            }
            return
        }

        _uiState.update { it.copy(isSavingOnboarding = true, onboardingError = null) }
        viewModelScope.launch {
            val result = userTankRepository.createProfile(
                userId = currentUserId,
                displayName = cleanName,
                tankName = cleanTank
            )
            result.onSuccess {
                _uiState.update { it.copy(isSavingOnboarding = false, onboardingError = null) }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSavingOnboarding = false,
                        onboardingError = error.localizedMessage ?: "No se pudo guardar el perfil."
                    )
                }
            }
        }
    }

    fun saveWifiConfig(
        ssid: String,
        hostOverride: String,
        useCustomHost: Boolean,
        port: Int,
        hmacSecret: String
    ) {
        val sanitized = LocalWifiConfig(
            ssid = ssid.trim(),
            hostOverride = hostOverride.trim().ifBlank { LocalWifiConfig.DEFAULT_HOST },
            useCustomHost = useCustomHost,
            port = port.coerceIn(1024, 65535),
            hmacSecret = hmacSecret.trim()
        )
        wifiConfigStore.save(sanitized)
        val prev = _uiState.value.wifiConfig
        val endpointChanged = prev.effectiveHost != sanitized.effectiveHost ||
            prev.port != sanitized.port ||
            prev.hmacSecret != sanitized.hmacSecret
        _uiState.update { it.copy(wifiConfig = sanitized) }
        if (endpointChanged && profileState.value is ProfileState.Ready) {
            activeClient?.forceReconnect()
        }
    }

    fun resetWifiConfig() {
        val defaults = wifiConfigStore.reset()
        _uiState.update { it.copy(wifiConfig = defaults) }
        if (profileState.value is ProfileState.Ready) {
            activeClient?.forceReconnect()
        }
    }

    fun onPermissionsRequested() {
        _uiState.update {
            it.copy(
                permisosSolicitadosAlgunaVez = true,
                wifiPermisosConcedidos = permissionChecker.isWifiGranted(),
                notifPermisoConcedido = permissionChecker.isNotificationsGranted()
            )
        }
    }

    fun refreshPermissions() {
        _uiState.update {
            it.copy(
                wifiPermisosConcedidos = permissionChecker.isWifiGranted(),
                notifPermisoConcedido = permissionChecker.isNotificationsGranted()
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopLink()
        networkMonitor.stop()
    }

    companion object {
        private const val TAG = "MonitorVM"
        private const val MIN_SIGNAL_TIMEOUT_MS = 12_000L
        private const val INITIAL_BACKOFF_MS = 1_000L
        private const val MAX_BACKOFF_MS = 30_000L
    }
}
