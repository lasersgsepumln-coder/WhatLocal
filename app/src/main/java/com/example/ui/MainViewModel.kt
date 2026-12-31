package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.WhatLocalApp
import com.example.core.call.ActiveCallState
import com.example.core.call.CallPhase
import com.example.core.network.DiscoveredPeer
import com.example.core.network.EnvelopeTypes
import com.example.core.network.IncomingEnvelopeEvent
import com.example.core.network.IncomingFileRequest
import com.example.core.network.NetworkUtils
import com.example.core.network.PairingQrData
import com.example.core.network.PendingPairRequest
import com.example.core.network.ProtocolEnvelope
import com.example.core.network.toJsonArray
import com.example.core.network.toStringList
import com.example.data.db.AttachmentEntity
import com.example.data.db.CallRecordEntity
import com.example.data.db.ConversationEntity
import com.example.data.db.GroupMemberEntity
import com.example.data.db.MessageEntity
import com.example.data.db.MessageKinds
import com.example.data.db.MessageStatuses
import com.example.data.db.PeerEntity
import com.example.data.db.TransferStates
import com.example.data.prefs.AppSettings
import com.example.data.repository.StorageUsage
import com.example.ui.theme.AccentOption
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as WhatLocalApp
    private val container = app.container

    val settings: StateFlow<AppSettings> = container.preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val pairedPeers: StateFlow<List<PeerEntity>> = container.repository.pairedPeers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conversations: StateFlow<List<ConversationEntity>> = container.repository.conversations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allAttachments: StateFlow<List<AttachmentEntity>> = container.repository.allAttachments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val callRecords: StateFlow<List<CallRecordEntity>> = container.repository.callRecords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = container.nsdManager.discoveredPeers
    val isDiscovering: StateFlow<Boolean> = container.nsdManager.isDiscovering
    val discoveryStatus: StateFlow<String> = container.nsdManager.statusMessage
    val connectedPeerIds: StateFlow<Set<String>> = container.networkManager.connectedPeerIds
    val serverRunning: StateFlow<Boolean> = container.networkManager.serverRunning
    val activePort: StateFlow<Int> = container.networkManager.activePort
    val callState: StateFlow<ActiveCallState> = container.callEngine.callState

    private val _pendingPairRequests = MutableStateFlow<List<PendingPairRequest>>(emptyList())
    val pendingPairRequests: StateFlow<List<PendingPairRequest>> = _pendingPairRequests.asStateFlow()

    private val _pendingFileRequests = MutableStateFlow<List<IncomingFileRequest>>(emptyList())
    val pendingFileRequests: StateFlow<List<IncomingFileRequest>> = _pendingFileRequests.asStateFlow()

    private val _localFingerprint = MutableStateFlow("")
    val localFingerprint: StateFlow<String> = _localFingerprint.asStateFlow()

    private val _localIp = MutableStateFlow(NetworkUtils.primaryLocalIp())
    val localIp: StateFlow<String> = _localIp.asStateFlow()

    private val _storageUsage = MutableStateFlow(StorageUsage(0, 0, 0, 0, 0))
    val storageUsage: StateFlow<StorageUsage> = _storageUsage.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _openConversationEvent = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val openConversationEvent: SharedFlow<String> = _openConversationEvent.asSharedFlow()

    private val _apkWarningAttachment = MutableStateFlow<AttachmentEntity?>(null)
    val apkWarningAttachment: StateFlow<AttachmentEntity?> = _apkWarningAttachment.asStateFlow()

    private var activeConversationId: String? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val initSettings = container.preferences.ensureInitialized()
            val fp = container.cryptoManager.initialize(initSettings.deviceId)
            _localFingerprint.value = fp
            _localIp.value = NetworkUtils.primaryLocalIp()

            container.callEngine.setLocalIdentity(initSettings.deviceId, initSettings.deviceName)
            container.networkManager.configure(
                deviceId = initSettings.deviceId,
                displayName = initSettings.deviceName,
                port = initSettings.listenPort,
                pairingCode = initSettings.pairingCode,
                pairingCodeExpiresAt = initSettings.pairingCodeExpiresAt,
                requireConnectionConfirmation = initSettings.requireConnectionConfirmation,
                peerLookup = { peerId -> container.repository.getPeerById(peerId) }
            )
            container.networkManager.startServer(initSettings.listenPort)

            if (initSettings.isVisibleOnLan) {
                container.nsdManager.registerService(
                    deviceId = initSettings.deviceId,
                    displayName = initSettings.deviceName,
                    port = initSettings.listenPort,
                    shortFingerprint = container.cryptoManager.getShortFingerprint()
                )
            }
            if (initSettings.autoDiscoveryEnabled) {
                container.nsdManager.startDiscovery(initSettings.deviceId)
            }

            refreshStorageUsage()
        }

        // Observe settings changes to keep network/NSD identity updated
        viewModelScope.launch {
            settings.collect { s ->
                if (s.deviceId.isNotBlank()) {
                    container.callEngine.setLocalIdentity(s.deviceId, s.deviceName)
                    container.networkManager.updateIdentity(
                        displayName = s.deviceName,
                        pairingCode = s.pairingCode,
                        expiresAt = s.pairingCodeExpiresAt,
                        requireConfirm = s.requireConnectionConfirmation
                    )
                }
            }
        }

        // Observe peer connect/disconnect events
        viewModelScope.launch {
            container.networkManager.peerEvents.collect { evt ->
                val existing = container.repository.getPeerById(evt.peerId)
                if (existing != null && evt.connected) {
                    container.repository.updatePeerEndpoint(evt.peerId, evt.ipAddress, evt.port)
                }
            }
        }

        // Observe incoming call state for notifications
        viewModelScope.launch {
            callState.collect { st ->
                if (st.phase == CallPhase.INCOMING_RINGING && settings.value.notificationsEnabled) {
                    container.notificationHelper.showIncomingCallNotification(st.peerName, st.isVideo)
                } else if (st.phase == CallPhase.ACTIVE || st.phase == CallPhase.IDLE || st.phase == CallPhase.ENDED) {
                    container.notificationHelper.cancelCallNotification()
                }
            }
        }

        // Observe all incoming protocol envelopes
        viewModelScope.launch {
            container.networkManager.incomingEnvelopes.collect { evt ->
                handleIncomingEnvelope(evt)
            }
        }
    }

    fun refreshNetworkInfo() {
        _localIp.value = NetworkUtils.primaryLocalIp()
    }

    fun setActiveConversation(conversationId: String?) {
        activeConversationId = conversationId
        if (conversationId != null) {
            viewModelScope.launch { container.repository.clearUnread(conversationId) }
        }
    }

    fun observeConversation(id: String): Flow<ConversationEntity?> =
        container.repository.observeConversation(id)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        container.repository.observeMessages(conversationId)

    fun observeGroupMembers(conversationId: String): Flow<List<GroupMemberEntity>> =
        container.repository.observeGroupMembers(conversationId)

    fun observeConversationAttachments(conversationId: String): Flow<List<AttachmentEntity>> =
        container.repository.observeConversationAttachments(conversationId)

    fun startDiscovery() {
        _localIp.value = NetworkUtils.primaryLocalIp()
        val id = settings.value.deviceId
        if (id.isNotBlank()) container.nsdManager.startDiscovery(id)
    }

    fun stopDiscovery() {
        container.nsdManager.stopDiscovery()
    }

    fun buildQrPayloadJson(): String {
        val s = settings.value
        val ip = NetworkUtils.primaryLocalIp()
        return PairingQrData(
            deviceId = s.deviceId,
            displayName = s.deviceName,
            ipAddress = ip,
            port = activePort.value,
            fingerprint = _localFingerprint.value,
            pairingCode = s.pairingCode
        ).encode()
    }

    fun regeneratePairingCode() {
        viewModelScope.launch {
            container.preferences.regeneratePairingCode()
            _snackbarEvents.emit("Nuevo código temporal generado")
        }
    }

    fun connectByDiscoveredPeer(peer: DiscoveredPeer) {
        viewModelScope.launch {
            container.networkManager.connectAndPair(
                ip = peer.ipAddress,
                port = peer.port
            ) { result ->
                viewModelScope.launch {
                    result.onSuccess {
                        _snackbarEvents.emit("Conectando con ${peer.displayName} (esperando confirmación)...")
                    }.onFailure { err ->
                        _snackbarEvents.emit("No se pudo conectar: ${err.localizedMessage}")
                    }
                }
            }
        }
    }

    fun connectByIp(ip: String, portText: String, pairingCode: String = "") {
        val port = portText.trim().toIntOrNull() ?: 45454
        viewModelScope.launch {
            container.networkManager.connectAndPair(
                ip = ip.trim(),
                port = port,
                pairingCode = pairingCode.trim()
            ) { result ->
                viewModelScope.launch {
                    result.onSuccess {
                        _snackbarEvents.emit("Canal TLS establecido. Solicitud de emparejamiento enviada.")
                    }.onFailure { err ->
                        _snackbarEvents.emit("Error al conectar: ${err.localizedMessage}")
                    }
                }
            }
        }
    }

    fun connectByQr(rawQr: String) {
        val qr = PairingQrData.decode(rawQr)
        if (qr == null) {
            viewModelScope.launch { _snackbarEvents.emit("Código QR no válido para WhatLocal") }
            return
        }
        viewModelScope.launch {
            container.networkManager.connectAndPair(
                ip = qr.ipAddress,
                port = qr.port,
                expectedFingerprint = qr.fingerprint,
                pairingCode = qr.pairingCode
            ) { result ->
                viewModelScope.launch {
                    result.onSuccess {
                        _snackbarEvents.emit("Emparejando con ${qr.displayName} vía QR cifrado...")
                    }.onFailure { err ->
                        _snackbarEvents.emit("Error QR: ${err.localizedMessage}")
                    }
                }
            }
        }
    }

    fun connectByPairingCode(code: String, optionalIp: String, optionalPort: String) {
        val cleanCode = code.trim().uppercase()
        if (cleanCode.length < 4) {
            viewModelScope.launch { _snackbarEvents.emit("Introduce el código temporal completo") }
            return
        }
        if (optionalIp.isNotBlank()) {
            connectByIp(optionalIp, optionalPort.ifBlank { "45454" }, cleanCode)
            return
        }
        val match = discoveredPeers.value.firstOrNull()
        if (match != null) {
            viewModelScope.launch {
                container.networkManager.connectAndPair(
                    ip = match.ipAddress,
                    port = match.port,
                    pairingCode = cleanCode
                ) { result ->
                    viewModelScope.launch {
                        result.onSuccess {
                            _snackbarEvents.emit("Código enviado a ${match.displayName}")
                        }.onFailure { err ->
                            _snackbarEvents.emit("No se pudo validar: ${err.localizedMessage}")
                        }
                    }
                }
            }
        } else {
            viewModelScope.launch {
                _snackbarEvents.emit("No hay dispositivos detectados aún. Activa la búsqueda automática o indica la IP local.")
            }
        }
    }

    fun approvePairRequest(req: PendingPairRequest) {
        _pendingPairRequests.update { list -> list.filterNot { it.deviceId == req.deviceId } }
        viewModelScope.launch {
            val s = settings.value
            val peer = PeerEntity(
                deviceId = req.deviceId,
                displayName = req.displayName,
                ipAddress = req.ipAddress,
                port = req.port,
                certFingerprint = req.certFingerprint,
                isPaired = true,
                lastSeen = System.currentTimeMillis()
            )
            container.repository.upsertPeer(peer)
            val conv = container.repository.getOrCreateDirectConversation(peer)
            container.networkManager.sendEnvelope(
                req.deviceId,
                ProtocolEnvelope(
                    type = EnvelopeTypes.PAIR_ACCEPT,
                    messageId = UUID.randomUUID().toString(),
                    senderId = s.deviceId,
                    senderName = s.deviceName,
                    payload = JSONObject().apply {
                        put("fp", _localFingerprint.value)
                        put("port", activePort.value)
                    }
                )
            )
            _snackbarEvents.emit("${peer.effectiveName} emparejado con éxito")
            _openConversationEvent.emit(conv.id)
        }
    }

    fun rejectPairRequest(req: PendingPairRequest) {
        _pendingPairRequests.update { list -> list.filterNot { it.deviceId == req.deviceId } }
        viewModelScope.launch {
            val s = settings.value
            container.networkManager.sendEnvelope(
                req.deviceId,
                ProtocolEnvelope(
                    type = EnvelopeTypes.PAIR_REJECT,
                    messageId = UUID.randomUUID().toString(),
                    senderId = s.deviceId,
                    senderName = s.deviceName
                )
            )
            container.networkManager.disconnectPeer(req.deviceId)
        }
    }

    fun acceptFileRequest(req: IncomingFileRequest) {
        _pendingFileRequests.update { list -> list.filterNot { it.attachmentId == req.attachmentId } }
        val s = settings.value
        container.fileTransferManager.acceptIncomingOffer(req, s.deviceId, s.deviceName)
    }

    fun rejectFileRequest(req: IncomingFileRequest) {
        _pendingFileRequests.update { list -> list.filterNot { it.attachmentId == req.attachmentId } }
        val s = settings.value
        container.fileTransferManager.rejectIncomingOffer(req, s.deviceId, s.deviceName)
    }

    fun openConversationWithPeer(peer: PeerEntity, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val conv = container.repository.getOrCreateDirectConversation(peer)
            // Attempt reconnect in background if offline and we have an endpoint
            if (!container.networkManager.isConnected(peer.deviceId) && peer.ipAddress.isNotBlank()) {
                container.networkManager.connectAndPair(
                    ip = peer.ipAddress,
                    port = peer.port,
                    expectedFingerprint = peer.certFingerprint
                ) {}
            }
            onReady(conv.id)
        }
    }

    fun sendTextMessage(
        conversationId: String,
        text: String,
        replyTo: MessageEntity? = null
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val conv = container.repository.getConversation(conversationId) ?: return@launch
            val s = settings.value
            val messageId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val msg = MessageEntity(
                id = messageId,
                conversationId = conversationId,
                senderId = s.deviceId,
                senderName = s.deviceName,
                isOutgoing = true,
                content = clean,
                type = MessageKinds.TEXT,
                replyToId = replyTo?.id,
                replyPreview = replyTo?.content?.take(80),
                status = MessageStatuses.PENDING,
                timestamp = now
            )
            container.repository.saveMessage(msg, incrementUnread = false)

            var anySent = false
            if (conv.isGroup) {
                val members = container.repository.getGroupMembers(conversationId)
                    .filter { it.peerId != s.deviceId }
                val payload = JSONObject().apply {
                    put("groupId", conversationId)
                    put("text", clean)
                    replyTo?.let {
                        put("replyToId", it.id)
                        put("replyPreview", it.content.take(80))
                    }
                }
                val env = ProtocolEnvelope(
                    type = EnvelopeTypes.GROUP_TEXT,
                    messageId = messageId,
                    senderId = s.deviceId,
                    senderName = s.deviceName,
                    timestamp = now,
                    payload = payload
                )
                members.forEach { member ->
                    if (container.networkManager.sendEnvelope(member.peerId, env)) anySent = true
                }
            } else {
                val targetId = conv.peerId ?: return@launch
                val payload = JSONObject().apply {
                    put("text", clean)
                    replyTo?.let {
                        put("replyToId", it.id)
                        put("replyPreview", it.content.take(80))
                    }
                }
                anySent = container.networkManager.sendEnvelope(
                    targetId,
                    ProtocolEnvelope(
                        type = EnvelopeTypes.CHAT_TEXT,
                        messageId = messageId,
                        senderId = s.deviceId,
                        senderName = s.deviceName,
                        timestamp = now,
                        payload = payload
                    )
                )
            }

            container.repository.updateMessageStatus(
                messageId,
                if (anySent) MessageStatuses.SENT else MessageStatuses.FAILED
            )
        }
    }

    fun sendFile(conversationId: String, uri: Uri) {
        viewModelScope.launch {
            val conv = container.repository.getConversation(conversationId) ?: return@launch
            val s = settings.value
            val targets = if (conv.isGroup) {
                container.repository.getGroupMembers(conversationId).map { it.peerId }.filter { it != s.deviceId }
            } else {
                listOfNotNull(conv.peerId)
            }
            if (targets.isEmpty()) {
                _snackbarEvents.emit("No hay destinatarios disponibles")
                return@launch
            }
            container.fileTransferManager.offerFile(
                conversationId = conversationId,
                targetPeerIds = targets,
                localDeviceId = s.deviceId,
                localDeviceName = s.deviceName,
                uri = uri,
                isGroup = conv.isGroup
            ).onFailure {
                _snackbarEvents.emit("No se pudo adjuntar el archivo: ${it.localizedMessage}")
            }
            refreshStorageUsage()
        }
    }

    fun cancelTransfer(attachment: AttachmentEntity, conversationId: String) {
        viewModelScope.launch {
            val conv = container.repository.getConversation(conversationId)
            val s = settings.value
            val peerId = if (attachment.isIncoming) attachment.senderPeerId else conv?.peerId
            container.fileTransferManager.cancelTransfer(attachment.id, peerId, s.deviceId, s.deviceName)
        }
    }

    fun retryTransfer(attachment: AttachmentEntity, conversationId: String) {
        viewModelScope.launch {
            val conv = container.repository.getConversation(conversationId) ?: return@launch
            val s = settings.value
            val targets = if (conv.isGroup) {
                container.repository.getGroupMembers(conversationId).map { it.peerId }.filter { it != s.deviceId }
            } else {
                listOfNotNull(conv.peerId)
            }
            container.fileTransferManager.retryOutgoing(attachment.id, targets, s.deviceId, s.deviceName)
        }
    }

    fun openAttachment(attachment: AttachmentEntity) {
        if (attachment.isApk) {
            _apkWarningAttachment.value = attachment
            return
        }
        val intent = container.fileTransferManager.openSafeFileOrShare(attachment)
        if (intent != null) {
            runCatching { app.startActivity(intent) }
                .onFailure {
                    viewModelScope.launch { _snackbarEvents.emit("No hay una aplicación para abrir este archivo") }
                }
        } else {
            viewModelScope.launch { _snackbarEvents.emit("El archivo ya no está disponible localmente") }
        }
    }

    fun dismissApkWarning() {
        _apkWarningAttachment.value = null
    }

    fun openApkFolderLocation(attachment: AttachmentEntity) {
        _apkWarningAttachment.value = null
        val intent = container.fileTransferManager.openSafeFileOrShare(attachment)
        if (intent != null) {
            runCatching { app.startActivity(intent) }
                .onFailure {
                    viewModelScope.launch { _snackbarEvents.emit("Guardado en: ${attachment.localPath}") }
                }
        }
    }

    fun shareAttachment(attachment: AttachmentEntity) {
        val intent = container.fileTransferManager.shareFileIntent(attachment) ?: return
        val chooser = Intent.createChooser(intent, "Compartir archivo").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(chooser) }
    }

    fun deleteAttachment(attachment: AttachmentEntity) {
        viewModelScope.launch {
            container.repository.deleteAttachmentAndFile(attachment)
            refreshStorageUsage()
        }
    }

    fun toggleReaction(message: MessageEntity, emoji: String, conversationId: String) {
        viewModelScope.launch {
            val s = settings.value
            val updated = container.repository.toggleReaction(message.id, emoji, s.deviceId) ?: return@launch
            val conv = container.repository.getConversation(conversationId) ?: return@launch
            val targets = if (conv.isGroup) {
                container.repository.getGroupMembers(conversationId).map { it.peerId }.filter { it != s.deviceId }
            } else {
                listOfNotNull(conv.peerId)
            }
            val env = ProtocolEnvelope(
                type = EnvelopeTypes.CHAT_REACTION,
                messageId = message.id,
                senderId = s.deviceId,
                senderName = s.deviceName,
                payload = JSONObject().apply {
                    put("messageId", message.id)
                    put("emoji", emoji)
                }
            )
            targets.forEach { container.networkManager.sendEnvelope(it, env) }
            // Keep unused warning quiet
            updated.length
        }
    }

    fun deleteMessage(message: MessageEntity, conversationId: String) {
        viewModelScope.launch {
            container.repository.markMessageDeleted(message.id)
            if (message.isOutgoing) {
                val conv = container.repository.getConversation(conversationId) ?: return@launch
                val s = settings.value
                val targets = if (conv.isGroup) {
                    container.repository.getGroupMembers(conversationId).map { it.peerId }.filter { it != s.deviceId }
                } else {
                    listOfNotNull(conv.peerId)
                }
                val env = ProtocolEnvelope(
                    type = EnvelopeTypes.CHAT_DELETE,
                    messageId = message.id,
                    senderId = s.deviceId,
                    senderName = s.deviceName,
                    payload = JSONObject().put("messageId", message.id)
                )
                targets.forEach { container.networkManager.sendEnvelope(it, env) }
            }
        }
    }

    suspend fun searchMessagesInConversation(conversationId: String, query: String): List<MessageEntity> =
        if (query.isBlank()) emptyList() else container.repository.searchMessagesInConversation(conversationId, query.trim())

    fun createGroup(name: String, avatarUri: Uri?, selectedPeers: List<PeerEntity>, onCreated: (String) -> Unit) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || selectedPeers.isEmpty()) return
        viewModelScope.launch {
            val s = settings.value
            val groupId = "grp_${UUID.randomUUID().toString().take(12)}"
            val savedAvatar = avatarUri?.let { copyAvatarLocally(it, "grp_$groupId.jpg") }
            val conv = ConversationEntity(
                id = groupId,
                title = cleanName,
                isGroup = true,
                peerId = null,
                avatarPath = savedAvatar,
                lastMessagePreview = "Grupo local creado (${selectedPeers.size + 1} miembros)",
                lastMessageTime = System.currentTimeMillis()
            )
            container.repository.upsertConversation(conv)

            val memberIds = selectedPeers.map { it.deviceId } + s.deviceId
            val memberNames = selectedPeers.map { it.effectiveName } + s.deviceName
            val entities = mutableListOf(
                GroupMemberEntity(groupId, s.deviceId, s.deviceName, role = "admin")
            )
            selectedPeers.forEach { p ->
                entities.add(GroupMemberEntity(groupId, p.deviceId, p.effectiveName, role = "member"))
            }
            container.repository.insertGroupMembers(entities)

            val env = ProtocolEnvelope(
                type = EnvelopeTypes.GROUP_CREATE,
                messageId = UUID.randomUUID().toString(),
                senderId = s.deviceId,
                senderName = s.deviceName,
                payload = JSONObject().apply {
                    put("groupId", groupId)
                    put("name", cleanName)
                    put("memberIds", memberIds.toJsonArray())
                    put("memberNames", memberNames.toJsonArray())
                }
            )
            selectedPeers.forEach { container.networkManager.sendEnvelope(it.deviceId, env) }
            onCreated(groupId)
        }
    }

    fun addMemberToGroup(conversationId: String, peer: PeerEntity) {
        viewModelScope.launch {
            val s = settings.value
            val conv = container.repository.getConversation(conversationId) ?: return@launch
            container.repository.insertGroupMember(
                GroupMemberEntity(conversationId, peer.deviceId, peer.effectiveName)
            )
            val allMembers = container.repository.getGroupMembers(conversationId)
            val env = ProtocolEnvelope(
                type = EnvelopeTypes.GROUP_UPDATE,
                messageId = UUID.randomUUID().toString(),
                senderId = s.deviceId,
                senderName = s.deviceName,
                payload = JSONObject().apply {
                    put("groupId", conversationId)
                    put("name", conv.title)
                    put("memberIds", allMembers.map { it.peerId }.toJsonArray())
                    put("memberNames", allMembers.map { it.displayName }.toJsonArray())
                }
            )
            allMembers.filter { it.peerId != s.deviceId }.forEach {
                container.networkManager.sendEnvelope(it.peerId, env)
            }
            _snackbarEvents.emit("${peer.effectiveName} añadido al grupo")
        }
    }

    fun removeMemberFromGroup(conversationId: String, peerId: String) {
        viewModelScope.launch {
            val s = settings.value
            val conv = container.repository.getConversation(conversationId) ?: return@launch
            container.repository.removeGroupMember(conversationId, peerId)
            val allMembers = container.repository.getGroupMembers(conversationId)
            val env = ProtocolEnvelope(
                type = EnvelopeTypes.GROUP_UPDATE,
                messageId = UUID.randomUUID().toString(),
                senderId = s.deviceId,
                senderName = s.deviceName,
                payload = JSONObject().apply {
                    put("groupId", conversationId)
                    put("name", conv.title)
                    put("memberIds", allMembers.map { it.peerId }.toJsonArray())
                    put("memberNames", allMembers.map { it.displayName }.toJsonArray())
                }
            )
            allMembers.filter { it.peerId != s.deviceId }.forEach {
                container.networkManager.sendEnvelope(it.peerId, env)
            }
        }
    }

    fun togglePinConversation(conv: ConversationEntity) {
        viewModelScope.launch { container.repository.setPinned(conv.id, !conv.isPinned) }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            container.repository.deleteConversation(conversationId)
            refreshStorageUsage()
        }
    }

    fun deleteAllConversations() {
        viewModelScope.launch {
            container.repository.deleteAllConversations()
            refreshStorageUsage()
            _snackbarEvents.emit("Conversaciones eliminadas")
        }
    }

    fun clearReceivedFiles() {
        viewModelScope.launch {
            container.repository.clearReceivedFiles()
            refreshStorageUsage()
            _snackbarEvents.emit("Archivos descargados eliminados")
        }
    }

    fun refreshStorageUsage() {
        viewModelScope.launch {
            _storageUsage.value = container.repository.calculateStorageUsage()
        }
    }

    // Contacts
    fun renamePeer(deviceId: String, customName: String) {
        viewModelScope.launch {
            container.repository.updatePeerCustomName(deviceId, customName)
            val conv = container.repository.getConversation("dm_$deviceId")
            val peer = container.repository.getPeerById(deviceId)
            if (conv != null && peer != null) {
                container.repository.upsertConversation(conv.copy(title = peer.effectiveName))
            }
            _snackbarEvents.emit("Nombre de contacto actualizado")
        }
    }

    fun updatePeerAvatar(deviceId: String, uri: Uri) {
        viewModelScope.launch {
            val path = copyAvatarLocally(uri, "peer_$deviceId.jpg") ?: return@launch
            container.repository.updatePeerAvatar(deviceId, path)
            val conv = container.repository.getConversation("dm_$deviceId")
            if (conv != null) {
                container.repository.upsertConversation(conv.copy(avatarPath = path))
            }
            refreshStorageUsage()
        }
    }

    fun toggleBlockPeer(peer: PeerEntity) {
        viewModelScope.launch {
            container.repository.setPeerBlocked(peer.deviceId, !peer.isBlocked)
            if (!peer.isBlocked) container.networkManager.disconnectPeer(peer.deviceId)
            _snackbarEvents.emit(if (!peer.isBlocked) "${peer.effectiveName} bloqueado" else "${peer.effectiveName} desbloqueado")
        }
    }

    fun deletePeer(peer: PeerEntity) {
        viewModelScope.launch {
            container.networkManager.disconnectPeer(peer.deviceId)
            container.repository.deletePeer(peer.deviceId)
            _snackbarEvents.emit("Contacto eliminado")
        }
    }

    // Calls
    fun startVoiceCall(peerId: String, peerName: String) {
        container.callEngine.startOutgoingCall(peerId, peerName, isVideo = false)
    }

    fun startVideoCall(peerId: String, peerName: String) {
        container.callEngine.startOutgoingCall(peerId, peerName, isVideo = true)
    }

    fun acceptCall() = container.callEngine.acceptIncomingCall()
    fun rejectCall() = container.callEngine.rejectIncomingCall()
    fun hangUpCall() = container.callEngine.hangUp()
    fun toggleMute() = container.callEngine.toggleMute()
    fun toggleSpeaker() = container.callEngine.toggleSpeaker()
    fun toggleCamera() = container.callEngine.toggleCamera()
    fun switchCamera() = container.callEngine.switchCamera()
    fun sendCameraFrame(image: androidx.camera.core.ImageProxy) = container.callEngine.sendCameraFrame(image)

    fun clearCallRecords() {
        viewModelScope.launch { container.repository.clearCallRecords() }
    }

    // Settings
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.preferences.setThemeMode(mode) }
    }

    fun setAccentOption(option: AccentOption) {
        viewModelScope.launch { container.preferences.setAccentOption(option) }
    }

    fun setDeviceName(name: String) {
        viewModelScope.launch {
            container.preferences.setDeviceName(name)
            val s = settings.value
            if (s.isVisibleOnLan) {
                container.nsdManager.registerService(
                    s.deviceId,
                    name.trim(),
                    activePort.value,
                    container.cryptoManager.getShortFingerprint()
                )
            }
            _snackbarEvents.emit("Nombre del dispositivo guardado")
        }
    }

    fun setDeviceAvatar(uri: Uri) {
        viewModelScope.launch {
            val path = copyAvatarLocally(uri, "self_avatar.jpg") ?: return@launch
            container.preferences.setDeviceAvatarPath(path)
            refreshStorageUsage()
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setNotificationsEnabled(enabled) }
    }

    fun setAutoDiscoveryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferences.setAutoDiscoveryEnabled(enabled)
            if (enabled) startDiscovery() else stopDiscovery()
        }
    }

    fun setVisibleOnLan(visible: Boolean) {
        viewModelScope.launch {
            container.preferences.setVisibleOnLan(visible)
            val s = settings.value
            if (visible) {
                container.nsdManager.registerService(
                    s.deviceId,
                    s.deviceName,
                    activePort.value,
                    container.cryptoManager.getShortFingerprint()
                )
            } else {
                container.nsdManager.unregisterService()
            }
        }
    }

    fun setRequireConnectionConfirmation(require: Boolean) {
        viewModelScope.launch { container.preferences.setRequireConnectionConfirmation(require) }
    }

    fun setRequireFileConfirmation(require: Boolean) {
        viewModelScope.launch { container.preferences.setRequireFileConfirmation(require) }
    }

    private suspend fun handleIncomingEnvelope(evt: IncomingEnvelopeEvent) {
        val env = evt.envelope
        val s = settings.value
        val existingPeer = container.repository.getPeerById(evt.fromPeerId)
        if (existingPeer?.isBlocked == true) return

        when (env.type) {
            EnvelopeTypes.PAIR_REQUEST -> {
                val code = env.payload.optString("code", "")
                val codeOk = container.networkManager.isValidPairingCode(code)
                val endpoint = container.networkManager.getSessionEndpoint(evt.fromPeerId)
                val req = PendingPairRequest(
                    deviceId = evt.fromPeerId,
                    displayName = env.senderName,
                    ipAddress = endpoint?.first ?: "",
                    port = env.payload.optInt("port", endpoint?.second ?: 45454),
                    certFingerprint = evt.certFingerprint,
                    pairingCodeUsed = code,
                    codeMatched = codeOk
                )
                if (!s.requireConnectionConfirmation && codeOk) {
                    approvePairRequest(req)
                } else {
                    _pendingPairRequests.update { current ->
                        (current.filterNot { it.deviceId == req.deviceId }) + req
                    }
                }
            }

            EnvelopeTypes.PAIR_ACCEPT -> {
                val endpoint = container.networkManager.getSessionEndpoint(evt.fromPeerId)
                val peer = PeerEntity(
                    deviceId = evt.fromPeerId,
                    displayName = env.senderName,
                    ipAddress = endpoint?.first ?: "",
                    port = env.payload.optInt("port", endpoint?.second ?: 45454),
                    certFingerprint = evt.certFingerprint,
                    isPaired = true,
                    lastSeen = System.currentTimeMillis()
                )
                container.repository.upsertPeer(peer)
                val conv = container.repository.getOrCreateDirectConversation(peer)
                _snackbarEvents.emit("${peer.effectiveName} aceptó la conexión cifrada")
                _openConversationEvent.emit(conv.id)
            }

            EnvelopeTypes.PAIR_REJECT -> {
                _snackbarEvents.emit("${env.senderName} rechazó la solicitud de conexión")
                container.networkManager.disconnectPeer(evt.fromPeerId)
            }

            EnvelopeTypes.CHAT_TEXT -> {
                if (existingPeer == null || !existingPeer.isPaired) return
                val conv = container.repository.getOrCreateDirectConversation(existingPeer)
                val text = env.payload.optString("text", "")
                val isOpen = activeConversationId == conv.id
                val msg = MessageEntity(
                    id = env.messageId.ifBlank { UUID.randomUUID().toString() },
                    conversationId = conv.id,
                    senderId = evt.fromPeerId,
                    senderName = existingPeer.effectiveName,
                    isOutgoing = false,
                    content = text,
                    type = MessageKinds.TEXT,
                    replyToId = env.payload.optString("replyToId").ifBlank { null },
                    replyPreview = env.payload.optString("replyPreview").ifBlank { null },
                    status = MessageStatuses.DELIVERED,
                    timestamp = env.timestamp
                )
                container.repository.saveMessage(msg, incrementUnread = !isOpen)
                container.networkManager.sendEnvelope(
                    evt.fromPeerId,
                    ProtocolEnvelope(
                        type = EnvelopeTypes.CHAT_ACK,
                        messageId = msg.id,
                        senderId = s.deviceId,
                        senderName = s.deviceName,
                        payload = JSONObject().put("messageId", msg.id).put("status", MessageStatuses.DELIVERED)
                    )
                )
                if (!isOpen && s.notificationsEnabled) {
                    container.notificationHelper.showMessageNotification(
                        existingPeer.effectiveName,
                        text,
                        msg.id.hashCode()
                    )
                }
            }

            EnvelopeTypes.GROUP_CREATE, EnvelopeTypes.GROUP_UPDATE -> {
                if (existingPeer == null || !existingPeer.isPaired) return
                val groupId = env.payload.optString("groupId", "")
                val groupName = env.payload.optString("name", "Grupo local")
                if (groupId.isBlank()) return
                val ids = env.payload.optJSONArray("memberIds")?.toStringList().orEmpty()
                val names = env.payload.optJSONArray("memberNames")?.toStringList().orEmpty()
                val existingConv = container.repository.getConversation(groupId)
                container.repository.upsertConversation(
                    ConversationEntity(
                        id = groupId,
                        title = groupName,
                        isGroup = true,
                        avatarPath = existingConv?.avatarPath,
                        lastMessagePreview = existingConv?.lastMessagePreview ?: "Añadido al grupo por ${existingPeer.effectiveName}",
                        lastMessageTime = System.currentTimeMillis(),
                        unreadCount = existingConv?.unreadCount ?: 0
                    )
                )
                val memberEntities = ids.mapIndexed { idx, memberId ->
                    GroupMemberEntity(groupId, memberId, names.getOrElse(idx) { "Miembro" })
                }
                if (memberEntities.isNotEmpty()) {
                    container.repository.insertGroupMembers(memberEntities)
                }
            }

            EnvelopeTypes.GROUP_TEXT -> {
                if (existingPeer == null || !existingPeer.isPaired) return
                val groupId = env.payload.optString("groupId", "")
                if (groupId.isBlank()) return
                val conv = container.repository.getConversation(groupId) ?: return
                val text = env.payload.optString("text", "")
                val isOpen = activeConversationId == conv.id
                val msg = MessageEntity(
                    id = env.messageId.ifBlank { UUID.randomUUID().toString() },
                    conversationId = conv.id,
                    senderId = evt.fromPeerId,
                    senderName = existingPeer.effectiveName,
                    isOutgoing = false,
                    content = text,
                    type = MessageKinds.TEXT,
                    replyToId = env.payload.optString("replyToId").ifBlank { null },
                    replyPreview = env.payload.optString("replyPreview").ifBlank { null },
                    status = MessageStatuses.DELIVERED,
                    timestamp = env.timestamp
                )
                container.repository.saveMessage(msg, incrementUnread = !isOpen)
                if (!isOpen && s.notificationsEnabled) {
                    container.notificationHelper.showMessageNotification(
                        "${conv.title} · ${existingPeer.effectiveName}",
                        text,
                        msg.id.hashCode()
                    )
                }
            }

            EnvelopeTypes.CHAT_ACK -> {
                val msgId = env.payload.optString("messageId", env.messageId)
                val status = env.payload.optString("status", MessageStatuses.DELIVERED)
                container.repository.updateMessageStatus(msgId, status)
            }

            EnvelopeTypes.CHAT_REACTION -> {
                val msgId = env.payload.optString("messageId", "")
                val emoji = env.payload.optString("emoji", "")
                if (msgId.isNotBlank() && emoji.isNotBlank()) {
                    container.repository.toggleReaction(msgId, emoji, evt.fromPeerId)
                }
            }

            EnvelopeTypes.CHAT_DELETE -> {
                val msgId = env.payload.optString("messageId", "")
                if (msgId.isNotBlank()) container.repository.markMessageDeleted(msgId)
            }

            EnvelopeTypes.FILE_OFFER -> {
                if (existingPeer == null || !existingPeer.isPaired) return
                val attachmentId = env.payload.optString("attachmentId", "")
                val fileName = NetworkUtils.sanitizeFileName(env.payload.optString("fileName", "archivo"))
                val mimeType = env.payload.optString("mimeType", "application/octet-stream")
                val sizeBytes = env.payload.optLong("sizeBytes", 0L)
                val sha256 = env.payload.optString("sha256", "")
                val isGroup = env.payload.optBoolean("isGroup", false)
                val isApk = env.payload.optBoolean("isApk", false) ||
                    fileName.lowercase().endsWith(".apk")
                val targetConv = if (isGroup) {
                    container.repository.getConversation(env.payload.optString("conversationId", ""))
                        ?: container.repository.getOrCreateDirectConversation(existingPeer)
                } else {
                    container.repository.getOrCreateDirectConversation(existingPeer)
                }
                val kind = NetworkUtils.classifyMessageKind(fileName, mimeType)
                val msgId = env.messageId.ifBlank { UUID.randomUUID().toString() }

                val att = AttachmentEntity(
                    id = attachmentId,
                    messageId = msgId,
                    conversationId = targetConv.id,
                    fileName = fileName,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes,
                    sha256 = sha256,
                    transferState = TransferStates.AWAITING_CONFIRMATION,
                    isIncoming = true,
                    isApk = isApk,
                    senderPeerId = evt.fromPeerId,
                    createdAt = env.timestamp
                )
                val msg = MessageEntity(
                    id = msgId,
                    conversationId = targetConv.id,
                    senderId = evt.fromPeerId,
                    senderName = existingPeer.effectiveName,
                    isOutgoing = false,
                    content = fileName,
                    type = kind,
                    status = MessageStatuses.DELIVERED,
                    timestamp = env.timestamp,
                    attachmentId = attachmentId
                )
                container.repository.saveAttachment(att)
                container.repository.saveMessage(msg, incrementUnread = activeConversationId != targetConv.id)

                val req = IncomingFileRequest(
                    attachmentId = attachmentId,
                    messageId = msgId,
                    conversationId = targetConv.id,
                    senderPeerId = evt.fromPeerId,
                    senderName = existingPeer.effectiveName,
                    fileName = fileName,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes,
                    isApk = isApk,
                    sha256 = sha256
                )
                if (!s.requireFileConfirmation && !isApk) {
                    container.fileTransferManager.acceptIncomingOffer(req, s.deviceId, s.deviceName)
                } else {
                    // Always ask confirmation for APKs or when user enabled confirmation
                    _pendingFileRequests.update { it + req }
                }
            }

            EnvelopeTypes.FILE_ACCEPT -> {
                val attachmentId = env.payload.optString("attachmentId", "")
                if (attachmentId.isNotBlank()) {
                    container.fileTransferManager.onRemoteAccepted(attachmentId, evt.fromPeerId, s.deviceId, s.deviceName)
                }
            }

            EnvelopeTypes.FILE_REJECT -> {
                val attachmentId = env.payload.optString("attachmentId", "")
                if (attachmentId.isNotBlank()) container.fileTransferManager.onRemoteRejected(attachmentId)
            }

            EnvelopeTypes.FILE_COMPLETE -> {
                val attachmentId = env.payload.optString("attachmentId", "")
                val expectedHash = env.payload.optString("sha256", "")
                if (attachmentId.isNotBlank()) {
                    container.fileTransferManager.onRemoteCompleted(attachmentId, expectedHash)
                    refreshStorageUsage()
                }
            }

            EnvelopeTypes.FILE_CANCEL -> {
                val attachmentId = env.payload.optString("attachmentId", "")
                if (attachmentId.isNotBlank()) container.fileTransferManager.onRemoteCancelled(attachmentId)
            }

            EnvelopeTypes.CALL_OFFER,
            EnvelopeTypes.CALL_RINGING,
            EnvelopeTypes.CALL_ACCEPT,
            EnvelopeTypes.CALL_REJECT,
            EnvelopeTypes.CALL_END,
            EnvelopeTypes.CALL_MEDIA_STATE -> {
                if (existingPeer != null && existingPeer.isPaired) {
                    container.callEngine.onIncomingSignal(evt.fromPeerId, existingPeer.effectiveName, env)
                }
            }
        }
    }

    private suspend fun copyAvatarLocally(uri: Uri, targetName: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(app.filesDir, "avatars").apply { mkdirs() }
            val dest = File(dir, NetworkUtils.sanitizeFileName(targetName))
            app.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out -> input.copyTo(out) }
            }
            dest.absolutePath
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        container.nsdManager.shutdown()
        container.networkManager.shutdown()
    }
}
