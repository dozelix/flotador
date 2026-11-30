package com.dozelix.flotador.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dozelix.flotador.R
import com.dozelix.flotador.data.LocalWifiConfig
import com.dozelix.flotador.ui.theme.LocalStatusColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiConfigModal(
    wifiConfig: LocalWifiConfig,
    detectedWifiIp: String?,
    serverListening: Boolean,
    serverError: String?,
    connectedClientIp: String?,
    onSaveConfig: (ssid: String, hostOverride: String, useCustomHost: Boolean, port: Int) -> Unit,
    onResetPreset: () -> Unit,
    onCopyIp: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statusColors = LocalStatusColors.current

    var ssidInput by remember(wifiConfig) { mutableStateOf(wifiConfig.ssid) }
    var hostInput by remember(wifiConfig) { mutableStateOf(wifiConfig.hostOverride) }
    var useCustomHost by remember(wifiConfig) { mutableStateOf(wifiConfig.useCustomHost) }
    var portInput by remember(wifiConfig) { mutableStateOf(wifiConfig.port.toString()) }
    var portError by remember { mutableStateOf(false) }
    var copiedRecently by remember { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(2_000L)
            copiedRecently = false
        }
    }

    val effectiveIp = if (useCustomHost) hostInput.trim().ifBlank { null } else detectedWifiIp

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                        imageVector = if (effectiveIp != null) Icons.Rounded.Router else Icons.Rounded.WifiOff,
                        contentDescription = null,
                        tint = if (effectiveIp != null) MaterialTheme.colorScheme.primary else statusColors.warning,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = stringResource(R.string.network_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = if (serverListening) statusColors.okContainer else statusColors.secoContainer
                ) {
                    Text(
                        text = when {
                            serverError != null -> stringResource(R.string.network_server_error, wifiConfig.port)
                            serverListening -> stringResource(R.string.network_server_listening, wifiConfig.port)
                            else -> "..."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (serverListening) statusColors.ok else statusColors.seco,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.network_host_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = effectiveIp ?: stringResource(R.string.network_no_wifi),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (effectiveIp != null) {
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                onCopyIp(effectiveIp)
                                copiedRecently = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("copy_ip_button")
                        ) {
                            Icon(
                                imageVector = if (copiedRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.network_copy_ip),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (copiedRecently) R.string.network_copied else R.string.network_copy_ip
                                )
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lan,
                    contentDescription = null,
                    tint = if (connectedClientIp != null) statusColors.ok else statusColors.idle,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (connectedClientIp != null) {
                        stringResource(R.string.network_client_connected, connectedClientIp)
                    } else {
                        stringResource(R.string.network_client_idle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (connectedClientIp != null) statusColors.ok else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            OutlinedTextField(
                value = ssidInput,
                onValueChange = { ssidInput = it.take(32) },
                label = { Text(stringResource(R.string.network_ssid_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_ssid_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.network_custom_host_toggle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Switch(
                    checked = useCustomHost,
                    onCheckedChange = { useCustomHost = it },
                    modifier = Modifier.testTag("wifi_custom_host_switch")
                )
            }

            if (useCustomHost) {
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it.take(45) },
                    label = { Text(stringResource(R.string.network_host_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wifi_host_input")
                )
            }

            OutlinedTextField(
                value = portInput,
                onValueChange = { value ->
                    portInput = value.filter { it.isDigit() }.take(5)
                    portError = false
                },
                label = { Text(stringResource(R.string.network_port_label)) },
                isError = portError,
                supportingText = if (portError) {
                    { Text(stringResource(R.string.network_port_error)) }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_port_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onResetPreset()
                        ssidInput = LocalWifiConfig.DEFAULT_SSID
                        hostInput = LocalWifiConfig.DEFAULT_HOST
                        useCustomHost = false
                        portInput = LocalWifiConfig.DEFAULT_PORT.toString()
                        portError = false
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reset_wifi_config_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.wifi_config_reset))
                }

                Button(
                    onClick = {
                        val parsedPort = portInput.toIntOrNull()
                        if (parsedPort == null || parsedPort !in 1024..65535) {
                            portError = true
                        } else {
                            onSaveConfig(ssidInput, hostInput, useCustomHost, parsedPort)
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("save_wifi_config_button")
                ) {
                    Text(text = stringResource(R.string.wifi_config_save))
                }
            }
        }
    }
}
