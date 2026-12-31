package com.example.core.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.db.AttachmentEntity
import com.example.data.db.MessageEntity
import com.example.data.db.MessageKinds
import com.example.data.db.MessageStatuses
import com.example.data.db.TransferStates
import com.example.data.repository.WhatLocalRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles real chunked file transfers over authenticated TLS peer connections.
 * Never auto-executes files and never auto-installs APKs.
 */
class FileTransferManager(
    private val context: Context,
    private val repository: WhatLocalRepository,
    private val networkManager: PeerNetworkManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val sendJobs = ConcurrentHashMap<String, Job>()
    private val pendingOutgoingUris = ConcurrentHashMap<String, Uri>()
    private val pendingOutgoingTargets = ConcurrentHashMap<String, List<String>>()
    private val incomingReceivers = ConcurrentHashMap<String, IncomingFileState>()

    init {
        scope.launch {
            networkManager.fileChunks.collect { event ->
                handleIncomingChunk(event.data)
            }
        }
    }

    suspend fun offerFile(
        conversationId: String,
        targetPeerIds: List<String>,
        localDeviceId: String,
        localDeviceName: String,
        uri: Uri,
        isGroup: Boolean
    ): Result<AttachmentEntity> = runCatching {
        val (fileName, mimeType, reportedSize) = NetworkUtils.queryFileMetadata(context, uri)
        val kind = NetworkUtils.classifyMessageKind(fileName, mimeType)
        val isApk = kind == MessageKinds.APK

        val sha256 = context.contentResolver.openInputStream(uri)?.use {
            NetworkUtils.computeSha256(it)
        } ?: ""

        val actualSize = if (reportedSize > 0L) reportedSize else {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }.coerceAtLeast(0L)

        // Persist a private copy preview for outgoing images/files so Coil preview & retries always work
        val savedPreviewPath = if (kind == MessageKinds.IMAGE) {
            runCatching {
                val dir = File(context.filesDir, "received")
                val dest = NetworkUtils.resolveSafeDestination(dir, "sent_$fileName")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                dest.absolutePath
            }.getOrDefault("")
        } else {
            uri.toString()
        }

        val attachmentId = UUID.randomUUID().toString()
        val messageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        val attachment = AttachmentEntity(
            id = attachmentId,
            messageId = messageId,
            conversationId = conversationId,
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = actualSize,
            localPath = savedPreviewPath,
            sha256 = sha256,
            transferState = TransferStates.PENDING,
            bytesTransferred = 0L,
            speedBytesPerSec = 0L,
            isIncoming = false,
            isApk = isApk,
            senderPeerId = localDeviceId,
            createdAt = now
        )
        val msg = MessageEntity(
            id = messageId,
            conversationId = conversationId,
            senderId = localDeviceId,
            senderName = localDeviceName,
            isOutgoing = true,
            content = fileName,
            type = kind,
            status = MessageStatuses.PENDING,
            timestamp = now,
            attachmentId = attachmentId
        )

        repository.saveAttachment(attachment)
        repository.saveMessage(msg, incrementUnread = false)

        pendingOutgoingUris[attachmentId] = uri
        pendingOutgoingTargets[attachmentId] = targetPeerIds

        var sentCount = 0
        for (peerId in targetPeerIds) {
            val env = ProtocolEnvelope(
                type = EnvelopeTypes.FILE_OFFER,
                messageId = messageId,
                senderId = localDeviceId,
                senderName = localDeviceName,
                timestamp = now,
                payload = JSONObject().apply {
                    put("attachmentId", attachmentId)
                    put("conversationId", if (isGroup) conversationId else "dm_$localDeviceId")
                    put("isGroup", isGroup)
                    put("fileName", fileName)
                    put("mimeType", mimeType)
                    put("sizeBytes", actualSize)
                    put("sha256", sha256)
                    put("isApk", isApk)
                }
            )
            if (networkManager.sendEnvelope(peerId, env)) sentCount++
        }

        if (sentCount > 0) {
            repository.updateMessageStatus(messageId, MessageStatuses.SENT)
            repository.updateAttachmentProgress(attachmentId, TransferStates.AWAITING_CONFIRMATION, 0L, 0L)
        } else {
            repository.updateMessageStatus(messageId, MessageStatuses.FAILED)
            repository.updateAttachmentProgress(attachmentId, TransferStates.FAILED, 0L, 0L)
        }

        attachment
    }

    fun acceptIncomingOffer(
        request: IncomingFileRequest,
        localDeviceId: String,
        localDeviceName: String
    ) {
        scope.launch {
            val baseDir = context.getExternalFilesDir("Download/WhatLocal")
                ?: File(context.filesDir, "received")
            val destFile = NetworkUtils.resolveSafeDestination(baseDir, request.fileName)
            val state = IncomingFileState(
                request = request,
                destFile = destFile,
                outStream = FileOutputStream(destFile),
                digest = MessageDigest.getInstance("SHA-256"),
                startedAtMs = System.currentTimeMillis()
            )
            incomingReceivers[request.attachmentId] = state
            repository.updateAttachmentProgress(
                request.attachmentId,
                TransferStates.TRANSFERRING,
                0L,
                0L
            )
            networkManager.sendEnvelope(
                request.senderPeerId,
                ProtocolEnvelope(
                    type = EnvelopeTypes.FILE_ACCEPT,
                    messageId = UUID.randomUUID().toString(),
                    senderId = localDeviceId,
                    senderName = localDeviceName,
                    payload = JSONObject().put("attachmentId", request.attachmentId)
                )
            )
        }
    }

    fun rejectIncomingOffer(
        request: IncomingFileRequest,
        localDeviceId: String,
        localDeviceName: String
    ) {
        scope.launch {
            repository.updateAttachmentProgress(request.attachmentId, TransferStates.REJECTED, 0L, 0L)
            networkManager.sendEnvelope(
                request.senderPeerId,
                ProtocolEnvelope(
                    type = EnvelopeTypes.FILE_REJECT,
                    messageId = UUID.randomUUID().toString(),
                    senderId = localDeviceId,
                    senderName = localDeviceName,
                    payload = JSONObject().put("attachmentId", request.attachmentId)
                )
            )
        }
    }

    fun onRemoteAccepted(attachmentId: String, remotePeerId: String, localDeviceId: String, localDeviceName: String) {
        val uri = pendingOutgoingUris[attachmentId] ?: return
        val job = scope.launch {
            val attachment = repository.getAttachment(attachmentId) ?: return@launch
            repository.updateAttachmentProgress(attachmentId, TransferStates.TRANSFERRING, 0L, 0L)
            val started = System.currentTimeMillis()
            var transferred = 0L
            var lastDbUpdate = 0L

            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(ProtocolConstants.FILE_CHUNK_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        val chunkFrame = encodeFileChunk(attachmentId, transferred, buffer, read)
                        val sent = networkManager.sendBinaryFrame(
                            remotePeerId,
                            ProtocolConstants.FRAME_FILE_CHUNK,
                            chunkFrame
                        )
                        if (!sent) throw IllegalStateException("Conexión perdida durante el envío")
                        transferred += read
                        val now = System.currentTimeMillis()
                        if (now - lastDbUpdate > 180L || transferred >= attachment.sizeBytes) {
                            val elapsedSec = ((now - started).coerceAtLeast(100L)) / 1000.0
                            val speed = (transferred / elapsedSec).toLong()
                            repository.updateAttachmentProgress(
                                attachmentId,
                                TransferStates.TRANSFERRING,
                                transferred,
                                speed
                            )
                            lastDbUpdate = now
                        }
                    }
                } ?: throw IllegalStateException("No se pudo abrir el archivo origen")

                networkManager.sendEnvelope(
                    remotePeerId,
                    ProtocolEnvelope(
                        type = EnvelopeTypes.FILE_COMPLETE,
                        messageId = UUID.randomUUID().toString(),
                        senderId = localDeviceId,
                        senderName = localDeviceName,
                        payload = JSONObject().apply {
                            put("attachmentId", attachmentId)
                            put("sizeBytes", transferred)
                            put("sha256", attachment.sha256)
                        }
                    )
                )
                repository.completeAttachment(
                    attachmentId,
                    TransferStates.COMPLETED,
                    attachment.localPath,
                    attachment.sha256,
                    transferred
                )
                repository.updateMessageStatus(attachment.messageId, MessageStatuses.DELIVERED)
            } catch (e: Exception) {
                Log.w(TAG, "File send error for $attachmentId", e)
                repository.updateAttachmentProgress(attachmentId, TransferStates.FAILED, transferred, 0L)
            } finally {
                sendJobs.remove(attachmentId)
            }
        }
        sendJobs[attachmentId] = job
    }

    fun onRemoteRejected(attachmentId: String) {
        scope.launch {
            repository.updateAttachmentProgress(attachmentId, TransferStates.REJECTED, 0L, 0L)
        }
    }

    fun onRemoteCompleted(attachmentId: String, expectedSha256: String) {
        val state = incomingReceivers.remove(attachmentId) ?: return
        scope.launch {
            runCatching {
                state.outStream.flush()
                state.outStream.close()
                val actualHash = state.digest.digest().joinToString("") { "%02x".format(it) }
                val hashOk = expectedSha256.isBlank() || actualHash.equals(expectedSha256, ignoreCase = true)
                if (hashOk) {
                    repository.completeAttachment(
                        attachmentId,
                        TransferStates.COMPLETED,
                        state.destFile.absolutePath,
                        actualHash,
                        state.bytesReceived
                    )
                    repository.updateMessageStatus(state.request.messageId, MessageStatuses.DELIVERED)
                } else {
                    state.destFile.delete()
                    repository.updateAttachmentProgress(
                        attachmentId,
                        TransferStates.FAILED,
                        state.bytesReceived,
                        0L
                    )
                }
            }.onFailure {
                runCatching { state.outStream.close() }
                repository.updateAttachmentProgress(attachmentId, TransferStates.FAILED, state.bytesReceived, 0L)
            }
        }
    }

    fun cancelTransfer(attachmentId: String, peerId: String?, localDeviceId: String, localDeviceName: String) {
        sendJobs.remove(attachmentId)?.cancel()
        incomingReceivers.remove(attachmentId)?.let { state ->
            runCatching { state.outStream.close() }
            runCatching { state.destFile.delete() }
        }
        scope.launch {
            repository.updateAttachmentProgress(attachmentId, TransferStates.CANCELLED, 0L, 0L)
            if (!peerId.isNullOrBlank()) {
                networkManager.sendEnvelope(
                    peerId,
                    ProtocolEnvelope(
                        type = EnvelopeTypes.FILE_CANCEL,
                        messageId = UUID.randomUUID().toString(),
                        senderId = localDeviceId,
                        senderName = localDeviceName,
                        payload = JSONObject().put("attachmentId", attachmentId)
                    )
                )
            }
        }
    }

    fun retryOutgoing(attachmentId: String, targetPeerIds: List<String>, localDeviceId: String, localDeviceName: String) {
        val uri = pendingOutgoingUris[attachmentId] ?: return
        scope.launch {
            val att = repository.getAttachment(attachmentId) ?: return@launch
            repository.updateAttachmentProgress(attachmentId, TransferStates.AWAITING_CONFIRMATION, 0L, 0L)
            for (peerId in targetPeerIds) {
                networkManager.sendEnvelope(
                    peerId,
                    ProtocolEnvelope(
                        type = EnvelopeTypes.FILE_OFFER,
                        messageId = att.messageId,
                        senderId = localDeviceId,
                        senderName = localDeviceName,
                        payload = JSONObject().apply {
                            put("attachmentId", att.id)
                            put("conversationId", att.conversationId)
                            put("isGroup", att.conversationId.startsWith("grp_"))
                            put("fileName", att.fileName)
                            put("mimeType", att.mimeType)
                            put("sizeBytes", att.sizeBytes)
                            put("sha256", att.sha256)
                            put("isApk", att.isApk)
                        }
                    )
                )
            }
        }
    }

    fun onRemoteCancelled(attachmentId: String) {
        sendJobs.remove(attachmentId)?.cancel()
        incomingReceivers.remove(attachmentId)?.let { state ->
            runCatching { state.outStream.close() }
            runCatching { state.destFile.delete() }
        }
        scope.launch {
            repository.updateAttachmentProgress(attachmentId, TransferStates.CANCELLED, 0L, 0L)
        }
    }

    private suspend fun handleIncomingChunk(data: ByteArray) {
        runCatching {
            val dis = DataInputStream(ByteArrayInputStream(data))
            val idLen = dis.readInt()
            if (idLen <= 0 || idLen > 128) return
            val idBytes = ByteArray(idLen)
            dis.readFully(idBytes)
            val attachmentId = String(idBytes, Charsets.UTF_8)
            dis.readLong() // offset
            val chunkLen = dis.available()
            val chunk = ByteArray(chunkLen)
            dis.readFully(chunk)

            val state = incomingReceivers[attachmentId] ?: return
            state.outStream.write(chunk)
            state.digest.update(chunk)
            state.bytesReceived += chunk.size

            val now = System.currentTimeMillis()
            if (now - state.lastDbUpdate > 180L || state.bytesReceived >= state.request.sizeBytes) {
                val elapsedSec = ((now - state.startedAtMs).coerceAtLeast(100L)) / 1000.0
                val speed = (state.bytesReceived / elapsedSec).toLong()
                repository.updateAttachmentProgress(
                    attachmentId,
                    TransferStates.TRANSFERRING,
                    state.bytesReceived,
                    speed
                )
                state.lastDbUpdate = now
            }
        }.onFailure { Log.w(TAG, "Chunk receive error", it) }
    }

    private fun encodeFileChunk(attachmentId: String, offset: Long, buffer: ByteArray, length: Int): ByteArray {
        val idBytes = attachmentId.toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream(4 + idBytes.size + 8 + length)
        val dos = DataOutputStream(baos)
        dos.writeInt(idBytes.size)
        dos.write(idBytes)
        dos.writeLong(offset)
        dos.write(buffer, 0, length)
        dos.flush()
        return baos.toByteArray()
    }

    fun openSafeFileOrShare(attachment: AttachmentEntity): Intent? {
        if (attachment.localPath.isBlank()) return null
        // Never trigger APK installation intents! For APKs, only offer sharing / viewing folder via DocumentsUI.
        if (attachment.isApk) {
            return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val uri = if (attachment.localPath.startsWith("content://")) {
            Uri.parse(attachment.localPath)
        } else {
            val file = File(attachment.localPath)
            if (!file.exists()) return null
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, attachment.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun shareFileIntent(attachment: AttachmentEntity): Intent? {
        if (attachment.localPath.isBlank()) return null
        val uri = if (attachment.localPath.startsWith("content://")) {
            Uri.parse(attachment.localPath)
        } else {
            val file = File(attachment.localPath)
            if (!file.exists()) return null
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        return Intent(Intent.ACTION_SEND).apply {
            type = attachment.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private class IncomingFileState(
        val request: IncomingFileRequest,
        val destFile: File,
        val outStream: FileOutputStream,
        val digest: MessageDigest,
        val startedAtMs: Long,
        var bytesReceived: Long = 0L,
        var lastDbUpdate: Long = 0L
    )

    companion object {
        private const val TAG = "FileTransferManager"
    }
}
