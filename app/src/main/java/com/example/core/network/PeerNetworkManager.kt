package com.example.core.network

import android.util.Log
import com.example.core.crypto.CryptoIdentityManager
import com.example.data.db.PeerEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

data class PeerConnectionEvent(
    val peerId: String,
    val displayName: String,
    val ipAddress: String,
    val port: Int,
    val certFingerprint: String,
    val connected: Boolean
)

data class IncomingEnvelopeEvent(
    val fromPeerId: String,
    val certFingerprint: String,
    val envelope: ProtocolEnvelope
)

data class BinaryChunkEvent(
    val fromPeerId: String,
    val frameType: Byte,
    val data: ByteArray
)

/**
 * Manages real TLS 1.2/1.3 P2P connections over the local network (no Internet, no central servers).
 * Uses length-prefixed framing: [1 byte type][4 bytes length][payload bytes].
 */
class PeerNetworkManager(
    private val cryptoManager: CryptoIdentityManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var serverSocket: SSLServerSocket? = null
    private var serverJob: Job? = null

    private val activeSessions = ConcurrentHashMap<String, PeerSession>()

    private var localDeviceId: String = ""
    private var localDisplayName: String = "WhatLocal"
    private var localPort: Int = 45454
    private var currentPairingCode: String = ""
    private var currentPairingCodeExpiresAt: Long = 0L
    private var requireConnConfirm: Boolean = true
    private var isPeerPairedProvider: (suspend (String) -> PeerEntity?) = { null }

    private val _connectedPeerIds = MutableStateFlow<Set<String>>(emptySet())
    val connectedPeerIds: StateFlow<Set<String>> = _connectedPeerIds.asStateFlow()

    private val _serverRunning = MutableStateFlow(false)
    val serverRunning: StateFlow<Boolean> = _serverRunning.asStateFlow()

    private val _activePort = MutableStateFlow(45454)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    private val _connectionStatus = MutableStateFlow("Servidor local detenido")
    val connectionStatus: StateFlow<String> = _connectionStatus.asStateFlow()

    private val _incomingEnvelopes = MutableSharedFlow<IncomingEnvelopeEvent>(extraBufferCapacity = 128)
    val incomingEnvelopes: SharedFlow<IncomingEnvelopeEvent> = _incomingEnvelopes.asSharedFlow()

    private val _fileChunks = MutableSharedFlow<BinaryChunkEvent>(extraBufferCapacity = 256)
    val fileChunks: SharedFlow<BinaryChunkEvent> = _fileChunks.asSharedFlow()

    private val _audioFrames = MutableSharedFlow<BinaryChunkEvent>(extraBufferCapacity = 128)
    val audioFrames: SharedFlow<BinaryChunkEvent> = _audioFrames.asSharedFlow()

    private val _videoFrames = MutableSharedFlow<BinaryChunkEvent>(extraBufferCapacity = 16)
    val videoFrames: SharedFlow<BinaryChunkEvent> = _videoFrames.asSharedFlow()

    private val _peerEvents = MutableSharedFlow<PeerConnectionEvent>(extraBufferCapacity = 32)
    val peerEvents: SharedFlow<PeerConnectionEvent> = _peerEvents.asSharedFlow()

    fun configure(
        deviceId: String,
        displayName: String,
        port: Int,
        pairingCode: String,
        pairingCodeExpiresAt: Long,
        requireConnectionConfirmation: Boolean,
        peerLookup: suspend (String) -> PeerEntity?
    ) {
        localDeviceId = deviceId
        localDisplayName = displayName
        localPort = port
        currentPairingCode = pairingCode
        currentPairingCodeExpiresAt = pairingCodeExpiresAt
        requireConnConfirm = requireConnectionConfirmation
        isPeerPairedProvider = peerLookup
    }

    fun updateIdentity(displayName: String, pairingCode: String, expiresAt: Long, requireConfirm: Boolean) {
        localDisplayName = displayName
        currentPairingCode = pairingCode
        currentPairingCodeExpiresAt = expiresAt
        requireConnConfirm = requireConfirm
    }

    fun startServer(port: Int = localPort) {
        stopServer()
        serverJob = scope.launch {
            runCatching {
                val sslCtx = cryptoManager.createServerSslContext(localDeviceId)
                val ssf = sslCtx.serverSocketFactory
                val ss = (ssf.createServerSocket() as SSLServerSocket).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                    enabledProtocols = supportedProtocols.filter {
                        it == "TLSv1.3" || it == "TLSv1.2"
                    }.toTypedArray().ifEmpty { enabledProtocols }
                }
                serverSocket = ss
                _activePort.value = ss.localPort
                _serverRunning.value = true
                _connectionStatus.value = "Escuchando en TLS :${ss.localPort}"

                while (!ss.isClosed) {
                    val socket = ss.accept() as SSLSocket
                    launch { handleIncomingSocket(socket) }
                }
            }.onFailure { err ->
                if (serverSocket?.isClosed != true) {
                    Log.w(TAG, "Server error", err)
                    _connectionStatus.value = "Error servidor local: ${err.localizedMessage}"
                }
                _serverRunning.value = false
            }
        }
    }

    fun stopServer() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        _serverRunning.value = false
    }

    suspend fun connectAndPair(
        ip: String,
        port: Int,
        expectedFingerprint: String = "",
        pairingCode: String = "",
        onResult: (Result<String>) -> Unit
    ) {
        scope.launch {
            val cleanIp = ip.trim()
            if (!NetworkUtils.isValidIpv4OrHost(cleanIp)) {
                onResult(Result.failure(IllegalArgumentException("Dirección IP inválida")))
                return@launch
            }
            if (port !in 1024..65535) {
                onResult(Result.failure(IllegalArgumentException("Puerto inválido (1024-65535)")))
                return@launch
            }

            runCatching {
                val sslCtx = cryptoManager.createClientSslContext(localDeviceId)
                val socket = sslCtx.socketFactory.createSocket() as SSLSocket
                socket.connect(InetSocketAddress(cleanIp, port), CONNECT_TIMEOUT_MS)
                socket.soTimeout = 0
                socket.startHandshake()

                val remoteFingerprint = cryptoManager.extractPeerFingerprint(socket)
                if (expectedFingerprint.isNotBlank() &&
                    !remoteFingerprint.equals(expectedFingerprint, ignoreCase = true)
                ) {
                    socket.close()
                    throw SecurityException("La huella TLS del dispositivo no coincide con el código QR")
                }

                val session = PeerSession(
                    socket = socket,
                    ipAddress = cleanIp,
                    port = port,
                    certFingerprint = remoteFingerprint
                )

                // Send HELLO immediately
                session.sendJson(
                    ProtocolEnvelope(
                        type = EnvelopeTypes.HELLO,
                        messageId = UUID.randomUUID().toString(),
                        senderId = localDeviceId,
                        senderName = localDisplayName,
                        payload = JSONObject().apply {
                            put("port", _activePort.value)
                            put("fp", cryptoManager.localFingerprint)
                            put("code", pairingCode.trim().uppercase())
                        }
                    )
                )

                // Wait for remote HELLO
                val firstFrame = session.readFrame()
                    ?: throw IllegalStateException("El dispositivo cerró la conexión")
                if (firstFrame.first != ProtocolConstants.FRAME_JSON) {
                    throw IllegalStateException("Respuesta inicial inesperada")
                }
                val hello = ProtocolEnvelope.fromJsonString(String(firstFrame.second, Charsets.UTF_8))
                if (hello.senderId.isBlank() || hello.senderId == localDeviceId) {
                    socket.close()
                    throw IllegalStateException("No puedes conectarte a este mismo dispositivo")
                }

                val existingPeer = isPeerPairedProvider(hello.senderId)
                if (existingPeer != null && existingPeer.certFingerprint.isNotBlank() &&
                    !existingPeer.certFingerprint.equals(remoteFingerprint, ignoreCase = true)
                ) {
                    socket.close()
                    throw SecurityException("Alerta de seguridad: la identidad TLS de ${existingPeer.effectiveName} cambió")
                }

                session.peerId = hello.senderId
                session.displayName = hello.senderName
                session.port = hello.payload.optInt("port", port)

                registerSession(session)

                // Send PAIR_REQUEST if not already paired
                if (existingPeer == null || !existingPeer.isPaired) {
                    session.sendJson(
                        ProtocolEnvelope(
                            type = EnvelopeTypes.PAIR_REQUEST,
                            messageId = UUID.randomUUID().toString(),
                            senderId = localDeviceId,
                            senderName = localDisplayName,
                            payload = JSONObject().apply {
                                put("port", _activePort.value)
                                put("code", pairingCode.trim().uppercase())
                                put("fp", cryptoManager.localFingerprint)
                            }
                        )
                    )
                }

                onResult(Result.success(hello.senderId))
                readLoop(session)
            }.onFailure { err ->
                Log.w(TAG, "Outbound connect failed to $cleanIp:$port", err)
                onResult(Result.failure(err))
            }
        }
    }

    private suspend fun handleIncomingSocket(socket: SSLSocket) {
        runCatching {
            socket.soTimeout = 0
            socket.startHandshake()
            val remoteIp = socket.inetAddress?.hostAddress ?: ""
            val remoteFingerprint = cryptoManager.extractPeerFingerprint(socket)

            val session = PeerSession(
                socket = socket,
                ipAddress = remoteIp,
                port = socket.port,
                certFingerprint = remoteFingerprint
            )

            // Read HELLO from initiator
            val firstFrame = session.readFrame() ?: run {
                socket.close()
                return
            }
            if (firstFrame.first != ProtocolConstants.FRAME_JSON) {
                socket.close()
                return
            }
            val hello = ProtocolEnvelope.fromJsonString(String(firstFrame.second, Charsets.UTF_8))
            if (hello.senderId.isBlank() || hello.senderId == localDeviceId) {
                socket.close()
                return
            }

            // Enforce fingerprint pinning & blocklist for known peers
            val existingPeer = isPeerPairedProvider(hello.senderId)
            if (existingPeer != null) {
                if (existingPeer.isBlocked) {
                    socket.close()
                    return
                }
                if (existingPeer.certFingerprint.isNotBlank() &&
                    !existingPeer.certFingerprint.equals(remoteFingerprint, ignoreCase = true)
                ) {
                    socket.close()
                    return
                }
            }

            session.peerId = hello.senderId
            session.displayName = hello.senderName
            session.port = hello.payload.optInt("port", 45454)

            // Reply with our HELLO
            session.sendJson(
                ProtocolEnvelope(
                    type = EnvelopeTypes.HELLO,
                    messageId = UUID.randomUUID().toString(),
                    senderId = localDeviceId,
                    senderName = localDisplayName,
                    payload = JSONObject().apply {
                        put("port", _activePort.value)
                        put("fp", cryptoManager.localFingerprint)
                    }
                )
            )

            registerSession(session)
            readLoop(session)
        }.onFailure { err ->
            Log.w(TAG, "Incoming socket error", err)
            runCatching { socket.close() }
        }
    }

    private fun registerSession(session: PeerSession) {
        activeSessions[session.peerId]?.close()
        activeSessions[session.peerId] = session
        _connectedPeerIds.update { activeSessions.keys.toSet() }
        _peerEvents.tryEmit(
            PeerConnectionEvent(
                peerId = session.peerId,
                displayName = session.displayName,
                ipAddress = session.ipAddress,
                port = session.port,
                certFingerprint = session.certFingerprint,
                connected = true
            )
        )
    }

    private suspend fun readLoop(session: PeerSession) {
        try {
            while (!session.socket.isClosed) {
                val frame = session.readFrame() ?: break
                val (type, bytes) = frame
                when (type) {
                    ProtocolConstants.FRAME_JSON -> {
                        val env = ProtocolEnvelope.fromJsonString(String(bytes, Charsets.UTF_8))
                        if (env.type == EnvelopeTypes.PING) {
                            session.sendJson(
                                ProtocolEnvelope(
                                    type = EnvelopeTypes.PONG,
                                    messageId = UUID.randomUUID().toString(),
                                    senderId = localDeviceId,
                                    senderName = localDisplayName
                                )
                            )
                        } else {
                            _incomingEnvelopes.emit(
                                IncomingEnvelopeEvent(
                                    fromPeerId = session.peerId,
                                    certFingerprint = session.certFingerprint,
                                    envelope = env
                                )
                            )
                        }
                    }

                    ProtocolConstants.FRAME_FILE_CHUNK -> {
                        _fileChunks.emit(BinaryChunkEvent(session.peerId, type, bytes))
                    }

                    ProtocolConstants.FRAME_AUDIO -> {
                        _audioFrames.tryEmit(BinaryChunkEvent(session.peerId, type, bytes))
                    }

                    ProtocolConstants.FRAME_VIDEO -> {
                        _videoFrames.tryEmit(BinaryChunkEvent(session.peerId, type, bytes))
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Read loop closed for ${session.peerId}: ${e.message}")
        } finally {
            session.close()
            if (activeSessions[session.peerId] === session) {
                activeSessions.remove(session.peerId)
                _connectedPeerIds.update { activeSessions.keys.toSet() }
                _peerEvents.tryEmit(
                    PeerConnectionEvent(
                        peerId = session.peerId,
                        displayName = session.displayName,
                        ipAddress = session.ipAddress,
                        port = session.port,
                        certFingerprint = session.certFingerprint,
                        connected = false
                    )
                )
            }
        }
    }

    fun isConnected(peerId: String): Boolean = activeSessions[peerId]?.socket?.isClosed == false

    fun getSessionEndpoint(peerId: String): Pair<String, Int>? {
        val s = activeSessions[peerId] ?: return null
        return s.ipAddress to s.port
    }

    fun getSessionFingerprint(peerId: String): String = activeSessions[peerId]?.certFingerprint.orEmpty()

    fun isValidPairingCode(input: String): Boolean {
        if (input.isBlank()) return false
        if (System.currentTimeMillis() > currentPairingCodeExpiresAt) return false
        return input.trim().equals(currentPairingCode.trim(), ignoreCase = true)
    }

    suspend fun sendEnvelope(peerId: String, envelope: ProtocolEnvelope): Boolean {
        val session = activeSessions[peerId] ?: return false
        return runCatching {
            session.sendJson(envelope)
            true
        }.getOrDefault(false)
    }

    suspend fun sendBinaryFrame(peerId: String, frameType: Byte, payload: ByteArray): Boolean {
        val session = activeSessions[peerId] ?: return false
        return runCatching {
            session.sendFrame(frameType, payload)
            true
        }.getOrDefault(false)
    }

    fun sendBinaryFrameNonBlocking(peerId: String, frameType: Byte, payload: ByteArray) {
        val session = activeSessions[peerId] ?: return
        scope.launch {
            runCatching { session.sendFrame(frameType, payload) }
        }
    }

    fun disconnectPeer(peerId: String) {
        activeSessions.remove(peerId)?.close()
        _connectedPeerIds.update { activeSessions.keys.toSet() }
    }

    fun shutdown() {
        stopServer()
        activeSessions.values.forEach { it.close() }
        activeSessions.clear()
        _connectedPeerIds.value = emptySet()
    }

    private class PeerSession(
        val socket: SSLSocket,
        var ipAddress: String,
        var port: Int,
        val certFingerprint: String
    ) {
        var peerId: String = ""
        var displayName: String = ""

        private val input = DataInputStream(BufferedInputStream(socket.inputStream, 64 * 1024))
        private val output = DataOutputStream(BufferedOutputStream(socket.outputStream, 64 * 1024))
        private val writeLock = Any()

        fun sendJson(envelope: ProtocolEnvelope) {
            sendFrame(ProtocolConstants.FRAME_JSON, envelope.toJsonString().toByteArray(Charsets.UTF_8))
        }

        fun sendFrame(frameType: Byte, payload: ByteArray) {
            synchronized(writeLock) {
                output.writeByte(frameType.toInt())
                output.writeInt(payload.size)
                output.write(payload)
                output.flush()
            }
        }

        fun readFrame(): Pair<Byte, ByteArray>? {
            val type = try {
                input.readByte()
            } catch (_: Exception) {
                return null
            }
            val length = input.readInt()
            val maxLen = if (type == ProtocolConstants.FRAME_JSON) {
                ProtocolConstants.MAX_JSON_FRAME_BYTES
            } else {
                ProtocolConstants.MAX_BINARY_FRAME_BYTES
            }
            if (length < 0 || length > maxLen) {
                throw IllegalStateException("Frame size out of bounds: $length")
            }
            val buf = ByteArray(length)
            input.readFully(buf)
            return type to buf
        }

        fun close() {
            runCatching { socket.close() }
        }
    }

    companion object {
        private const val TAG = "PeerNetworkManager"
        private const val CONNECT_TIMEOUT_MS = 8000
    }
}
