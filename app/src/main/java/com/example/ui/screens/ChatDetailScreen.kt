package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.network.NetworkUtils
import com.example.data.db.AttachmentEntity
import com.example.data.db.ConversationEntity
import com.example.data.db.GroupMemberEntity
import com.example.data.db.MessageEntity
import com.example.data.db.MessageKinds
import com.example.data.db.TransferStates
import com.example.ui.components.AvatarCircle
import com.example.ui.components.MessageStatusIcon
import com.example.ui.components.fileIconFor
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

private val QUICK_EMOJIS = listOf("👍", "❤️", "😂", "🔥", "🎉", "👌")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    conversation: ConversationEntity?,
    messages: List<MessageEntity>,
    attachments: List<AttachmentEntity>,
    groupMembers: List<GroupMemberEntity>,
    connectedPeerIds: Set<String>,
    onBack: () -> Unit,
    onSendMessage: (String, MessageEntity?) -> Unit,
    onSendFile: (Uri) -> Unit,
    onCancelTransfer: (AttachmentEntity) -> Unit,
    onRetryTransfer: (AttachmentEntity) -> Unit,
    onOpenAttachment: (AttachmentEntity) -> Unit,
    onShareAttachment: (AttachmentEntity) -> Unit,
    onToggleReaction: (MessageEntity, String) -> Unit,
    onDeleteMessage: (MessageEntity) -> Unit,
    onStartVoiceCall: (String, String) -> Unit,
    onStartVideoCall: (String, String) -> Unit,
    onOpenGroupInfo: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var inputText by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<MessageEntity?>(null) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var actionTargetMessage by remember { mutableStateOf<MessageEntity?>(null) }

    val attachmentMap = remember(attachments) { attachments.associateBy { it.id } }

    val visibleMessages = remember(messages, searchQuery) {
        if (searchQuery.isBlank()) messages
        else messages.filter { !it.isDeleted && it.content.contains(searchQuery, ignoreCase = true) }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onSendFile) }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onSendFile) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val isDirectOnline = conversation?.let { !it.isGroup && it.peerId != null && connectedPeerIds.contains(it.peerId) } == true
    val onlineGroupCount = remember(groupMembers, connectedPeerIds) {
        groupMembers.count { connectedPeerIds.contains(it.peerId) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
            },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { if (conversation?.isGroup == true) onOpenGroupInfo() }
                ) {
                    AvatarCircle(
                        name = conversation?.title ?: "Chat",
                        avatarPath = conversation?.avatarPath,
                        size = 40.dp,
                        isGroup = conversation?.isGroup == true,
                        isOnline = if (conversation?.isGroup == false) isDirectOnline else null
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = conversation?.title ?: "Conversación",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = if (conversation?.isGroup == true) {
                            "${groupMembers.size} miembros · $onlineGroupCount conectados"
                        } else if (isDirectOnline) {
                            "En línea · Cifrado TLS"
                        } else {
                            "Sin conexión local"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isDirectOnline || onlineGroupCount > 0) StatusOnline
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            actions = {
                IconButton(
                    onClick = { searchOpen = !searchOpen },
                    modifier = Modifier.testTag("chat_search_button")
                ) {
                    Icon(
                        if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "Buscar mensajes"
                    )
                }
                if (conversation?.isGroup == true) {
                    IconButton(onClick = onOpenGroupInfo) {
                        Icon(Icons.Rounded.Group, contentDescription = "Información del grupo")
                    }
                } else if (conversation?.peerId != null) {
                    IconButton(
                        onClick = { onStartVoiceCall(conversation.peerId, conversation.title) },
                        enabled = isDirectOnline,
                        modifier = Modifier.testTag("chat_voice_call_button")
                    ) {
                        Icon(
                            Icons.Rounded.Call,
                            contentDescription = "Llamada de voz",
                            tint = if (isDirectOnline) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                    IconButton(
                        onClick = { onStartVideoCall(conversation.peerId, conversation.title) },
                        enabled = isDirectOnline,
                        modifier = Modifier.testTag("chat_video_call_button")
                    ) {
                        Icon(
                            Icons.Rounded.Videocam,
                            contentDescription = "Videollamada",
                            tint = if (isDirectOnline) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                }
            }
        )

        AnimatedVisibility(visible = searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar en esta conversación...") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // Messages list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(visibleMessages, key = { it.id }) { msg ->
                val attachment = msg.attachmentId?.let { attachmentMap[it] }
                MessageBubble(
                    message = msg,
                    attachment = attachment,
                    showSenderName = conversation?.isGroup == true && !msg.isOutgoing,
                    onLongPress = { actionTargetMessage = msg },
                    onTapAttachment = { att -> onOpenAttachment(att) },
                    onCancelTransfer = { att -> onCancelTransfer(att) },
                    onRetryTransfer = { att -> onRetryTransfer(att) },
                    onShareAttachment = { att -> onShareAttachment(att) }
                )
            }
        }

        // Reply Preview Bar
        AnimatedVisibility(visible = replyingTo != null) {
            replyingTo?.let { reply ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(34.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Respondiendo a ${reply.senderName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = reply.content.ifBlank { reply.type },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { replyingTo = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancelar respuesta")
                        }
                    }
                }
            }
        }

        // Input Composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Box {
                    IconButton(
                        onClick = { attachMenuOpen = true },
                        modifier = Modifier.testTag("chat_attach_button")
                    ) {
                        Icon(
                            Icons.Rounded.AttachFile,
                            contentDescription = "Adjuntar archivo",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    DropdownMenu(
                        expanded = attachMenuOpen,
                        onDismissRequest = { attachMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Foto o vídeo (Galería)") },
                            leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                            onClick = {
                                attachMenuOpen = false
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Documento, audio, ZIP, APK...") },
                            leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null) },
                            onClick = {
                                attachMenuOpen = false
                                documentPicker.launch(arrayOf("*/*"))
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Mensaje cifrado local...") },
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = CircleShape,
                    color = if (inputText.isNotBlank()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = inputText.isNotBlank()) {
                            onSendMessage(inputText, replyingTo)
                            inputText = ""
                            replyingTo = null
                            coroutineScope.launch {
                                if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
                            }
                        }
                        .testTag("chat_send_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Enviar mensaje",
                            tint = if (inputText.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // Message Actions Sheet
    actionTargetMessage?.let { msg ->
        ModalBottomSheet(
            onDismissRequest = { actionTargetMessage = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                if (!msg.isDeleted) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        QUICK_EMOJIS.forEach { emoji ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onToggleReaction(msg, emoji)
                                        actionTargetMessage = null
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(emoji, fontSize = 20.sp)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    ActionSheetItem(
                        icon = Icons.AutoMirrored.Rounded.Reply,
                        label = "Responder",
                        onClick = {
                            replyingTo = msg
                            actionTargetMessage = null
                        }
                    )
                    ActionSheetItem(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copiar texto",
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("WhatLocal", msg.content))
                            onShowMessage("Mensaje copiado")
                            actionTargetMessage = null
                        }
                    )
                    ActionSheetItem(
                        icon = Icons.Rounded.Share,
                        label = "Compartir mensaje",
                        onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, msg.content)
                            }
                            runCatching { context.startActivity(Intent.createChooser(share, "Compartir")) }
                            actionTargetMessage = null
                        }
                    )
                }
                ActionSheetItem(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Eliminar mensaje",
                    tint = StatusDanger,
                    onClick = {
                        onDeleteMessage(msg)
                        actionTargetMessage = null
                    }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ActionSheetItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    attachment: AttachmentEntity?,
    showSenderName: Boolean,
    onLongPress: () -> Unit,
    onTapAttachment: (AttachmentEntity) -> Unit,
    onCancelTransfer: (AttachmentEntity) -> Unit,
    onRetryTransfer: (AttachmentEntity) -> Unit,
    onShareAttachment: (AttachmentEntity) -> Unit
) {
    val alignment = if (message.isOutgoing) Alignment.End else Alignment.Start
    val bubbleColor = if (message.isOutgoing) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val shape = if (message.isOutgoing) {
        RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
    } else {
        RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
    }

    val reactions = remember(message.reactionsJson) { parseReactions(message.reactionsJson) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            color = bubbleColor,
            shape = shape,
            tonalElevation = 1.dp,
            modifier = Modifier
                .widthIn(max = 296.dp)
                .combinedClickable(
                    onClick = { if (attachment != null && attachment.transferState == TransferStates.COMPLETED) onTapAttachment(attachment) },
                    onLongClick = onLongPress
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (showSenderName) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }

                if (!message.replyPreview.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = message.replyPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (message.isDeleted) {
                    Text(
                        text = "Mensaje eliminado",
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (attachment != null) {
                    AttachmentBubbleContent(
                        attachment = attachment,
                        kind = message.type,
                        onOpen = { onTapAttachment(attachment) },
                        onCancel = { onCancelTransfer(attachment) },
                        onRetry = { onRetryTransfer(attachment) },
                        onShare = { onShareAttachment(attachment) }
                    )
                } else {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = NetworkUtils.formatShortTime(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (message.isOutgoing) {
                        MessageStatusIcon(status = message.status)
                    }
                }
            }
        }

        if (reactions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                reactions.forEach { (emoji, count) ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentBubbleContent(
    attachment: AttachmentEntity,
    kind: String,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onShare: () -> Unit
) {
    val fileModel = remember(attachment.localPath) {
        if (attachment.localPath.isNotBlank() && File(attachment.localPath).exists()) File(attachment.localPath)
        else null
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (kind == MessageKinds.IMAGE && fileModel != null) {
            AsyncImage(
                model = fileModel,
                contentDescription = attachment.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpen)
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                .clickable(enabled = attachment.transferState == TransferStates.COMPLETED, onClick = onOpen)
                .padding(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (attachment.isApk) StatusWarning.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = fileIconFor(attachment.fileName, kind),
                    contentDescription = null,
                    tint = if (attachment.isApk) StatusWarning else MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val statusStr = when (attachment.transferState) {
                    TransferStates.AWAITING_CONFIRMATION -> "Esperando confirmación..."
                    TransferStates.TRANSFERRING -> "${NetworkUtils.formatBytes(attachment.bytesTransferred)} / ${NetworkUtils.formatBytes(attachment.sizeBytes)} · ${NetworkUtils.formatSpeed(attachment.speedBytesPerSec)}"
                    TransferStates.COMPLETED -> NetworkUtils.formatBytes(attachment.sizeBytes)
                    TransferStates.CANCELLED -> "Cancelado"
                    TransferStates.REJECTED -> "Rechazado"
                    TransferStates.FAILED -> "Error en transferencia"
                    else -> NetworkUtils.formatBytes(attachment.sizeBytes)
                }
                Text(
                    text = statusStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (attachment.transferState) {
                TransferStates.TRANSFERRING, TransferStates.AWAITING_CONFIRMATION -> {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Cancel, contentDescription = "Cancelar", tint = StatusDanger)
                    }
                }
                TransferStates.FAILED, TransferStates.CANCELLED -> {
                    if (!attachment.isIncoming) {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reintentar", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                TransferStates.COMPLETED -> {
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, contentDescription = "Compartir archivo", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (attachment.transferState == TransferStates.TRANSFERRING && attachment.sizeBytes > 0L) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (attachment.bytesTransferred.toFloat() / attachment.sizeBytes.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }

        if (attachment.isApk) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = StatusWarning,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "APK sin instalar · Toca para revisar advertencia",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarning
                )
            }
        }
    }
}

private fun parseReactions(raw: String): Map<String, Int> {
    val counts = linkedMapOf<String, Int>()
    runCatching {
        val json = JSONObject(raw)
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val emoji = json.optString(k, "")
            if (emoji.isNotBlank()) counts[emoji] = (counts[emoji] ?: 0) + 1
        }
    }
    return counts
}
