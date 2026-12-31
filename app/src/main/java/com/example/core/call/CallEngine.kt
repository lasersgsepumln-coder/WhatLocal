package com.example.core.call

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import androidx.camera.core.ImageProxy
import com.example.core.network.EnvelopeTypes
import com.example.core.network.PeerNetworkManager
import com.example.core.network.ProtocolConstants
import com.example.core.network.ProtocolEnvelope
import com.example.data.db.CallRecordEntity
import com.example.data.db.CallStatuses
import com.example.data.repository.WhatLocalRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

enum class CallPhase {
    IDLE,
    OUTGOING_RINGING,
    INCOMING_RINGING,
    ACTIVE,
    ENDED
}

data class ActiveCallState(
    val callId: String = "",
    val peerId: String = "",
    val peerName: String = "",
    val isVideo: Boolean = false,
    val isIncoming: Boolean = false,
    val phase: CallPhase = CallPhase.IDLE,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isCameraEnabled: Boolean = false,
    val useFrontCamera: Boolean = true,
    val remoteMuted: Boolean = false,
    val remoteCameraEnabled: Boolean = false,
    val durationSeconds: Int = 0,
    val statusText: String = "",
    val remoteVideoFrame: Bitmap? = null
)

/**
 * Local P2P voice & video call engine using Android AudioRecord/AudioTrack + CameraX JPEG streaming
 * over the authenticated encrypted TLS channel (zero external servers, no STUN/TURN needed).
 */
