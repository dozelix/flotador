package com.dozelix.flotador.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dozelix.flotador.R
import com.dozelix.flotador.data.local.CommandLogEntity
import com.dozelix.flotador.data.local.ReadingEntity
import com.dozelix.flotador.ui.theme.LocalStatusColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySheet(
    readings: List<ReadingEntity>,
    commands: List<CommandLogEntity>,
    pendingSyncCount: Int,
    invalidFramesCount: Int,
    lastInvalidReason: String?,
    onSyncNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statusColors = LocalStatusColors.current
    var selectedTab by remember { mutableIntStateOf(0) }

    val formatter = remember {
        DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.history_button_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (pendingSyncCount > 0) {
                            stringResource(R.string.history_pending_badge, pendingSyncCount)
                        } else {
                            stringResource(R.string.history_all_synced)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (pendingSyncCount > 0) statusColors.warning else statusColors.ok
                    )
                }

                if (pendingSyncCount > 0) {
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = onSyncNow,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sync_now_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.history_sync_now), maxLines = 1)
                    }
                }
            }

            if (invalidFramesCount > 0 && lastInvalidReason != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusColors.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(
                            R.string.history_invalid_frames,
                            invalidFramesCount,
                            lastInvalidReason
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColors.warning,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("history_tab_readings")
                ) {
                    Text(
                        text = stringResource(R.string.history_tab_readings, readings.size),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("history_tab_commands")
                ) {
                    Text(
                        text = stringResource(R.string.history_tab_commands, commands.size),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selectedTab == 0) {
                    if (readings.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.history_empty_readings),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        }
                    } else {
                        items(readings, key = { it.id }) { item ->
                            ReadingRow(item = item, formatter = formatter)
                        }
                    }
                } else {
                    if (commands.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.history_empty_commands),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        }
                    } else {
                        items(commands, key = { it.id }) { log ->
                            CommandRow(log = log, formatter = formatter)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingRow(item: ReadingEntity, formatter: DateTimeFormatter) {
    val statusColors = LocalStatusColors.current
    val levelColor = when (item.nivel) {
        "LLENO", "MEDIO", "OK" -> statusColors.ok
        "SECO" -> statusColors.seco
        else -> statusColors.warning
    }
    val timeText = formatter.format(Instant.ofEpochMilli(item.recordedAtMillis))

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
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
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = item.nivel,
                        style = MaterialTheme.typography.labelLarge,
                        color = levelColor
                    )
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.bufferedFromFlash) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = statusColors.warning,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = stringResource(
                            if (item.bufferedFromFlash) R.string.history_source_flash else R.string.history_source_live
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (item.synced) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                    contentDescription = null,
                    tint = if (item.synced) statusColors.ok else statusColors.warning,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(
                        if (item.synced) R.string.history_synced_tag else R.string.history_pending_tag
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.synced) statusColors.ok else statusColors.warning
                )
            }
        }
    }
}

@Composable
private fun CommandRow(log: CommandLogEntity, formatter: DateTimeFormatter) {
    val statusColors = LocalStatusColors.current
    val (badgeColor, badgeBg) = when (log.status) {
        "ACK" -> statusColors.ok to statusColors.okContainer
        "ERR", "NO_LINK" -> statusColors.seco to statusColors.secoContainer
        else -> statusColors.warning to statusColors.warningContainer
    }
    val timeMillis = log.respondedAtMillis ?: log.createdAtMillis
    val timeText = formatter.format(Instant.ofEpochMilli(timeMillis))

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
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
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "#${log.seq} ${log.command} (${log.value})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${log.detail} • $timeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = badgeBg
            ) {
                Text(
                    text = log.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
