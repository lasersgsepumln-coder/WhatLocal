package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PeerDao {
    @Query("SELECT * FROM peers WHERE isPaired = 1 ORDER BY customName ASC, displayName ASC")
    fun observePairedPeers(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers ORDER BY lastSeen DESC")
    fun observeAllPeers(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getPeerById(deviceId: String): PeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeer(peer: PeerEntity)

    @Update
    suspend fun updatePeer(peer: PeerEntity)

    @Query("UPDATE peers SET customName = :customName WHERE deviceId = :deviceId")
    suspend fun updateCustomName(deviceId: String, customName: String?)

    @Query("UPDATE peers SET avatarPath = :avatarPath WHERE deviceId = :deviceId")
    suspend fun updateAvatarPath(deviceId: String, avatarPath: String?)

    @Query("UPDATE peers SET isBlocked = :blocked WHERE deviceId = :deviceId")
    suspend fun updateBlocked(deviceId: String, blocked: Boolean)

    @Query("UPDATE peers SET ipAddress = :ip, port = :port, lastSeen = :lastSeen WHERE deviceId = :deviceId")
    suspend fun updateEndpoint(deviceId: String, ip: String, port: Int, lastSeen: Long)

    @Query("DELETE FROM peers WHERE deviceId = :deviceId")
    suspend fun deletePeer(deviceId: String)
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY isPinned DESC, lastMessageTime DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    fun observeConversation(id: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getConversation(id: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE isGroup = 0 AND peerId = :peerId LIMIT 1")
    suspend fun getDirectConversation(peerId: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Query("UPDATE conversations SET lastMessagePreview = :preview, lastMessageTime = :time WHERE id = :id")
    suspend fun updateLastMessage(id: String, preview: String, time: Long)

    @Query("UPDATE conversations SET unreadCount = unreadCount + 1, lastMessagePreview = :preview, lastMessageTime = :time WHERE id = :id")
    suspend fun incrementUnread(id: String, preview: String, time: Long)

    @Query("UPDATE conversations SET unreadCount = 0 WHERE id = :id")
    suspend fun clearUnread(id: String)

    @Query("UPDATE conversations SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("UPDATE conversations SET title = :title, avatarPath = :avatarPath WHERE id = :id")
    suspend fun updateGroupDetails(id: String, title: String, avatarPath: String?)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("DELETE FROM conversations")
    suspend fun deleteAllConversations()
}

@Dao
interface GroupMemberDao {
    @Query("SELECT * FROM group_members WHERE conversationId = :conversationId ORDER BY joinedAt ASC")
    fun observeMembers(conversationId: String): Flow<List<GroupMemberEntity>>

    @Query("SELECT * FROM group_members WHERE conversationId = :conversationId")
    suspend fun getMembers(conversationId: String): List<GroupMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembers(members: List<GroupMemberEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMember(member: GroupMemberEntity)

    @Query("DELETE FROM group_members WHERE conversationId = :conversationId AND peerId = :peerId")
    suspend fun removeMember(conversationId: String, peerId: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND content LIKE '%' || :query || '%' AND isDeleted = 0 ORDER BY timestamp DESC")
    suspend fun searchInConversation(conversationId: String, query: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE content LIKE '%' || :query || '%' AND isDeleted = 0 ORDER BY timestamp DESC LIMIT 100")
    suspend fun searchAll(query: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getMessage(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("UPDATE messages SET reactionsJson = :reactionsJson WHERE id = :id")
    suspend fun updateReactions(id: String, reactionsJson: String)

    @Query("UPDATE messages SET isDeleted = 1, content = '' WHERE id = :id")
    suspend fun markDeleted(id: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteMessagesForConversation(conversationId: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun hardDelete(id: String)
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments ORDER BY createdAt DESC")
    fun observeAllAttachments(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE conversationId = :conversationId ORDER BY createdAt DESC")
    fun observeConversationAttachments(conversationId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE id = :id LIMIT 1")
    suspend fun getAttachment(id: String): AttachmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttachment(attachment: AttachmentEntity)

    @Query("UPDATE attachments SET transferState = :state, bytesTransferred = :transferred, speedBytesPerSec = :speed WHERE id = :id")
    suspend fun updateProgress(id: String, state: String, transferred: Long, speed: Long)

    @Query("UPDATE attachments SET transferState = :state, localPath = :localPath, sha256 = :sha256, bytesTransferred = :transferred, speedBytesPerSec = 0 WHERE id = :id")
    suspend fun markCompleted(id: String, state: String, localPath: String, sha256: String, transferred: Long)

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun deleteAttachment(id: String)
}

@Dao
interface CallRecordDao {
    @Query("SELECT * FROM call_records ORDER BY startedAt DESC")
    fun observeCallRecords(): Flow<List<CallRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: CallRecordEntity)

    @Query("DELETE FROM call_records WHERE id = :id")
    suspend fun deleteRecord(id: String)

    @Query("DELETE FROM call_records")
    suspend fun clearAll()
}
