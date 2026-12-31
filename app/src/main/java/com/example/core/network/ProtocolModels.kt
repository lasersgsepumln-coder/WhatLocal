package com.example.core.network

import org.json.JSONArray
import org.json.JSONObject

/**
 * WhatLocal Local Protocol v1 (WL1)
 *
 * Frame format over TLS socket:
 *   [1 byte frameType] [4 bytes big-endian payloadLength] [payloadLength bytes]
 *
 * Frame types:
 *   0x01 = JSON control/message frame (UTF-8)
 *   0x02 = Binary file chunk: [4 bytes attachmentIdLen][attachmentId UTF-8][8 bytes offset][chunk bytes]
 *   0x03 = Binary audio PCM frame (16kHz mono 16-bit LE): [4 bytes seq][callId len][callId][pcm bytes]
 *   0x04 = Binary video JPEG frame: [4 bytes seq][4 bytes rotation][callId len][callId][jpeg bytes]
 *
 * Designed to be clean, minimal, and easy to implement on Windows and Linux clients.
 */
object ProtocolConstants {
    const val PROTOCOL_VERSION = 1
    const val NSD_SERVICE_TYPE = "_whatlocal._tcp."

    const val FRAME_JSON: Byte = 0x01
    const val FRAME_FILE_CHUNK: Byte = 0x02
    const val FRAME_AUDIO: Byte = 0x03
    const val FRAME_VIDEO: Byte = 0x04

    const val MAX_JSON_FRAME_BYTES = 1024 * 1024 * 2 // 2 MB
    const val MAX_BINARY_FRAME_BYTES = 1024 * 1024 * 4 // 4 MB
    const val FILE_CHUNK_SIZE = 32 * 1024 // 32 KB
}

object EnvelopeTypes {
    const val HELLO = "HELLO"
    const val PAIR_REQUEST = "PAIR_REQUEST"
    const val PAIR_ACCEPT = "PAIR_ACCEPT"
    const val PAIR_REJECT = "PAIR_REJECT"
    const val PING = "PING"
    const val PONG = "PONG"

    const val CHAT_TEXT = "CHAT_TEXT"
    const val CHAT_ACK = "CHAT_ACK"
    const val CHAT_REACTION = "CHAT_REACTION"
    const val CHAT_DELETE = "CHAT_DELETE"

    const val GROUP_CREATE = "GROUP_CREATE"
    const val GROUP_UPDATE = "GROUP_UPDATE"
    const val GROUP_TEXT = "GROUP_TEXT"

    const val FILE_OFFER = "FILE_OFFER"
    const val FILE_ACCEPT = "FILE_ACCEPT"
    const val FILE_REJECT = "FILE_REJECT"
    const val FILE_COMPLETE = "FILE_COMPLETE"
    const val FILE_CANCEL = "FILE_CANCEL"

    const val CALL_OFFER = "CALL_OFFER"
    const val CALL_RINGING = "CALL_RINGING"
    const val CALL_ACCEPT = "CALL_ACCEPT"
    const val CALL_REJECT = "CALL_REJECT"
    const val CALL_END = "CALL_END"
    const val CALL_MEDIA_STATE = "CALL_MEDIA_STATE"
}

data class ProtocolEnvelope(
    val type: String,
    val messageId: String,
    val senderId: String,
    val senderName: String,
    val timestamp: Long = System.currentTimeMillis(),
    val payload: JSONObject = JSONObject()
) {
    fun toJsonString(): String = JSONObject().apply {
        put("v", ProtocolConstants.PROTOCOL_VERSION)
        put("type", type)
        put("id", messageId)
        put("senderId", senderId)
        put("senderName", senderName)
        put("ts", timestamp)
        put("payload", payload)
    }.toString()

    companion object {
        fun fromJsonString(raw: String): ProtocolEnvelope {
            val obj = JSONObject(raw)
            return ProtocolEnvelope(
                type = obj.getString("type"),
                messageId = obj.optString("id", ""),
                senderId = obj.optString("senderId", ""),
                senderName = obj.optString("senderName", "Dispositivo"),
                timestamp = obj.optLong("ts", System.currentTimeMillis()),
                payload = obj.optJSONObject("payload") ?: JSONObject()
            )
        }
    }
}

data class PairingQrData(
    val version: Int = ProtocolConstants.PROTOCOL_VERSION,
    val deviceId: String,
    val displayName: String,
    val ipAddress: String,
    val port: Int,
    val fingerprint: String,
    val pairingCode: String
) {
    fun encode(): String = JSONObject().apply {
        put("wl", version)
        put("id", deviceId)
        put("name", displayName)
        put("ip", ipAddress)
        put("port", port)
        put("fp", fingerprint)
        put("code", pairingCode)
    }.toString()

    companion object {
        fun decode(raw: String): PairingQrData? = runCatching {
            val obj = JSONObject(raw.trim())
            if (!obj.has("ip") || !obj.has("port")) return null
            val port = obj.getInt("port")
            if (port !in 1024..65535) return null
            PairingQrData(
                version = obj.optInt("wl", 1),
                deviceId = obj.optString("id", ""),
                displayName = obj.optString("name", "Dispositivo local"),
                ipAddress = obj.getString("ip"),
                port = port,
                fingerprint = obj.optString("fp", ""),
                pairingCode = obj.optString("code", "")
            )
        }.getOrNull()
    }
}

data class DiscoveredPeer(
    val serviceName: String,
    val deviceId: String,
    val displayName: String,
    val ipAddress: String,
    val port: Int,
    val shortFingerprint: String,
    val lastSeen: Long = System.currentTimeMillis()
)

data class PendingPairRequest(
    val deviceId: String,
    val displayName: String,
    val ipAddress: String,
    val port: Int,
    val certFingerprint: String,
    val pairingCodeUsed: String,
    val codeMatched: Boolean,
    val receivedAt: Long = System.currentTimeMillis()
)

data class IncomingFileRequest(
    val attachmentId: String,
    val messageId: String,
    val conversationId: String,
    val senderPeerId: String,
    val senderName: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isApk: Boolean,
    val sha256: String
)

fun List<String>.toJsonArray(): JSONArray = JSONArray().also { arr -> forEach { arr.put(it) } }
fun JSONArray.toStringList(): List<String> = (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }
