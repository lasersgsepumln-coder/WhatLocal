package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.example.data.db.PeerEntity
import com.example.ui.components.AvatarCircle
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FingerprintBadge
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusOnline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    pairedPeers: List<PeerEntity>,
    connectedPeerIds: Set<String>,
    onStartChat: (PeerEntity) -> Unit,
    onStartVoiceCall: (PeerEntity) -> Unit,
    onStartVideoCall: (PeerEntity) -> Unit,
    onRenamePeer: (String, String) -> Unit,
    onUpdatePeerAvatar: (String, Uri) -> Unit,
    onToggleBlockPeer: (PeerEntity) -> Unit,
    onDeletePeer: (PeerEntity) -> Unit,
    onOpenConnect: () -> Unit
) {
    var renamingPeer by remember { mutableStateOf<PeerEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var avatarTargetId by remember { mutableStateOf<String?>(null) }
    var deletingPeer by remember { mutableStateOf<PeerEntity?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val id = avatarTargetId
        if (uri != null && id != null) {
            onUpdatePeerAvatar(id, uri)
        }
        avatarTargetId = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.nav_contacts),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Dispositivos emparejados · Sin teléfono",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenConnect,
                        modifier = Modifier.testTag("contacts_add_button")
                    ) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = "Emparejar dispositivo")
                    }
                }
            )

            if (pairedPeers.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Rounded.PeopleOutline,
                    title = stringResource(R.string.empty_contacts_title),
                    subtitle = stringResource(R.string.empty_contacts_subtitle),
                    modifier = Modifier.weight(1f)
                ) {
                    Button(
                        onClick = onOpenConnect,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("contacts_empty_pair_btn")
                    ) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Emparejar dispositivo")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(pairedPeers, key = { it.deviceId }) { peer ->
                        val isOnline = connectedPeerIds.contains(peer.deviceId)
                        var menuOpen by remember { mutableStateOf(false) }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onStartChat(peer) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    AvatarCircle(
                                        name = peer.effectiveName,
                                        avatarPath = peer.avatarPath,
                                        size = 50.dp,
                                        isOnline = isOnline
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = peer.effectiveName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val statusLabel = when {
                                            peer.isBlocked -> "Bloqueado"
                                            isOnline -> "Conectado · ${peer.ipAddress}"
                                            peer.ipAddress.isNotBlank() -> "Desconectado · ${peer.ipAddress}"
                                            else -> "Desconectado"
                                        }
                                        Text(
                                            text = statusLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = when {
                                                peer.isBlocked -> StatusDanger
                                                isOnline -> StatusOnline
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    IconButton(
                                        onClick = { onStartChat(peer) },
                                        modifier = Modifier.testTag("contact_chat_${peer.deviceId}")
                                    ) {
                                        Icon(
                                            Icons.Rounded.ChatBubbleOutline,
                                            contentDescription = "Chatear",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onStartVoiceCall(peer) },
                                        enabled = isOnline && !peer.isBlocked
                                    ) {
                                        Icon(
                                            Icons.Rounded.Call,
                                            contentDescription = "Llamada de voz",
                                            tint = if (isOnline && !peer.isBlocked) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onStartVideoCall(peer) },
                                        enabled = isOnline && !peer.isBlocked
                                    ) {
                                        Icon(
                                            Icons.Rounded.Videocam,
                                            contentDescription = "Videollamada",
                                            tint = if (isOnline && !peer.isBlocked) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        )
                                    }
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(Icons.Rounded.MoreVert, contentDescription = "Más opciones")
                                    }
                                }
                                if (peer.certFingerprint.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FingerprintBadge(
                                        fingerprint = peer.certFingerprint,
                                        modifier = Modifier.padding(start = 62.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Asignar nombre personalizado") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        renamingPeer = peer
                                        renameText = peer.effectiveName
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Cambiar avatar") },
                                    leadingIcon = { Icon(Icons.Rounded.PhotoCamera, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        avatarTargetId = peer.deviceId
                                        avatarPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (peer.isBlocked) "Desbloquear" else "Bloquear") },
                                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onToggleBlockPeer(peer)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Eliminar contacto", color = StatusDanger) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = StatusDanger)
                                    },
                                    onClick = {
                                        menuOpen = false
                                        deletingPeer = peer
                                    }
                                )
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 78.dp, end = 16.dp)
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onOpenConnect,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("contacts_pair_fab")
        ) {
            Icon(Icons.Rounded.PersonAdd, contentDescription = "Añadir dispositivo")
        }
    }

    renamingPeer?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingPeer = null },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Nombre personalizado") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Nombre visible") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenamePeer(target.deviceId, renameText)
                        renamingPeer = null
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { renamingPeer = null }) { Text("Cancelar") }
            }
        )
    }

    deletingPeer?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingPeer = null },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Eliminar contacto") },
            text = { Text("Se eliminará ${target.effectiveName} y su historial de conversación local.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePeer(target)
                        deletingPeer = null
                    }
                ) { Text("Eliminar", color = StatusDanger) }
            },
            dismissButton = {
                TextButton(onClick = { deletingPeer = null }) { Text("Cancelar") }
            }
        )
    }
}
