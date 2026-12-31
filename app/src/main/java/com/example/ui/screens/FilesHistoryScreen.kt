package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.core.network.NetworkUtils
import com.example.data.db.AttachmentEntity
import com.example.data.db.MessageKinds
import com.example.data.db.TransferStates
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.fileIconFor
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesHistoryScreen(
    attachments: List<AttachmentEntity>,
    onBack: () -> Unit,
    onOpenAttachment: (AttachmentEntity) -> Unit,
    onShareAttachment: (AttachmentEntity) -> Unit,
    onDeleteAttachment: (AttachmentEntity) -> Unit
) {
    var filter by remember { mutableStateOf("all") }
    val filters = listOf(
        "all" to "Todos",
        "images" to "Imágenes",
        "media" to "Multimedia",
        "docs" to "Documentos",
        "apk" to "APK"
    )

    val filtered = remember(attachments, filter) {
        attachments.filter { att ->
            val kind = NetworkUtils.classifyMessageKind(att.fileName, att.mimeType)
            when (filter) {
                "images" -> kind == MessageKinds.IMAGE
                "media" -> kind == MessageKinds.VIDEO || kind == MessageKinds.AUDIO
                "docs" -> kind == MessageKinds.DOCUMENT
                "apk" -> att.isApk
                else -> true
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
            },
            title = { Text("Archivos compartidos", style = MaterialTheme.typography.titleLarge) }
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filters) { (id, label) ->
                FilterChip(
                    selected = filter == id,
                    onClick = { filter = id },
                    label = { Text(label) }
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyStatePanel(
                icon = Icons.Rounded.FolderOpen,
                title = "Sin archivos aquí",
                subtitle = "Los archivos enviados y recibidos aparecerán guardados en este historial local.",
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { att ->
                    val kind = NetworkUtils.classifyMessageKind(att.fileName, att.mimeType)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = att.transferState == TransferStates.COMPLETED) {
                                onOpenAttachment(att)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (att.isApk) StatusWarning.copy(alpha = 0.2f)
                                        else MaterialTheme.colorScheme.primaryContainer
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = fileIconFor(att.fileName, kind),
                                    contentDescription = null,
                                    tint = if (att.isApk) StatusWarning else MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(att.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(
                                    text = "${if (att.isIncoming) "Recibido" else "Enviado"} · ${NetworkUtils.formatBytes(att.sizeBytes)} · ${NetworkUtils.formatConversationTime(att.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (att.isApk) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(12.dp))
                                        Text("APK guardado sin instalar", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                                    }
                                }
                            }
                            if (att.transferState == TransferStates.COMPLETED) {
                                IconButton(onClick = { onShareAttachment(att) }) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Compartir")
                                }
                            }
                            IconButton(onClick = { onDeleteAttachment(att) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar", tint = StatusDanger)
                            }
                        }
                    }
                }
            }
        }
    }
}
