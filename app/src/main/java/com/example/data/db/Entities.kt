package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey val deviceId: String,
    val displayName: String,
    val customName: String? = null,
    val avatarPath: String? = null,
    val ipAddress: String = "",
    val port: Int = 45454,
    val certFingerprint: String = "",
    val isPaired: Boolean = false,
    val isBlocked: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis()
) {
    val effectiveName: String
        get() = customName?.takeIf { it.isNotBlank() } ?: displayName.ifBlank { "Dispositivo local" }
}

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val isGroup: Boolean = false,
    val peerId: String? = null,
    val avatarPath: String? = null,
    val lastMessagePreview: String = "",
    val lastMessageTime: Long = System.currentTimeMillis(),
    val unreadCount: Int = 0,
    val isPinned: Boolean = false
)

@Entity(
    tableName = "group_members",
    primaryKeys = ["conversationId", "peerId"],
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId"), Index("peerId")]
)
data class GroupMemberEntity(
    val conversationId: String,
    val peerId: String,
    val displayName: String,
    val role: String = "member",
    val joinedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId"), Index("timestamp")]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val isOutgoing: Boolean,
    val content: String,
    val type: String = MessageKinds.TEXT,
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val reactionsJson: String = "{}",
    val status: String = MessageStatuses.PENDING,
    val timestamp: Long = System.currentTimeMillis(),
    val attachmentId: String? = null,
    val isDeleted: Boolean = false
)

@Entity(
    tableName = "attachments",
    indices = [Index("conversationId"), Index("messageId")]
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val conversationId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String = "",
    val sha256: String = "",
    val transferState: String = TransferStates.PENDING,
    val bytesTransferred: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val isIncoming: Boolean = false,
    val isApk: Boolean = false,
    val senderPeerId: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "call_records",
    indices = [Index("startedAt")]
)
data class CallRecordEntity(
    @PrimaryKey val id: String,
    val peerId: String,
    val peerName: String,
    val isVideo: Boolean,
    val isIncoming: Boolean,
    val status: String,
    val startedAt: Long = System.currentTimeMillis(),
    val durationSeconds: Int = 0
)

object MessageKinds {
    const val TEXT = "TEXT"
    const val IMAGE = "IMAGE"
    const val VIDEO = "VIDEO"
    const val AUDIO = "AUDIO"
    const val DOCUMENT = "DOCUMENT"
    const val APK = "APK"
    const val SYSTEM = "SYSTEM"
}

object MessageStatuses {
    const val PENDING = "PENDING"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"
    const val READ = "READ"
    const val FAILED = "FAILED"
}

object TransferStates {
    const val PENDING = "PENDING"
    const val AWAITING_CONFIRMATION = "AWAITING_CONFIRMATION"
    const val TRANSFERRING = "TRANSFERRING"
    const val COMPLETED = "COMPLETED"
    const val CANCELLED = "CANCELLED"
    const val FAILED = "FAILED"
    const val REJECTED = "REJECTED"
}

object CallStatuses {
    const val COMPLETED = "COMPLETED"
    const val MISSED = "MISSED"
    const val REJECTED = "REJECTED"
    const val FAILED = "FAILED"
}