class CallEngine(
    private val context: Context,
    private val networkManager: PeerNetworkManager,
    private val repository: WhatLocalRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _callState = MutableStateFlow(ActiveCallState())
    val callState: StateFlow<ActiveCallState> = _callState.asStateFlow()

    private var timerJob: Job? = null
    private var audioSendJob: Job? = null
    private var audioPlayJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private var audioSeq = 0
    private var videoSeq = 0
    private var lastVideoFrameSentAt = 0L

    private var localDeviceId: String = ""
    private var localDeviceName: String = ""

    init {
        scope.launch {
            networkManager.audioFrames.collect { event ->
                val state = _callState.value
                if (state.phase == CallPhase.ACTIVE && event.fromPeerId == state.peerId) {
                    playAudioFrame(event.data)
                }
            }
        }
        scope.launch {
            networkManager.videoFrames.collect { event ->
                val state = _callState.value
                if (state.phase == CallPhase.ACTIVE && event.fromPeerId == state.peerId) {
                    decodeAndDisplayVideoFrame(event.data)
                }
            }
        }
    }

    fun setLocalIdentity(deviceId: String, deviceName: String) {
        localDeviceId = deviceId
        localDeviceName = deviceName
    }

    fun startOutgoingCall(peerId: String, peerName: String, isVideo: Boolean) {
        if (_callState.value.phase != CallPhase.IDLE) return
        if (!networkManager.isConnected(peerId)) {
            scope.launch {
                repository.saveCallRecord(
                    CallRecordEntity(
                        id = UUID.randomUUID().toString(),
                        peerId = peerId,
                        peerName = peerName,
                        isVideo = isVideo,
                        isIncoming = false,
                        status = CallStatuses.FAILED
                    )
                )
            }
            return
        }
        val callId = UUID.randomUUID().toString()
        _callState.value = ActiveCallState(
            callId = callId,
            peerId = peerId,
            peerName = peerName,
            isVideo = isVideo,
            isIncoming = false,
            phase = CallPhase.OUTGOING_RINGING,
            isSpeakerOn = isVideo,
            isCameraEnabled = isVideo,
            statusText = "Llamando localmente..."
        )
        scope.launch {
            networkManager.sendEnvelope(
                peerId,
                ProtocolEnvelope(
                    type = EnvelopeTypes.CALL_OFFER,
                    messageId = UUID.randomUUID().toString(),
                    senderId = localDeviceId,
                    senderName = localDeviceName,
                    payload = JSONObject().apply {
                        put("callId", callId)
                        put("isVideo", isVideo)
                    }
                )
            )
        }
    }

    fun onIncomingSignal(fromPeerId: String, fromName: String, envelope: ProtocolEnvelope) {
        val callId = envelope.payload.optString("callId", "")
        when (envelope.type) {
            EnvelopeTypes.CALL_OFFER -> {
                if (_callState.value.phase != CallPhase.IDLE) {
                    // Busy
                    scope.launch {
                        networkManager.sendEnvelope(
                            fromPeerId,
                            ProtocolEnvelope(
                                type = EnvelopeTypes.CALL_REJECT,
                                messageId = UUID.randomUUID().toString(),
                                senderId = localDeviceId,
                                senderName = localDeviceName,
                                payload = JSONObject().put("callId", callId).put("reason", "busy")
                            )
                        )
                    }
                    return
                }
                val isVideo = envelope.payload.optBoolean("isVideo", false)
                _callState.value = ActiveCallState(
                    callId = callId,
                    peerId = fromPeerId,
                    peerName = fromName,
                    isVideo = isVideo,
                    isIncoming = true,
                    phase = CallPhase.INCOMING_RINGING,
                    isSpeakerOn = isVideo,
                    isCameraEnabled = isVideo,
                    remoteCameraEnabled = isVideo,
                    statusText = if (isVideo) "Videollamada local entrante" else "Llamada local entrante"
                )
                scope.launch {
                    networkManager.sendEnvelope(
                        fromPeerId,
                        ProtocolEnvelope(
                            type = EnvelopeTypes.CALL_RINGING,
                            messageId = UUID.randomUUID().toString(),
                            senderId = localDeviceId,
                            senderName = localDeviceName,
                            payload = JSONObject().put("callId", callId)
                        )
                    )
                }
            }

            EnvelopeTypes.CALL_RINGING -> {
                if (_callState.value.callId == callId) {
                    _callState.update { it.copy(statusText = "Sonando...") }
                }
            }

            EnvelopeTypes.CALL_ACCEPT -> {
                if (_callState.value.callId == callId) {
                    activateCall()
                }
            }

            EnvelopeTypes.CALL_REJECT -> {
                if (_callState.value.callId == callId) {
                    endCallInternal(CallStatuses.REJECTED, sendSignal = false, status = "Llamada rechazada")
                }
            }

            EnvelopeTypes.CALL_END -> {
                if (_callState.value.callId == callId) {
                    val finalStatus = if (_callState.value.phase == CallPhase.ACTIVE) {
                        CallStatuses.COMPLETED
                    } else {
                        CallStatuses.MISSED
                    }
                    endCallInternal(finalStatus, sendSignal = false, status = "Llamada finalizada")
                }
            }

            EnvelopeTypes.CALL_MEDIA_STATE -> {
                if (_callState.value.callId == callId) {
                    _callState.update {
                        it.copy(
                            remoteMuted = envelope.payload.optBoolean("muted", it.remoteMuted),
                            remoteCameraEnabled = envelope.payload.optBoolean("video", it.remoteCameraEnabled)
                        )
                    }
                }
            }
        }
    }

    fun acceptIncomingCall() {
        val state = _callState.value
        if (state.phase != CallPhase.INCOMING_RINGING) return
        scope.launch {
            networkManager.sendEnvelope(
                state.peerId,
                ProtocolEnvelope(
                    type = EnvelopeTypes.CALL_ACCEPT,
                    messageId = UUID.randomUUID().toString(),
                    senderId = localDeviceId,
                    senderName = localDeviceName,
                    payload = JSONObject().put("callId", state.callId)
                )
            )
        }
        activateCall()
    }

    fun rejectIncomingCall() {
        endCallInternal(CallStatuses.REJECTED, sendSignal = true, signalType = EnvelopeTypes.CALL_REJECT, status = "Rechazada")
    }

    fun hangUp() {
        val status = if (_callState.value.phase == CallPhase.ACTIVE) CallStatuses.COMPLETED else CallStatuses.MISSED
        endCallInternal(status, sendSignal = true, signalType = EnvelopeTypes.CALL_END, status = "Finalizada")
    }

    fun toggleMute() {
        val newMuted = !_callState.value.isMuted
        _callState.update { it.copy(isMuted = newMuted) }
        sendMediaState()
    }

    fun toggleSpeaker() {
        val newSpeaker = !_callState.value.isSpeakerOn
        _callState.update { it.copy(isSpeakerOn = newSpeaker) }
        applyAudioRouting(newSpeaker)
    }

    fun toggleCamera() {
        val newCam = !_callState.value.isCameraEnabled
        _callState.update { it.copy(isCameraEnabled = newCam, isVideo = it.isVideo || newCam) }
        sendMediaState()
    }

    fun switchCamera() {
        _callState.update { it.copy(useFrontCamera = !it.useFrontCamera) }
    }

    fun sendCameraFrame(image: ImageProxy) {
        val state = _callState.value
        if (state.phase != CallPhase.ACTIVE || !state.isCameraEnabled) {
            image.close()
            return
        }
        val now = System.currentTimeMillis()
        // Cap at ~10 fps to stay crisp & smooth over local Wi-Fi
        if (now - lastVideoFrameSentAt < 95L) {
            image.close()
            return
        }
        lastVideoFrameSentAt = now
        try {
            val jpegBytes = yuvImageProxyToJpeg(image, maxWidth = 360, quality = 55) ?: return
            val callIdBytes = state.callId.toByteArray(Charsets.UTF_8)
            val baos = ByteArrayOutputStream(12 + callIdBytes.size + jpegBytes.size)
            val dos = DataOutputStream(baos)
            dos.writeInt(videoSeq++)
            dos.writeInt(image.imageInfo.rotationDegrees)
            dos.writeInt(callIdBytes.size)
            dos.write(callIdBytes)
            dos.write(jpegBytes)
            dos.flush()
            networkManager.sendBinaryFrameNonBlocking(
                state.peerId,
                ProtocolConstants.FRAME_VIDEO,
                baos.toByteArray()
            )
        } catch (e: Exception) {
            Log.w(TAG, "Video frame encode failed", e)
        } finally {
            image.close()
        }
    }

    private fun activateCall() {
        _callState.update { it.copy(phase = CallPhase.ACTIVE, statusText = "Conectado · Cifrado TLS") }
        applyAudioRouting(_callState.value.isSpeakerOn)
        startTimer()
        startAudioPipeline()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && _callState.value.phase == CallPhase.ACTIVE) {
                delay(1000L)
                _callState.update { it.copy(durationSeconds = it.durationSeconds + 1) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioPipeline() {
        audioSendJob?.cancel()
        audioSendJob = scope.launch {
            runCatching {
                val minRec = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    .coerceAtLeast(FRAME_BYTES * 2)
                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minRec
                )
                audioRecord = recorder
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
                }
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
                }

                val minPlay = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    .coerceAtLeast(FRAME_BYTES * 2)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build()
                    )
                    .setBufferSizeInBytes(minPlay)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                audioTrack = track
                track.play()
                recorder.startRecording()

                val pcm = ByteArray(FRAME_BYTES)
                while (isActive && _callState.value.phase == CallPhase.ACTIVE) {
                    val read = recorder.read(pcm, 0, pcm.size)
                    val state = _callState.value
                    if (read > 0 && !state.isMuted) {
                        val idBytes = state.callId.toByteArray(Charsets.UTF_8)
                        val baos = ByteArrayOutputStream(8 + idBytes.size + read)
                        val dos = DataOutputStream(baos)
                        dos.writeInt(audioSeq++)
                        dos.writeInt(idBytes.size)
                        dos.write(idBytes)
                        dos.write(pcm, 0, read)
                        dos.flush()
                        networkManager.sendBinaryFrame(
                            state.peerId,
                            ProtocolConstants.FRAME_AUDIO,
                            baos.toByteArray()
                        )
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "Audio pipeline error (check RECORD_AUDIO permission)", err)
            }
        }
    }

    private fun playAudioFrame(data: ByteArray) {
        val track = audioTrack ?: return
        runCatching {
            val dis = DataInputStream(ByteArrayInputStream(data))
            dis.readInt() // seq
            val idLen = dis.readInt()
            if (idLen < 0 || idLen > 128) return
            dis.skipBytes(idLen)
            val pcmLen = dis.available()
            val pcm = ByteArray(pcmLen)
            dis.readFully(pcm)
            track.write(pcm, 0, pcm.size)
        }
    }

    private fun decodeAndDisplayVideoFrame(data: ByteArray) {
        runCatching {
            val dis = DataInputStream(ByteArrayInputStream(data))
            dis.readInt() // seq
            val rotation = dis.readInt()
            val idLen = dis.readInt()
            if (idLen < 0 || idLen > 128) return
            dis.skipBytes(idLen)
            val jpegLen = dis.available()
            val jpeg = ByteArray(jpegLen)
            dis.readFully(jpeg)
            val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return
            val oriented = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }
            _callState.update { it.copy(remoteVideoFrame = oriented, remoteCameraEnabled = true) }
        }
    }

    private fun sendMediaState() {
        val state = _callState.value
        if (state.callId.isBlank() || state.peerId.isBlank()) return
        scope.launch {
            networkManager.sendEnvelope(
                state.peerId,
                ProtocolEnvelope(
                    type = EnvelopeTypes.CALL_MEDIA_STATE,
                    messageId = UUID.randomUUID().toString(),
                    senderId = localDeviceId,
                    senderName = localDeviceName,
                    payload = JSONObject().apply {
                        put("callId", state.callId)
                        put("muted", state.isMuted)
                        put("video", state.isCameraEnabled)
                    }
                )
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun applyAudioRouting(speakerOn: Boolean) {
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (speakerOn) {
                    val spk = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (spk != null) audioManager.setCommunicationDevice(spk)
                } else {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                audioManager.isSpeakerphoneOn = speakerOn
            }
        }
    }

    private fun stopMedia() {
        timerJob?.cancel()
        timerJob = null
        audioSendJob?.cancel()
        audioSendJob = null
        audioPlayJob?.cancel()
        audioPlayJob = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { audioRecord?.stop(); audioRecord?.release() }
        audioRecord = null
        runCatching { audioTrack?.stop(); audioTrack?.release() }
        audioTrack = null
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audioManager.clearCommunicationDevice()
            audioManager.mode = AudioManager.MODE_NORMAL
        }
    }

    private fun endCallInternal(
        recordStatus: String,
        sendSignal: Boolean,
        signalType: String = EnvelopeTypes.CALL_END,
        status: String
    ) {
        val snapshot = _callState.value
        if (snapshot.phase == CallPhase.IDLE) return
        stopMedia()

        if (sendSignal && snapshot.peerId.isNotBlank()) {
            scope.launch {
                networkManager.sendEnvelope(
                    snapshot.peerId,
                    ProtocolEnvelope(
                        type = signalType,
                        messageId = UUID.randomUUID().toString(),
                        senderId = localDeviceId,
                        senderName = localDeviceName,
                        payload = JSONObject().put("callId", snapshot.callId)
                    )
                )
            }
        }

        scope.launch {
            repository.saveCallRecord(
                CallRecordEntity(
                    id = snapshot.callId.ifBlank { UUID.randomUUID().toString() },
                    peerId = snapshot.peerId,
                    peerName = snapshot.peerName,
                    isVideo = snapshot.isVideo,
                    isIncoming = snapshot.isIncoming,
                    status = recordStatus,
                    durationSeconds = snapshot.durationSeconds
                )
            )
        }

        _callState.update { it.copy(phase = CallPhase.ENDED, statusText = status, remoteVideoFrame = null) }
        scope.launch {
            delay(800L)
            if (_callState.value.phase == CallPhase.ENDED) {
                _callState.value = ActiveCallState()
            }
        }
    }

    private fun yuvImageProxyToJpeg(image: ImageProxy, maxWidth: Int, quality: Int): ByteArray? {
        if (image.planes.size < 3) return null
        val yBuffer = image.planes[0].buffer
        val uBuffer = image.planes[1].buffer
        val vBuffer = image.planes[2].buffer

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()
        val nv21 = ByteArray(ySize + uSize + vSize)

        yBuffer.get(nv21, 0, ySize)
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)

        val yuv = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
        val rawOut = ByteArrayOutputStream()
        yuv.compressToJpeg(Rect(0, 0, image.width, image.height), quality, rawOut)
        val rawBytes = rawOut.toByteArray()

        if (image.width <= maxWidth) return rawBytes
        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return rawBytes
        val scale = maxWidth.toFloat() / bmp.width
        val scaled = Bitmap.createScaledBitmap(bmp, maxWidth, (bmp.height * scale).toInt().coerceAtLeast(1), true)
        val scaledOut = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, scaledOut)
        return scaledOut.toByteArray()
    }

    companion object {
        private const val TAG = "CallEngine"
        private const val SAMPLE_RATE = 16000
        private const val FRAME_BYTES = 1280 // 40ms of 16kHz 16-bit mono PCM
    }
}
