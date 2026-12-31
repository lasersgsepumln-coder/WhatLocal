package com.example.core.network

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.data.db.MessageKinds
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object NetworkUtils {

    fun getLocalIpv4Addresses(): List<String> {
        val result = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (!ip.startsWith("169.254.")) {
                            // Prefer Wi-Fi / hotspot interfaces first
                            if (iface.name.startsWith("wlan") || iface.name.startsWith("ap")) {
                                result.add(0, ip)
                            } else {
                                result.add(ip)
                            }
                        }
                    }
                }
            }
        }
        return result.distinct()
    }

    fun primaryLocalIp(): String = getLocalIpv4Addresses().firstOrNull() ?: "Sin Wi-Fi local"

    fun isValidIpv4OrHost(host: String): Boolean {
        val trimmed = host.trim()
        if (trimmed.isEmpty() || trimmed.length > 253) return false
        val ipv4Regex = Regex("""^((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)$""")
        if (ipv4Regex.matches(trimmed)) return true
        val hostRegex = Regex("""^[a-zA-Z0-9][a-zA-Z0-9.-]*[a-zA-Z0-9]$""")
        return hostRegex.matches(trimmed)
    }

    fun sanitizeFileName(rawName: String): String {
        val stripped = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("""[^\w.\- ()áéíóúÁÉÍÓÚñÑ]"""), "_")
            .trim()
            .trimStart('.')
        return stripped.take(120).ifBlank { "archivo_local" }
    }

    fun resolveSafeDestination(baseDir: File, fileName: String): File {
        baseDir.mkdirs()
        val safeName = sanitizeFileName(fileName)
        var target = File(baseDir, safeName)
        val dotIndex = safeName.lastIndexOf('.')
        val stem = if (dotIndex > 0) safeName.substring(0, dotIndex) else safeName
        val ext = if (dotIndex > 0) safeName.substring(dotIndex) else ""
        var counter = 1
        while (target.exists() && counter < 500) {
            target = File(baseDir, "${stem}_$counter$ext")
            counter++
        }
        val canonicalBase = baseDir.canonicalPath + File.separator
        val canonicalTarget = target.canonicalPath
        require(canonicalTarget.startsWith(canonicalBase)) { "Ruta de archivo inválida" }
        return target
    }

    fun classifyMessageKind(fileName: String, mimeType: String): String {
        val lowerName = fileName.lowercase(Locale.ROOT)
        val lowerMime = mimeType.lowercase(Locale.ROOT)
        return when {
            lowerName.endsWith(".apk") || lowerMime == "application/vnd.android.package-archive" -> MessageKinds.APK
            lowerMime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".webp") || lowerName.endsWith(".gif") -> MessageKinds.IMAGE
            lowerMime.startsWith("video/") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") || lowerName.endsWith(".webm") -> MessageKinds.VIDEO
            lowerMime.startsWith("audio/") || lowerName.endsWith(".mp3") || lowerName.endsWith(".wav") || lowerName.endsWith(".ogg") || lowerName.endsWith(".m4a") -> MessageKinds.AUDIO
            else -> MessageKinds.DOCUMENT
        }
    }

    fun queryFileMetadata(context: Context, uri: Uri): Triple<String, String, Long> {
        var name = "archivo"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        val mime = context.contentResolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase(Locale.ROOT))
            ?: "application/octet-stream"
        return Triple(sanitizeFileName(name), mime, size)
    }

    fun computeSha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        var read = input.read(buf)
        while (read >= 0) {
            if (read > 0) digest.update(buf, 0, read)
            read = input.read(buf)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.getDefault(), "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.getDefault(), "%.1f MB", mb)
        return String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
    }

    fun formatSpeed(bytesPerSec: Long): String = "${formatBytes(bytesPerSec)}/s"

    fun formatShortTime(timestamp: Long): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return fmt.format(Date(timestamp))
    }

    fun formatConversationTime(timestamp: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = timestamp }
        return when {
            now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) ->
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
            now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR) == 1 ->
                "Ayer"
            else ->
                SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(timestamp))
        }
    }

    fun formatDuration(seconds: Int): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }
}
