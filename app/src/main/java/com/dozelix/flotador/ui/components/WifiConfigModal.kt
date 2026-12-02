package com.dozelix.flotador.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
    reconnectInSeconds: Int?,
    serverError: String?,
    connectedClientIp: String?,
    onSaveConfig: (
        ssid: String,
        hostOverride: String,
        useCustomHost: Boolean,
        port: Int,
        hmacSecret: String
    ) -> Unit,
    onResetPreset: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statusColors = LocalStatusColors.current

    var ssidInput by remember(wifiConfig) { mutableStateOf(wifiConfig.ssid) }
    var hostInput by remember(wifiConfig) { mutableStateOf(wifiConfig.hostOverride) }
    var useCustomHost by remember(wifiConfig) { mutableStateOf(wifiConfig.useCustomHost) }
    var portInput by remember(wifiConfig) { mutableStateOf(wifiConfig.port.toString()) }
    var hmacInput by remember(wifiConfig) { mutableStateOf(wifiConfig.hmacSecret) }
    var secretVisible by remember { mutableStateOf(false) }

    var portError by remember { mutableStateOf(false) }
    var hmacError by remember { mutableStateOf(false) }
    var copiedIpRecently by remember { mutableStateOf(false) }
    var copiedTokenRecently by remember { mutableStateOf(false) }
    var resetFeedbackVisible by remember { mutableStateOf(false) }

    LaunchedEffect(copiedIpRecently) {
        if (copiedIpRecently) {
            delay(2_000L)
            copiedIpRecently = false
        }
    }

    LaunchedEffect(copiedTokenRecently) {
        if (copiedTokenRecently) {
            delay(2_000L)
            copiedTokenRecently = false
        }
    }

    LaunchedEffect(resetFeedbackVisible) {
        if (resetFeedbackVisible) {
            delay(2_200L)
            resetFeedbackVisible = false
        }
    }

    val effectiveIp = if (useCustomHost) {
        hostInput.trim().ifBlank { LocalWifiConfig.DEFAULT_HOST }
    } else {
        LocalWifiConfig.DEFAULT_HOST
    }
    val hostCaption = if (detectedWifiIp != null) {
        "$effectiveIp (Wi-Fi móvil: $detectedWifiIp)"
    } else {
        "$effectiveIp (${stringResource(R.string.network_no_wifi)})"
    }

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
                .navigationBarsPadding()
                .imePadding(),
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
                        imageVector = if (detectedWifiIp != null || useCustomHost) Icons.Rounded.Router else Icons.Rounded.WifiOff,
                        contentDescription = null,
                        tint = if (detectedWifiIp != null || useCustomHost) MaterialTheme.colorScheme.primary else statusColors.warning,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = stringResource(R.string.network_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = when {
                        connectedClientIp != null -> statusColors.okContainer
                        reconnectInSeconds != null -> statusColors.warningContainer
                        serverListening -> MaterialTheme.colorScheme.primaryContainer
                        else -> statusColors.secoContainer
                    }
                ) {
                    Text(
                        text = when {
                            connectedClientIp != null -> stringResource(R.string.network_server_listening, wifiConfig.port)
                            reconnectInSeconds != null -> stringResource(R.string.network_reconnecting_sec, reconnectInSeconds)
                            serverListening -> stringResource(R.string.network_server_listening, wifiConfig.port)
                            else -> stringResource(R.string.network_server_error, wifiConfig.port)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            connectedClientIp != null -> statusColors.ok
                            reconnectInSeconds != null -> statusColors.warning
                            serverListening -> MaterialTheme.colorScheme.primary
                            else -> statusColors.seco
                        },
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
                            text = hostCaption,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = {
                            onCopyText("AP_HOST", effectiveIp)
                            copiedIpRecently = true
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("copy_ip_button")
                    ) {
                        Icon(
                            imageVector = if (copiedIpRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.network_copy_ip),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (copiedIpRecently) R.string.network_copied else R.string.network_copy_ip
                            ),
                            maxLines = 1
                        )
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
                    text = when {
                        connectedClientIp != null -> stringResource(R.string.network_client_connected, connectedClientIp)
                        reconnectInSeconds != null -> stringResource(R.string.network_client_reconnecting, reconnectInSeconds)
                        else -> stringResource(R.string.network_client_idle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (connectedClientIp != null) statusColors.ok else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            // Token HMAC-SHA256 protegido con Android Keystore
            OutlinedTextField(
                value = hmacInput,
                onValueChange = {
                    hmacInput = it.take(64)
                    hmacError = false
                },
                label = { Text(stringResource(R.string.network_hmac_label)) },
                placeholder = { Text(stringResource(R.string.network_hmac_placeholder)) },
                isError = hmacError,
                supportingText = {
                    Text(
                        text = stringResource(
                            if (hmacError) R.string.network_hmac_error else R.string.network_keystore_note
                        )
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    IconButton(onClick = { secretVisible = !secretVisible }) {
                        Icon(
                            imageVector = if (secretVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null
                        )
                    }
                },
                visualTransformation = if (secretVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hmac_secret_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        hmacInput = LocalWifiConfig.generateSecureSecret()
                        hmacError = false
                        secretVisible = true
                    },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("generate_hmac_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.network_hmac_generate),
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (hmacInput.isNotBlank()) {
                            onCopyText("HMAC_SHARED_SECRET", hmacInput.trim())
                            copiedTokenRecently = true
                        }
                    },
                    enabled = hmacInput.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("copy_hmac_button")
                ) {
                    Icon(
                        imageVector = if (copiedTokenRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (copiedTokenRecently) R.string.network_copied else R.string.network_hmac_copy
                        ),
                        maxLines = 1
                    )
                }
            }

            OutlinedTextField(
                value = ssidInput,
                onValueChange = { ssidInput = it.take(32) },
                label = { Text(stringResource(R.string.network_ssid_label)) },
                placeholder = { Text(stringResource(R.string.network_ssid_placeholder)) },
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
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = useCustomHost,
                    onCheckedChange = { useCustomHost = it },
                    modifier = Modifier.testTag("wifi_custom_host_switch")
                )
            }

            AnimatedVisibility(visible = useCustomHost) {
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

            AnimatedVisibility(visible = resetFeedbackVisible) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.okContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.wifi_config_reset_done),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.ok,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val parsedPort = portInput.toIntOrNull()
                        val portValid = parsedPort != null && parsedPort in 1024..65535
                        val secretValid = hmacInput.isBlank() || LocalWifiConfig.isStrongSecret(hmacInput)
                        if (!portValid) portError = true
                        if (!secretValid) hmacError = true
                        if (portValid && secretValid) {
                            onSaveConfig(ssidInput, hostInput, useCustomHost, parsedPort!!, hmacInput)
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("save_wifi_config_button")
                ) {
                    Text(text = stringResource(R.string.wifi_config_save), maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        onResetPreset()
                        ssidInput = ""
                        hostInput = LocalWifiConfig.DEFAULT_HOST
                        useCustomHost = false
                        portInput = LocalWifiConfig.DEFAULT_PORT.toString()
                        hmacInput = ""
                        portError = false
                        hmacError = false
                        resetFeedbackVisible = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("reset_wifi_config_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.wifi_config_reset), maxLines = 1)
                }
            }
        }
    }
}
