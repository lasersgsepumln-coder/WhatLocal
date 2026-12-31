package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.db.ConversationEntity
import com.example.data.db.GroupMemberEntity
import com.example.data.db.PeerEntity
import com.example.ui.components.AvatarCircle
import com.example.ui.components.EmptyStatePanel
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusOnline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupCreateScreen(
    pairedPeers: List<PeerEntity>,
    connectedPeerIds: Set<String>,
    onBack: () -> Unit,
    onCreateGroup: (String, Uri?, List<PeerEntity>) -> Unit
) {
    var groupName by remember { mutableStateOf("") }
    var avatarUri by remember { mutableStateOf<Uri?>(null) }
    val selectedIds = remember { mutableStateListOf<String>() }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) avatarUri = uri }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
            },
            title = { Text("Nuevo grupo local", style = MaterialTheme.typography.titleLarge) }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .clickable {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                ) {
                    Icon(
                        Icons.Rounded.PhotoCamera,
                        contentDescription = "Elegir imagen del grupo",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Nombre del grupo") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("group_name_input")
                )
            }

            if (avatarUri != null) {
                Text("Imagen seleccionada correctamente", style = MaterialTheme.typography.labelSmall, color = StatusOnline)
            }

            Text(
                text = "Selecciona dispositivos emparejados (${selectedIds.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )

            if (pairedPeers.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Rounded.GroupAdd,
                    title = "No hay dispositivos emparejados",
                    subtitle = "Primero empareja al menos un dispositivo para poder crear un grupo local.",
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(pairedPeers, key = { it.deviceId }) { peer ->
                        val checked = selectedIds.contains(peer.deviceId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(peer.deviceId) else selectedIds.add(peer.deviceId)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarCircle(
                                name = peer.effectiveName,
                                avatarPath = peer.avatarPath,
                                size = 44.dp,
                                isOnline = connectedPeerIds.contains(peer.deviceId)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(peer.effectiveName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (connectedPeerIds.contains(peer.deviceId)) "Conectado" else "Desconectado",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (connectedPeerIds.contains(peer.deviceId)) StatusOnline
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (checked) selectedIds.remove(peer.deviceId) else selectedIds.add(peer.deviceId)
                                }
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }

            Button(
                onClick = {
                    val chosen = pairedPeers.filter { selectedIds.contains(it.deviceId) }
                    onCreateGroup(groupName, avatarUri, chosen)
                },
                enabled = groupName.isNotBlank() && selectedIds.isNotEmpty(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("create_group_confirm_button")
            ) {
                Text("Crear grupo")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInfoScreen(
    conversation: ConversationEntity?,
    members: List<GroupMemberEntity>,
    pairedPeers: List<PeerEntity>,
    connectedPeerIds: Set<String>,
    localDeviceId: String,
    onBack: () -> Unit,
    onAddMember: (PeerEntity) -> Unit,
    onRemoveMember: (String) -> Unit
) {
    var addDialogOpen by remember { mutableStateOf(false) }
    val memberIds = remember(members) { members.map { it.peerId }.toSet() }
    val candidates = remember(pairedPeers, memberIds) {
        pairedPeers.filter { !memberIds.contains(it.deviceId) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
            },
            title = { Text("Información del grupo", style = MaterialTheme.typography.titleLarge) }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AvatarCircle(
                        name = conversation?.title ?: "Grupo",
                        avatarPath = conversation?.avatarPath,
                        size = 84.dp,
                        isGroup = true
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(conversation?.title ?: "Grupo local", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${members.size} participante(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    FilledTonalButton(
                        onClick = { addDialogOpen = true },
                        enabled = candidates.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Añadir participante")
                    }
                }
            }

            items(members, key = { it.peerId }) { member ->
                val isSelf = member.peerId == localDeviceId
                val isOnline = isSelf || connectedPeerIds.contains(member.peerId)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AvatarCircle(name = member.displayName, size = 44.dp, isOnline = isOnline)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isSelf) "${member.displayName} (Tú)" else member.displayName,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (isOnline) "Conectado" else "Sin conexión local",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOnline) StatusOnline else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isSelf) {
                            IconButton(onClick = { onRemoveMember(member.peerId) }) {
                                Icon(
                                    Icons.Rounded.PersonRemove,
                                    contentDescription = "Quitar participante",
                                    tint = StatusDanger
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (addDialogOpen) {
        AlertDialog(
            onDismissRequest = { addDialogOpen = false },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Añadir al grupo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    candidates.forEach { peer ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAddMember(peer)
                                    addDialogOpen = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarCircle(name = peer.effectiveName, size = 38.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(peer.effectiveName, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addDialogOpen = false }) { Text("Cerrar") }
            }
        )
    }
}
