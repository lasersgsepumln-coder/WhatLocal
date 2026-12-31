package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.network.NetworkUtils
import com.example.data.db.CallRecordEntity
import com.example.data.db.CallStatuses
import com.example.ui.components.AvatarCircle
import com.example.ui.components.EmptyStatePanel
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusOnline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallsScreen(
    callRecords: List<CallRecordEntity>,
    connectedPeerIds: Set<String>,
    onStartVoiceCall: (String, String) -> Unit,
    onStartVideoCall: (String, String) -> Unit,
    onClearHistory: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            title = {
                Column {
                    Text(
                        text = stringResource(R.string.nav_calls),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Audio y vídeo directo por red local",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                if (callRecords.isNotEmpty()) {
                    IconButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.testTag("calls_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Limpiar historial"
                        )
                    }
                }
            }
        )

        if (callRecords.isEmpty()) {
            EmptyStatePanel(
                icon = Icons.Rounded.Call,
                title = stringResource(R.string.empty_calls_title),
                subtitle = stringResource(R.string.empty_calls_subtitle),
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(callRecords, key = { it.id }) { record ->
                    val isOnline = connectedPeerIds.contains(record.peerId)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AvatarCircle(
                            name = record.peerName,
                            size = 48.dp,
                            isOnline = isOnline
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = record.peerName,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (record.status == CallStatuses.MISSED || record.status == CallStatuses.REJECTED)
                                    StatusDanger else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val (icon, tint) = when {
                                    record.status == CallStatuses.MISSED ->
                                        Icons.AutoMirrored.Rounded.CallMissed to StatusDanger
                                    record.status == CallStatuses.REJECTED || record.status == CallStatuses.FAILED ->
                                        Icons.AutoMirrored.Rounded.CallMissed to StatusDanger
                                    record.isIncoming ->
                                        Icons.AutoMirrored.Rounded.CallReceived to StatusOnline
                                    else ->
                                        Icons.AutoMirrored.Rounded.CallMade to MaterialTheme.colorScheme.primary
                                }
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(16.dp)
                                )
                                val statusLabel = when (record.status) {
                                    CallStatuses.COMPLETED -> NetworkUtils.formatDuration(record.durationSeconds)
                                    CallStatuses.MISSED -> "Perdida"
                                    CallStatuses.REJECTED -> "Rechazada"
                                    else -> "Sin conexión"
                                }
                                Text(
                                    text = "${NetworkUtils.formatConversationTime(record.startedAt)} · $statusLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { onStartVoiceCall(record.peerId, record.peerName) },
                            enabled = isOnline,
                            modifier = Modifier.testTag("call_retry_voice_${record.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Llamada de voz",
                                tint = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            )
                        }
                        IconButton(
                            onClick = { onStartVideoCall(record.peerId, record.peerName) },
                            enabled = isOnline,
                            modifier = Modifier.testTag("call_retry_video_${record.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = "Videollamada",
                                tint = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            )
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(start = 76.dp, end = 16.dp)
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Limpiar historial") },
            text = { Text("¿Deseas eliminar todos los registros de llamadas locales?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearHistory()
                    }
                ) { Text("Eliminar", color = StatusDanger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancelar") }
            }
        )
    }
}
