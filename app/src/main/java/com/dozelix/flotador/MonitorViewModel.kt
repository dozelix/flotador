package com.dozelix.flotador

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dozelix.flotador.data.LocalWifiConfig
import com.dozelix.flotador.data.LocalWifiConfigStore
import com.dozelix.flotador.data.UserTankProfile
import com.dozelix.flotador.data.UserTankRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class NivelEstado {
    ESPERANDO,
    OK,
    SECO,
    SIN_SENAL
}

sealed interface ProfileState {
    data object Loading : ProfileState
    data object NeedsOnboarding : ProfileState
    data class Ready(val profile: UserTankProfile) : ProfileState
    data class Error(val message: String) : ProfileState
}

data class MonitorUiState(
    val nivelEstado: NivelEstado = NivelEstado.ESPERANDO,
    val ultimoNivelConocido: String? = null,
    val ultimaLecturaFormatted: String? = null,
    val segundosDesdeUltimaLectura: Long? = null,
    val servidorActivo: Boolean = false,
    val servidorError: String? = null,
    val clienteIp: String? = null,
    val ipLocalWifi: String? = null,
    val wifiConfig: LocalWifiConfig = LocalWifiConfig(),
    val wifiPermisosConcedidos: Boolean = false,
    val notifPermisoConcedido: Boolean = false,
    val permisosSolicitadosAlgunaVez: Boolean = false,
    val isSavingOnboarding: Boolean = false,
    val onboardingError: String? = null
) {
    val todosPermisosConcedidos: Boolean
        get() = wifiPermisosConcedidos && notifPermisoConcedido

    val hostVisibleParaEsp32: String?
        get() = if (wifiConfig.useCustomHost) {
            wifiConfig.hostOverride
        } else {
            ipLocalWifi
        }
}

class PermissionChecker(context: Context) {
    private val appContext = context.applicationContext
    fun isWifiGranted(): Boolean = Permissions.isWifiGroupGranted(appContext)
    fun isNotificationsGranted(): Boolean = Permissions.isNotificationsGranted(appContext)
}

class MonitorViewModel(
    private val userTankRepository: UserTankRepository,
    private val currentUserId: String,
    private val networkMonitor: LocalNetworkMonitor,
    private val notifier: NivelNotifier,
    private val wifiConfigStore: LocalWifiConfigStore,
    private val permissionChecker: PermissionChecker
) : ViewModel() {

    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

    private var lastReadingMillis: Long? = null
    private var lastSyncedCloudLevel: String? = null
    private var activeServer: NivelServer? = null
    private var activeServerPort: Int? = null

    val profileState: StateFlow<ProfileState> = userTankRepository.observeProfile(currentUserId)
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
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ProfileState.Loading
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
            profileState.collect { state ->
                if (state is ProfileState.Ready) {
                    if (lastSyncedCloudLevel == null) {
                        lastSyncedCloudLevel = state.profile.lastLevel
                    }
                    ensureServerRunning(_uiState.value.wifiConfig.port)
                } else {
                    stopServer()
                }
            }
        }

        viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                val lastMs = lastReadingMillis ?: continue
                val elapsedMs = (System.currentTimeMillis() - lastMs).coerceAtLeast(0L)
                val elapsedSec = elapsedMs / 1_000L

                _uiState.update { current ->
                    val timedOut = elapsedMs > SIGNAL_TIMEOUT_MS &&
                        (current.nivelEstado == NivelEstado.OK || current.nivelEstado == NivelEstado.SECO)
                    current.copy(
                        segundosDesdeUltimaLectura = elapsedSec,
                        nivelEstado = if (timedOut) NivelEstado.SIN_SENAL else current.nivelEstado,
                        clienteIp = if (timedOut) null else current.clienteIp
                    )
                }
            }
        }
    }

    private fun ensureServerRunning(port: Int) {
        if (activeServer != null && activeServerPort == port) return
        stopServer()
        activeServerPort = port
        val server = NivelServer(port = port) { event ->
            handleServerEvent(event)
        }
        activeServer = server
        server.start()
    }

    fun stopServer() {
        activeServer?.stop()
        activeServer = null
        activeServerPort = null
        _uiState.update { it.copy(servidorActivo = false, clienteIp = null) }
    }

    private fun handleServerEvent(event: ServerEvent) {
        when (event) {
            is ServerEvent.Listening -> {
                _uiState.update { it.copy(servidorActivo = true, servidorError = null) }
            }
            is ServerEvent.BindError -> {
                _uiState.update { it.copy(servidorActivo = false, servidorError = event.reason) }
            }
            is ServerEvent.ClientConnected -> {
                _uiState.update { it.copy(clienteIp = event.clientIp) }
            }
            is ServerEvent.Reading -> {
                val now = System.currentTimeMillis()
                lastReadingMillis = now
                val timeText = timeFormatter.format(Instant.ofEpochMilli(now))
                val nextEstado = when (event.nivel) {
                    "OK" -> NivelEstado.OK
                    "SECO" -> NivelEstado.SECO
                    else -> NivelEstado.ESPERANDO
                }

                var shouldNotifySeco = false
                var shouldClearSeco = false

                _uiState.update { current ->
                    if (nextEstado == NivelEstado.SECO && current.nivelEstado != NivelEstado.SECO) {
                        shouldNotifySeco = true
                    } else if (nextEstado == NivelEstado.OK && current.nivelEstado != NivelEstado.OK) {
                        shouldClearSeco = true
                    }
                    current.copy(
                        nivelEstado = nextEstado,
                        ultimoNivelConocido = event.nivel,
                        ultimaLecturaFormatted = timeText,
                        segundosDesdeUltimaLectura = 0L,
                        clienteIp = event.clientIp
                    )
                }

                if (shouldNotifySeco) {
                    notifier.notifySeco(timeText)
                } else if (shouldClearSeco) {
                    notifier.clearSecoNotification()
                }

                if ((event.nivel == "OK" || event.nivel == "SECO") &&
                    lastSyncedCloudLevel != event.nivel &&
                    profileState.value is ProfileState.Ready
                ) {
                    lastSyncedCloudLevel = event.nivel
                    viewModelScope.launch {
                        userTankRepository.updateTankStatus(currentUserId, event.nivel)
                    }
                }
            }
            is ServerEvent.ClientDisconnected -> {
                _uiState.update { current ->
                    if (current.clienteIp == event.clientIp) {
                        current.copy(clienteIp = null)
                    } else {
                        current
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
        port: Int
    ) {
        val sanitized = LocalWifiConfig(
            ssid = ssid.trim().ifBlank { LocalWifiConfig.DEFAULT_SSID },
            hostOverride = hostOverride.trim().ifBlank { LocalWifiConfig.DEFAULT_HOST },
            useCustomHost = useCustomHost,
            port = port.coerceIn(1024, 65535)
        )
        wifiConfigStore.save(sanitized)
        val portChanged = _uiState.value.wifiConfig.port != sanitized.port
        _uiState.update { it.copy(wifiConfig = sanitized) }
        if (portChanged && profileState.value is ProfileState.Ready) {
            ensureServerRunning(sanitized.port)
        }
    }

    fun resetWifiConfig() {
        val defaults = wifiConfigStore.reset()
        val portChanged = _uiState.value.wifiConfig.port != defaults.port
        _uiState.update { it.copy(wifiConfig = defaults) }
        if (portChanged && profileState.value is ProfileState.Ready) {
            ensureServerRunning(defaults.port)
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
        stopServer()
        networkMonitor.stop()
    }

    companion object {
        private const val TAG = "MonitorVM"
        private const val SIGNAL_TIMEOUT_MS = 5_500L
    }
}
