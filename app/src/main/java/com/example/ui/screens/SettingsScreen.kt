package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.network.NetworkUtils
import com.example.data.prefs.AppSettings
import com.example.data.repository.StorageUsage
import com.example.ui.components.AvatarCircle
import com.example.ui.components.FingerprintBadge
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AccentOption
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    localFingerprint: String,
    localIp: String,
    activePort: Int,
    storageUsage: StorageUsage,
    onRefreshStorage: () -> Unit,
    onUpdateDeviceName: (String) -> Unit,
    onUpdateAvatar: (Uri) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccent: (AccentOption) -> Unit,
    onSetNotifications: (Boolean) -> Unit,
    onSetAutoDiscovery: (Boolean) -> Unit,
    onSetVisibleOnLan: (Boolean) -> Unit,
    onSetRequireConnConfirm: (Boolean) -> Unit,
    onSetRequireFileConfirm: (Boolean) -> Unit,
    onOpenFilesHistory: () -> Unit,
    onClearReceivedFiles: () -> Unit,
    onDeleteAllConversations: () -> Unit
) {
    LaunchedEffect(Unit) { onRefreshStorage() }

    var nameDialogOpen by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf(settings.deviceName) }
    var clearFilesDialog by remember { mutableStateOf(false) }
    var clearChatsDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onUpdateAvatar(uri) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> onSetNotifications(granted) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            title = { Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.titleLarge) }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Identity Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.clickable {
                                    avatarPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                AvatarCircle(
                                    name = settings.deviceName,
                                    avatarPath = settings.deviceAvatarPath,
                                    size = 64.dp
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .align(Alignment.BottomEnd)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.PhotoCamera,
                                            contentDescription = "Cambiar foto",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = settings.deviceName.ifBlank { "Mi dispositivo" },
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "$localIp:$activePort",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    nameInput = settings.deviceName
                                    nameDialogOpen = true
                                },
                                modifier = Modifier.testTag("settings_edit_name_button")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Editar nombre")
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        FingerprintBadge(fingerprint = localFingerprint)
                    }
                }
            }

            // Appearance
            item {
                SectionHeader("Apariencia")
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                                    modifier = Modifier.testTag("theme_mode_${mode.id}")
                                ) {
                                    Text(mode.label, maxLines = 1)
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text("Color de acento", style = MaterialTheme.typography.titleSmall)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            AccentOption.entries.forEach { option ->
                                val selected = settings.accentOption == option
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(option.primaryDark)
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { onSetAccent(option) }
                                        .testTag("accent_${option.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(Icons.Rounded.Check, contentDescription = option.label, tint = Color.Black)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Discovery & Privacy
            item {
                SectionHeader("Red local y privacidad")
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column {
                        ToggleRow(
                            icon = Icons.Rounded.Visibility,
                            title = "Visible en la red local",
                            subtitle = "Permite que otros equipos te detecten por mDNS",
                            checked = settings.isVisibleOnLan,
                            onCheckedChange = onSetVisibleOnLan
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ToggleRow(
                            icon = Icons.Rounded.Radar,
                            title = "Descubrimiento automático",
                            subtitle = "Buscar dispositivos WhatLocal al abrir la app",
                            checked = settings.autoDiscoveryEnabled,
                            onCheckedChange = onSetAutoDiscovery
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ToggleRow(
                            icon = Icons.Rounded.Security,
                            title = "Confirmar nuevas conexiones",
                            subtitle = "Rechazar dispositivos desconocidos sin aprobación",
                            checked = settings.requireConnectionConfirmation,
                            onCheckedChange = onSetRequireConnConfirm
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ToggleRow(
                            icon = Icons.Rounded.FolderOpen,
                            title = "Confirmar recepción de archivos",
                            subtitle = "Los APK siempre piden confirmación y nunca se instalan solos",
                            checked = settings.requireFileConfirmation,
                            onCheckedChange = onSetRequireFileConfirm
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ToggleRow(
                            icon = Icons.Rounded.Notifications,
                            title = "Notificaciones locales",
                            subtitle = "Avisos de mensajes y llamadas entrantes",
                            checked = settings.notificationsEnabled,
                            onCheckedChange = { enable ->
                                if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onSetNotifications(enable)
                                }
                            }
                        )
                    }
                }
            }

            // Storage & Conversations
            item {
                SectionHeader("Almacenamiento e historial")
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column {
                        NavRow(
                            icon = Icons.Rounded.FolderOpen,
                            title = "Historial de archivos compartidos",
                            subtitle = "${storageUsage.receivedFilesCount} archivo(s) · ${NetworkUtils.formatBytes(storageUsage.receivedFilesBytes)}",
                            onClick = onOpenFilesHistory
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        NavRow(
                            icon = Icons.Rounded.Storage,
                            title = "Uso total local",
                            subtitle = "BD: ${NetworkUtils.formatBytes(storageUsage.databaseBytes)} · Avatares: ${NetworkUtils.formatBytes(storageUsage.avatarsBytes)} · Total: ${NetworkUtils.formatBytes(storageUsage.totalBytes)}",
                            onClick = onRefreshStorage
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        NavRow(
                            icon = Icons.Rounded.DeleteForever,
                            title = "Borrar archivos descargados",
                            subtitle = "Libera espacio de archivos recibidos",
                            tint = StatusDanger,
                            onClick = { clearFilesDialog = true }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        NavRow(
                            icon = Icons.Rounded.DeleteForever,
                            title = "Eliminar todas las conversaciones",
                            subtitle = "Conserva tus contactos emparejados",
                            tint = StatusDanger,
                            onClick = { clearChatsDialog = true }
                        )
                    }
                }
            }

            // About
            item {
                SectionHeader("Información")
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    NavRow(
                        icon = Icons.Rounded.Info,
                        title = "WhatLocal v1.0.0",
                        subtitle = "Protocolo WL1 · TLS 1.2/1.3 · Android 7.0+ (API 24)",
                        onClick = { aboutDialog = true }
                    )
                }
            }
        }
    }

    if (nameDialogOpen) {
        AlertDialog(
            onDismissRequest = { nameDialogOpen = false },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Nombre del dispositivo") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Nombre visible para otros equipos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateDeviceName(nameInput)
                        nameDialogOpen = false
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { nameDialogOpen = false }) { Text("Cancelar") }
            }
        )
    }

    if (clearFilesDialog) {
        AlertDialog(
            onDismissRequest = { clearFilesDialog = false },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Borrar archivos descargados") },
            text = { Text("Se eliminarán los archivos guardados dentro de la carpeta privada de WhatLocal.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearFilesDialog = false
                        onClearReceivedFiles()
                    }
                ) { Text("Borrar", color = StatusDanger) }
            },
            dismissButton = {
                TextButton(onClick = { clearFilesDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (clearChatsDialog) {
        AlertDialog(
            onDismissRequest = { clearChatsDialog = false },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Eliminar conversaciones") },
            text = { Text("Se eliminará todo el historial local de chats y mensajes.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearChatsDialog = false
                        onDeleteAllConversations()
                    }
                ) { Text("Eliminar", color = StatusDanger) }
            },
            dismissButton = {
                TextButton(onClick = { clearChatsDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (aboutDialog) {
        AlertDialog(
            onDismissRequest = { aboutDialog = false },
            shape = RoundedCornerShape(22.dp),
            title = { Text("Acerca de WhatLocal") },
            text = {
                Text(
                    "WhatLocal funciona 100% en tu red local sin Internet, sin cuentas y sin servidores externos.\n\n" +
                        "• Descubrimiento: mDNS / DNS-SD (_whatlocal._tcp.)\n" +
                        "• Transporte: Sockets TCP cifrados con TLS 1.2/1.3 y certificados ECDSA P-256 con verificación de huella SHA-256.\n" +
                        "• Llamadas de voz y vídeo: AudioRecord/AudioTrack PCM 16 kHz + CameraX JPEG en streaming directo sobre el canal TLS local (sin depender de servidores STUN/TURN).\n" +
                        "• Almacenamiento: Room (SQLite) y DataStore estrictamente locales."
                )
            },
            confirmButton = {
                TextButton(onClick = { aboutDialog = false }) { Text("Entendido") }
            }
        )
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (tint == StatusDanger) StatusDanger else MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
