package com.example.data.repository

import android.content.Context
import com.example.data.db.AttachmentEntity
import com.example.data.db.CallRecordEntity
import com.example.data.db.ConversationEntity
import com.example.data.db.GroupMemberEntity
import com.example.data.db.MessageEntity
import com.example.data.db.PeerEntity
import com.example.data.db.WhatLocalDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class StorageUsage(
    val databaseBytes: Long,
    val receivedFilesBytes: Long,
    val avatarsBytes: Long,
    val totalBytes: Long,
    val receivedFilesCount: Int
)

class WhatLocalRepository(
    private val context: Context,
    private val db: WhatLocalDatabase
) {
    val pairedPeers: Flow<List<PeerEntity>> = db.peerDao().observePairedPeers()
    val allPeers: Flow<List<PeerEntity>> = db.peerDao().observeAllPeers()
    val conversations: Flow<List<ConversationEntity>> = db.conversationDao().observeConversations()
    val allAttachments: Flow<List<AttachmentEntity>> = db.attachmentDao().observeAllAttachments()
    val callRecords: Flow<List<CallRecordEntity>> = db.callRecordDao().observeCallRecords()

    fun observeConversation(id: String): Flow<ConversationEntity?> =
        db.conversationDao().observeConversation(id)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        db.messageDao().observeMessages(conversationId)

    fun observeGroupMembers(conversationId: String): Flow<List<GroupMemberEntity>> =
        db.groupMemberDao().observeMembers(conversationId)

    fun observeConversationAttachments(conversationId: String): Flow<List<AttachmentEntity>> =
        db.attachmentDao().observeConversationAttachments(conversationId)

    suspend fun getPeerById(deviceId: String): PeerEntity? = db.peerDao().getPeerById(deviceId)
    suspend fun upsertPeer(peer: PeerEntity) = db.peerDao().upsertPeer(peer)
    suspend fun updatePeerCustomName(deviceId: String, name: String?) =
        db.peerDao().updateCustomName(deviceId, name?.trim()?.ifEmpty { null })
    suspend fun updatePeerAvatar(deviceId: String, avatarPath: String?) =
        db.peerDao().updateAvatarPath(deviceId, avatarPath)
    suspend fun setPeerBlocked(deviceId: String, blocked: Boolean) =
        db.peerDao().updateBlocked(deviceId, blocked)
    suspend fun updatePeerEndpoint(deviceId: String, ip: String, port: Int) =
        db.peerDao().updateEndpoint(deviceId, ip, port, System.currentTimeMillis())
    suspend fun deletePeer(deviceId: String) {
        val conv = db.conversationDao().getDirectConversation(deviceId)
        if (conv != null) db.conversationDao().deleteConversation(conv.id)
        db.peerDao().deletePeer(deviceId)
    }

    suspend fun getOrCreateDirectConversation(peer: PeerEntity): ConversationEntity {
        val existing = db.conversationDao().getDirectConversation(peer.deviceId)
        if (existing != null) return existing
        val conv = ConversationEntity(
            id = "dm_${peer.deviceId}",
            title = peer.effectiveName,
            isGroup = false,
            peerId = peer.deviceId,
            avatarPath = peer.avatarPath,
            lastMessagePreview = "Conversación cifrada lista",
            lastMessageTime = System.currentTimeMillis()
        )
        db.conversationDao().upsertConversation(conv)
        return conv
    }

    suspend fun getConversation(id: String): ConversationEntity? = db.conversationDao().getConversation(id)
    suspend fun upsertConversation(conversation: ConversationEntity) = db.conversationDao().upsertConversation(conversation)
    suspend fun clearUnread(conversationId: String) = db.conversationDao().clearUnread(conversationId)
    suspend fun setPinned(conversationId: String, pinned: Boolean) = db.conversationDao().setPinned(conversationId, pinned)
    suspend fun deleteConversation(conversationId: String) = db.conversationDao().deleteConversation(conversationId)
    suspend fun deleteAllConversations() = db.conversationDao().deleteAllConversations()

    suspend fun updateGroupDetails(conversationId: String, title: String, avatarPath: String?) =
        db.conversationDao().updateGroupDetails(conversationId, title, avatarPath)

    suspend fun getGroupMembers(conversationId: String): List<GroupMemberEntity> =
        db.groupMemberDao().getMembers(conversationId)

    suspend fun insertGroupMembers(members: List<GroupMemberEntity>) =
        db.groupMemberDao().insertMembers(members)

    suspend fun insertGroupMember(member: GroupMemberEntity) =
        db.groupMemberDao().insertMember(member)

    suspend fun removeGroupMember(conversationId: String, peerId: String) =
        db.groupMemberDao().removeMember(conversationId, peerId)

    suspend fun saveMessage(message: MessageEntity, incrementUnread: Boolean = false) {
        db.messageDao().upsertMessage(message)
        val preview = when {
            message.isDeleted -> "Mensaje eliminado"
            message.content.isNotBlank() -> message.content.take(80)
            else -> message.type
        }
        if (incrementUnread) {
            db.conversationDao().incrementUnread(message.conversationId, preview, message.timestamp)
        } else {
            db.conversationDao().updateLastMessage(message.conversationId, preview, message.timestamp)
        }
    }

    suspend fun getMessage(id: String): MessageEntity? = db.messageDao().getMessage(id)
    suspend fun updateMessageStatus(id: String, status: String) = db.messageDao().updateStatus(id, status)
    suspend fun markMessageDeleted(id: String) = db.messageDao().markDeleted(id)
    suspend fun searchMessagesInConversation(conversationId: String, query: String): List<MessageEntity> =
        db.messageDao().searchInConversation(conversationId, query)
    suspend fun searchAllMessages(query: String): List<MessageEntity> =
        db.messageDao().searchAll(query)

    suspend fun toggleReaction(messageId: String, emoji: String, actorId: String): String? {
        val message = db.messageDao().getMessage(messageId) ?: return null
        val json = runCatching { JSONObject(message.reactionsJson) }.getOrDefault(JSONObject())
        val current = json.optString(actorId, "")
        if (current == emoji) json.remove(actorId) else json.put(actorId, emoji)
        val updated = json.toString()
        db.messageDao().updateReactions(messageId, updated)
        return updated
    }

    suspend fun applyReactionsJson(messageId: String, reactionsJson: String) {
        db.messageDao().updateReactions(messageId, reactionsJson)
    }

    suspend fun saveAttachment(attachment: AttachmentEntity) = db.attachmentDao().upsertAttachment(attachment)
    suspend fun getAttachment(id: String): AttachmentEntity? = db.attachmentDao().getAttachment(id)
    suspend fun updateAttachmentProgress(id: String, state: String, bytes: Long, speed: Long) =
        db.attachmentDao().updateProgress(id, state, bytes, speed)
    suspend fun completeAttachment(id: String, state: String, localPath: String, sha256: String, bytes: Long) =
        db.attachmentDao().markCompleted(id, state, localPath, sha256, bytes)

    suspend fun deleteAttachmentAndFile(attachment: AttachmentEntity) = withContext(Dispatchers.IO) {
        if (attachment.localPath.isNotBlank()) {
            runCatching { File(attachment.localPath).delete() }
        }
        db.attachmentDao().deleteAttachment(attachment.id)
    }

    suspend fun saveCallRecord(record: CallRecordEntity) = db.callRecordDao().insertRecord(record)
    suspend fun deleteCallRecord(id: String) = db.callRecordDao().deleteRecord(id)
    suspend fun clearCallRecords() = db.callRecordDao().clearAll()

    suspend fun calculateStorageUsage(): StorageUsage = withContext(Dispatchers.IO) {
        val dbFile = context.getDatabasePath("whatlocal_local.db")
        val dbBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
            File(dbFile.path + "-wal").let { if (it.exists()) it.length() else 0L }
        val receivedDir = File(context.filesDir, "received")
        val extDir = context.getExternalFilesDir("Download/WhatLocal")
        val avatarsDir = File(context.filesDir, "avatars")
        val receivedInternal = folderStats(receivedDir)
        val receivedExternal = if (extDir != null) folderStats(extDir) else (0L to 0)
        val avatars = folderStats(avatarsDir)
        val totalReceived = receivedInternal.first + receivedExternal.first
        val countReceived = receivedInternal.second + receivedExternal.second
        StorageUsage(
            databaseBytes = dbBytes,
            receivedFilesBytes = totalReceived,
            avatarsBytes = avatars.first,
            totalBytes = dbBytes + totalReceived + avatars.first,
            receivedFilesCount = countReceived
        )
    }

    suspend fun clearReceivedFiles() = withContext(Dispatchers.IO) {
        File(context.filesDir, "received").deleteRecursively()
        context.getExternalFilesDir("Download/WhatLocal")?.deleteRecursively()
    }

    private fun folderStats(dir: File): Pair<Long, Int> {
        if (!dir.exists()) return 0L to 0
        var bytes = 0L
        var count = 0
        dir.walkTopDown().filter { it.isFile }.forEach {
            bytes += it.length()
            count++
        }
        return bytes to count
    }
}
