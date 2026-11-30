package com.dozelix.flotador.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dozelix.flotador.MonitorUiState
import com.dozelix.flotador.NivelEstado
import com.dozelix.flotador.R
import com.dozelix.flotador.data.UserTankProfile
import com.dozelix.flotador.ui.components.PermissionCard
import com.dozelix.flotador.ui.components.TankGauge
import com.dozelix.flotador.ui.components.WifiConfigModal
import com.dozelix.flotador.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch

@Composable
fun MonitorScreen(
    profile: UserTankProfile,
    uiState: MonitorUiState,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyIp: (String) -> Unit,
    onSaveWifiConfig: (ssid: String, hostOverride: String, useCustomHost: Boolean, port: Int) -> Unit,
    onResetWifiConfig: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColors = LocalStatusColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.network_copied)
    val savedMessage = stringResource(R.string.wifi_config_saved)

    var showWifiConfigModal by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    val ambientAccent = when (uiState.nivelEstado) {
        NivelEstado.OK -> statusColors.ok
        NivelEstado.SECO -> statusColors.seco
        NivelEstado.SIN_SENAL -> statusColors.warning
        NivelEstado.ESPERANDO -> MaterialTheme.colorScheme.primary
    }

    val animatedAmbient by animateColorAsState(
        targetValue = ambientAccent.copy(alpha = 0.14f),
        label = "ambientAccent"
    )
    val backgroundBase = MaterialTheme.colorScheme.background

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = backgroundBase,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(color = backgroundBase)
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(animatedAmbient, backgroundBase.copy(alpha = 0f)),
                            center = Offset(size.width * 0.5f, size.height * 0.22f),
                            radius = size.maxDimension * 0.72f
                        )
                    )
                }
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HeaderRow(
                    tankName = profile.tankName,
                    displayName = profile.displayName,
                    allPermissionsGranted = uiState.todosPermisosConcedidos,
                    onSignOutClick = { showSignOutDialog = true }
                )

                AnimatedVisibility(
                    visible = !uiState.todosPermisosConcedidos,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    PermissionCard(
                        wifiGranted = uiState.wifiPermisosConcedidos,
                        notificationsGranted = uiState.notifPermisoConcedido,
                        wasPreviouslyRequested = uiState.permisosSolicitadosAlgunaVez,
                        onRequestPermissions = onRequestPermissions,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.testTag("permission_card")
                    )
                }

                AnimatedVisibility(
                    visible = uiState.nivelEstado == NivelEstado.SECO,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    SecoAlertBanner(modifier = Modifier.testTag("seco_alert_banner"))
                }

                TankStatusHeroCard(
                    uiState = uiState,
                    modifier = Modifier.testTag("tank_status_card")
                )

                FilledTonalButton(
                    onClick = { showWifiConfigModal = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_wifi_config_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${stringResource(R.string.wifi_config_button)} (:${uiState.wifiConfig.port})",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }

    if (showWifiConfigModal) {
        WifiConfigModal(
            wifiConfig = uiState.wifiConfig,
            detectedWifiIp = uiState.ipLocalWifi,
            serverListening = uiState.servidorActivo,
            serverError = uiState.servidorError,
            connectedClientIp = uiState.clienteIp,
            onSaveConfig = { ssid, hostOverride, useCustomHost, port ->
                onSaveWifiConfig(ssid, hostOverride, useCustomHost, port)
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(savedMessage)
                }
            },
            onResetPreset = {
                onResetWifiConfig()
            },
            onCopyIp = { ip ->
                onCopyIp(ip)
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar("$copiedMessage: $ip")
                }
            },
            onDismiss = { showWifiConfigModal = false }
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text(stringResource(R.string.sign_out_confirm_title)) },
            text = { Text(stringResource(R.string.sign_out_confirm_body)) },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    },
                    modifier = Modifier.testTag("confirm_sign_out_button")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            }
        )
    }
}

@Composable
private fun HeaderRow(
    tankName: String,
    displayName: String,
    allPermissionsGranted: Boolean,
    onSignOutClick: () -> Unit
) {
    val statusColors = LocalStatusColors.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Icon(
                    imageVector = Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Column {
                Text(
                    text = tankName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (allPermissionsGranted) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.okContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = stringResource(R.string.perm_status_granted),
                            tint = statusColors.ok,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(R.string.perm_status_granted),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColors.ok
                        )
                    }
                }
            }

            IconButton(
                onClick = onSignOutClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = stringResource(R.string.sign_out_label),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SecoAlertBanner(modifier: Modifier = Modifier) {
    val statusColors = LocalStatusColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = statusColors.secoContainer
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = statusColors.seco,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = stringResource(R.string.alert_banner_seco),
                style = MaterialTheme.typography.titleSmall,
                color = statusColors.seco
            )
        }
    }
}

@Composable
private fun TankStatusHeroCard(
    uiState: MonitorUiState,
    modifier: Modifier = Modifier
) {
    val statusColors = LocalStatusColors.current

    val (badgeColor, badgeContainer, statusIcon, statusTitle, statusDesc) = when (uiState.nivelEstado) {
        NivelEstado.OK -> StatusVisual(
            statusColors.ok,
            statusColors.okContainer,
            Icons.Rounded.CheckCircle,
            stringResource(R.string.status_ok_title),
            stringResource(R.string.status_ok_desc)
        )
        NivelEstado.SECO -> StatusVisual(
            statusColors.seco,
            statusColors.secoContainer,
            Icons.Rounded.WarningAmber,
            stringResource(R.string.status_seco_title),
            stringResource(R.string.status_seco_desc)
        )
        NivelEstado.SIN_SENAL -> StatusVisual(
            statusColors.warning,
            statusColors.warningContainer,
            Icons.Rounded.SensorsOff,
            stringResource(R.string.status_timeout_title),
            stringResource(R.string.status_timeout_desc)
        )
        NivelEstado.ESPERANDO -> StatusVisual(
            statusColors.idle,
            statusColors.idleContainer,
            Icons.Rounded.HourglassTop,
            stringResource(R.string.status_waiting_title),
            stringResource(R.string.status_waiting_desc)
        )
    }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = badgeContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = uiState.nivelEstado.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
                contentAlignment = Alignment.Center
            ) {
                TankGauge(estado = uiState.nivelEstado)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = statusTitle,
                    style = MaterialTheme.typography.displaySmall,
                    color = badgeColor
                )
                Text(
                    text = statusDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.last_reading_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = uiState.ultimaLecturaFormatted
                                    ?: stringResource(R.string.last_reading_never),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    val elapsed = uiState.segundosDesdeUltimaLectura
                    if (elapsed != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            if (uiState.nivelEstado == NivelEstado.SIN_SENAL && uiState.ultimoNivelConocido != null) {
                                Text(
                                    text = "${stringResource(R.string.last_known_level_label)}: ${uiState.ultimoNivelConocido}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = stringResource(R.string.elapsed_seconds, elapsed),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class StatusVisual(
    val color: androidx.compose.ui.graphics.Color,
    val container: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val description: String
)
