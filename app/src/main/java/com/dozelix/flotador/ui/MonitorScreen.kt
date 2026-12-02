package com.dozelix.flotador.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dozelix.flotador.LastCommandFeedback
import com.dozelix.flotador.MonitorUiState
import com.dozelix.flotador.NivelEstado
import com.dozelix.flotador.R
import com.dozelix.flotador.data.UserTankProfile
import com.dozelix.flotador.data.local.CommandLogEntity
import com.dozelix.flotador.data.local.ReadingEntity
import com.dozelix.flotador.ui.components.HistorySheet
import com.dozelix.flotador.ui.components.PermissionCard
import com.dozelix.flotador.ui.components.TankGauge
import com.dozelix.flotador.ui.components.WifiConfigModal
import com.dozelix.flotador.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch

@Composable
fun MonitorScreen(
    profile: UserTankProfile,
    uiState: MonitorUiState,
    recentReadings: List<ReadingEntity>,
    recentCommands: List<CommandLogEntity>,
    pendingSyncCount: Int,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    onSaveWifiConfig: (
        ssid: String,
        hostOverride: String,
        useCustomHost: Boolean,
        port: Int,
        hmacSecret: String
    ) -> Unit,
    onResetWifiConfig: () -> Unit,
    onSendLedMode: (String) -> Unit,
    onSendTelemetryInterval: (Int) -> Unit,
    onSendPing: () -> Unit,
    onSendCustomTestCommand: (String, String) -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColors = LocalStatusColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.network_copied)
    val savedMessage = stringResource(R.string.wifi_config_saved)

    var showWifiConfigModal by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    val ambientAccent = when (uiState.nivelEstado) {
        NivelEstado.LLENO, NivelEstado.MEDIO -> statusColors.ok
        NivelEstado.SECO -> statusColors.seco
        NivelEstado.FALLA, NivelEstado.SIN_SENAL -> statusColors.warning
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
                    AlertBanner(
                        message = stringResource(R.string.alert_banner_seco),
                        tint = statusColors.seco,
                        containerColor = statusColors.secoContainer,
                        modifier = Modifier.testTag("seco_alert_banner")
                    )
                }

                AnimatedVisibility(
                    visible = uiState.nivelEstado == NivelEstado.FALLA,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    AlertBanner(
                        message = stringResource(R.string.alert_banner_falla),
                        tint = statusColors.warning,
                        containerColor = statusColors.warningContainer,
                        modifier = Modifier.testTag("falla_alert_banner")
                    )
                }

                AnimatedVisibility(
                    visible = uiState.nivelEstado == NivelEstado.SIN_SENAL,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val timeoutText = if (uiState.reconnectInSeconds != null) {
                        "${stringResource(R.string.alert_banner_timeout)} (${stringResource(R.string.network_reconnecting_sec, uiState.reconnectInSeconds)})"
                    } else {
                        stringResource(R.string.alert_banner_timeout)
                    }
                    AlertBanner(
                        message = timeoutText,
                        tint = statusColors.warning,
                        containerColor = statusColors.warningContainer,
                        modifier = Modifier.testTag("timeout_alert_banner")
                    )
                }

                TankStatusHeroCard(
                    uiState = uiState,
                    cloudLastLevel = profile.lastLevel,
                    modifier = Modifier.testTag("tank_status_card")
                )

                Esp32ControlCard(
                    uiState = uiState,
                    onSendLedMode = onSendLedMode,
                    onSendTelemetryInterval = onSendTelemetryInterval,
                    onSendPing = onSendPing,
                    onSendCustomTestCommand = onSendCustomTestCommand,
                    modifier = Modifier.testTag("esp32_control_card")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("open_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        val label = if (pendingSyncCount > 0) {
                            stringResource(R.string.history_pending_badge, pendingSyncCount)
                        } else {
                            stringResource(R.string.history_all_synced)
                        }
                        Text(
                            text = "Room ($label)",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    FilledTonalButton(
                        onClick = { showWifiConfigModal = true },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("open_wifi_config_button")
                    ) {
                        val dotColor = when {
                            uiState.clienteIp != null -> statusColors.ok
                            uiState.servidorActivo -> MaterialTheme.colorScheme.primary
                            else -> statusColors.warning
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(color = dotColor, shape = CircleShape)
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "AP :${uiState.wifiConfig.port}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (showWifiConfigModal) {
        WifiConfigModal(
            wifiConfig = uiState.wifiConfig,
            detectedWifiIp = uiState.ipLocalWifi,
            serverListening = uiState.servidorActivo,
            reconnectInSeconds = uiState.reconnectInSeconds,
            serverError = uiState.servidorError,
            connectedClientIp = uiState.clienteIp,
            onSaveConfig = { ssid, hostOverride, useCustomHost, port, hmacSecret ->
                onSaveWifiConfig(ssid, hostOverride, useCustomHost, port, hmacSecret)
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(savedMessage)
                }
            },
            onResetPreset = {
                onResetWifiConfig()
            },
            onCopyText = { label, text ->
                onCopyText(label, text)
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar("$copiedMessage: $label")
                }
            },
            onDismiss = { showWifiConfigModal = false }
        )
    }

    if (showHistorySheet) {
        HistorySheet(
            readings = recentReadings,
            commands = recentCommands,
            pendingSyncCount = pendingSyncCount,
            invalidFramesCount = uiState.invalidFramesCount,
            lastInvalidReason = uiState.lastInvalidReason,
            onSyncNow = onSyncNow,
            onDismiss = { showHistorySheet = false }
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
private fun Esp32ControlCard(
    uiState: MonitorUiState,
    onSendLedMode: (String) -> Unit,
    onSendTelemetryInterval: (Int) -> Unit,
    onSendPing: () -> Unit,
    onSendCustomTestCommand: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColors = LocalStatusColors.current
    val ledOptions = listOf("AUTO", "ON", "OFF")
    var intervalInput by remember(uiState.activeIntervalMs) {
        mutableStateOf(uiState.activeIntervalMs.toString())
    }
    var showDemoTests by remember { mutableStateOf(false) }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.cmd_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                OutlinedButton(
                    onClick = onSendPing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cmd_ping_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NetworkPing,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.cmd_ping_btn), maxLines = 1)
                }
            }

            if (!uiState.wifiConfig.hasValidHmacSecret) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.cmd_no_hmac_banner),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.warning,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.cmd_led_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ledOptions.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = uiState.activeLedMode == mode,
                            onClick = { onSendLedMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = ledOptions.size),
                            modifier = Modifier.testTag("cmd_led_${mode.lowercase()}")
                        ) {
                            Text(mode, maxLines = 1)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = intervalInput,
                    onValueChange = { intervalInput = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text(stringResource(R.string.cmd_interval_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("cmd_interval_input")
                )
                Button(
                    onClick = {
                        val ms = intervalInput.toIntOrNull() ?: 5_000
                        onSendTelemetryInterval(ms)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cmd_apply_interval_button")
                ) {
                    Text(stringResource(R.string.cmd_apply_interval), maxLines = 1)
                }
            }

            uiState.lastCommandFeedback?.let { feedback ->
                CommandFeedbackBanner(feedback = feedback)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            TextButton(
                onClick = { showDemoTests = !showDemoTests },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("toggle_demo_tests_button")
            ) {
                Text(
                    text = stringResource(R.string.cmd_demo_tests_toggle),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (showDemoTests) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null
                )
            }

            AnimatedVisibility(visible = showDemoTests) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSendCustomTestCommand("CMD_INEXISTENTE", "TEST") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("demo_unknown_cmd_button")
                    ) {
                        Text(stringResource(R.string.cmd_test_unknown_btn), maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { onSendCustomTestCommand("SET_INTERVAL", "999999") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("demo_out_of_range_button")
                    ) {
                        Text(stringResource(R.string.cmd_test_out_of_range_btn), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandFeedbackBanner(feedback: LastCommandFeedback) {
    val statusColors = LocalStatusColors.current
    val (tint, bg) = when (feedback.status) {
        "ACK" -> statusColors.ok to statusColors.okContainer
        "ERR", "NO_LINK" -> statusColors.seco to statusColors.secoContainer
        else -> statusColors.warning to statusColors.warningContainer
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("last_command_feedback")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${feedback.status} • ${feedback.command} (#${feedback.seq})",
                    style = MaterialTheme.typography.labelMedium,
                    color = tint
                )
                Text(
                    text = feedback.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = feedback.timeFormatted,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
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
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (allPermissionsGranted) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = stringResource(R.string.perm_status_granted),
                    tint = statusColors.ok,
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(18.dp)
                )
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
private fun AlertBanner(
    message: String,
    tint: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.titleSmall,
                color = tint
            )
        }
    }
}

@Composable
private fun TankStatusHeroCard(
    uiState: MonitorUiState,
    cloudLastLevel: String?,
    modifier: Modifier = Modifier
) {
    val statusColors = LocalStatusColors.current

    val (badgeColor, badgeContainer, statusIcon, statusTitle, statusDesc) = when (uiState.nivelEstado) {
        NivelEstado.LLENO -> StatusVisual(
            statusColors.ok,
            statusColors.okContainer,
            Icons.Rounded.CheckCircle,
            stringResource(R.string.status_lleno_title),
            stringResource(R.string.status_lleno_desc)
        )
        NivelEstado.MEDIO -> StatusVisual(
            statusColors.ok,
            statusColors.okContainer,
            Icons.Rounded.WaterDrop,
            stringResource(R.string.status_medio_title),
            stringResource(R.string.status_medio_desc)
        )
        NivelEstado.SECO -> StatusVisual(
            statusColors.seco,
            statusColors.secoContainer,
            Icons.Rounded.WarningAmber,
            stringResource(R.string.status_seco_title),
            stringResource(R.string.status_seco_desc)
        )
        NivelEstado.FALLA -> StatusVisual(
            statusColors.warning,
            statusColors.warningContainer,
            Icons.Rounded.ErrorOutline,
            stringResource(R.string.status_falla_title),
            stringResource(R.string.status_falla_desc)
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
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

                if (uiState.lastReadingFromFlash) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = statusColors.warningContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = statusColors.warning,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.history_source_flash),
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColors.warning
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
                contentAlignment = Alignment.Center
            ) {
                TankGauge(
                    estado = uiState.nivelEstado,
                    flotadorArriba = uiState.flotadorArriba,
                    flotadorAbajo = uiState.flotadorAbajo
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = statusTitle,
                    style = MaterialTheme.typography.displaySmall,
                    color = badgeColor,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = statusDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FloatSensorChip(
                    label = stringResource(R.string.float_top_label),
                    icon = Icons.Rounded.ArrowUpward,
                    isActive = uiState.flotadorArriba,
                    isDryAlert = false,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("float_top_chip")
                )
                FloatSensorChip(
                    label = stringResource(R.string.float_bottom_label),
                    icon = Icons.Rounded.ArrowDownward,
                    isActive = uiState.flotadorAbajo,
                    isDryAlert = uiState.flotadorAbajo == false,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("float_bottom_chip")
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
                        modifier = Modifier.weight(1f),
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

                    Spacer(Modifier.width(12.dp))

                    val elapsed = uiState.segundosDesdeUltimaLectura
                    if (elapsed != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            if (uiState.nivelEstado == NivelEstado.SIN_SENAL && uiState.ultimoNivelConocido != null) {
                                Text(
                                    text = "${stringResource(R.string.last_known_level_label)}: ${uiState.ultimoNivelConocido}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.End
                                )
                            }
                            Text(
                                text = stringResource(R.string.elapsed_seconds, elapsed),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End
                            )
                        }
                    } else if (cloudLastLevel != null) {
                        Text(
                            text = stringResource(R.string.profile_cloud_last_level, cloudLastLevel),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatSensorChip(
    label: String,
    icon: ImageVector,
    isActive: Boolean?,
    isDryAlert: Boolean,
    modifier: Modifier = Modifier
) {
    val statusColors = LocalStatusColors.current
    val (dotColor, stateText) = when {
        isActive == true -> statusColors.ok to stringResource(R.string.float_state_water)
        isActive == false && isDryAlert -> statusColors.seco to stringResource(R.string.float_state_dry)
        isActive == false -> statusColors.idle to stringResource(R.string.float_state_dry)
        else -> statusColors.idle.copy(alpha = 0.6f) to stringResource(R.string.float_state_unknown)
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = dotColor,
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(color = dotColor, shape = CircleShape)
                    )
                    Text(
                        text = stateText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isDryAlert) statusColors.seco else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class StatusVisual(
    val color: Color,
    val container: Color,
    val icon: ImageVector,
    val title: String,
    val description: String
)
