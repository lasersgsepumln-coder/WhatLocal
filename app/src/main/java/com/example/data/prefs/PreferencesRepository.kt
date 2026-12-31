package com.example.data.prefs

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentOption
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.SecureRandom
import java.util.UUID

private val Context.whatLocalDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "whatlocal_settings"
)

data class AppSettings(
    val deviceId: String = "",
    val deviceName: String = "",
    val deviceAvatarPath: String? = null,
    val listenPort: Int = 45454,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentOption: AccentOption = AccentOption.VIOLET,
    val notificationsEnabled: Boolean = true,
    val autoDiscoveryEnabled: Boolean = true,
    val isVisibleOnLan: Boolean = true,
    val requireConnectionConfirmation: Boolean = true,
    val requireFileConfirmation: Boolean = true,
    val pairingCode: String = "",
    val pairingCodeExpiresAt: Long = 0L
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val DEVICE_AVATAR = stringPreferencesKey("device_avatar")
        val LISTEN_PORT = intPreferencesKey("listen_port")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val AUTO_DISCOVERY_ENABLED = booleanPreferencesKey("auto_discovery_enabled")
        val VISIBLE_ON_LAN = booleanPreferencesKey("visible_on_lan")
        val REQUIRE_CONN_CONFIRM = booleanPreferencesKey("require_connection_confirmation")
        val REQUIRE_FILE_CONFIRM = booleanPreferencesKey("require_file_confirmation")
        val PAIRING_CODE = stringPreferencesKey("pairing_code")
        val PAIRING_CODE_EXPIRES = longPreferencesKey("pairing_code_expires")
    }

    private val random = SecureRandom()
    private val codeAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    val settingsFlow: Flow<AppSettings> = context.whatLocalDataStore.data.map { prefs ->
        AppSettings(
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            deviceName = prefs[Keys.DEVICE_NAME] ?: defaultDeviceName(),
            deviceAvatarPath = prefs[Keys.DEVICE_AVATAR],
            listenPort = prefs[Keys.LISTEN_PORT] ?: DEFAULT_PORT,
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.id),
            accentOption = AccentOption.fromId(prefs[Keys.ACCENT_COLOR] ?: AccentOption.VIOLET.id),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            autoDiscoveryEnabled = prefs[Keys.AUTO_DISCOVERY_ENABLED] ?: true,
            isVisibleOnLan = prefs[Keys.VISIBLE_ON_LAN] ?: true,
            requireConnectionConfirmation = prefs[Keys.REQUIRE_CONN_CONFIRM] ?: true,
            requireFileConfirmation = prefs[Keys.REQUIRE_FILE_CONFIRM] ?: true,
            pairingCode = prefs[Keys.PAIRING_CODE] ?: "",
            pairingCodeExpiresAt = prefs[Keys.PAIRING_CODE_EXPIRES] ?: 0L
        )
    }

    suspend fun ensureInitialized(): AppSettings {
        val current = settingsFlow.first()
        if (current.deviceId.isBlank() || current.pairingCode.isBlank() || current.pairingCodeExpiresAt < System.currentTimeMillis()) {
            val newId = current.deviceId.ifBlank { UUID.randomUUID().toString() }
            val newName = current.deviceName.ifBlank { defaultDeviceName() }
            val newCode = if (current.pairingCode.isBlank() || current.pairingCodeExpiresAt < System.currentTimeMillis()) {
                generateCode()
            } else {
                current.pairingCode
            }
            val expires = if (current.pairingCodeExpiresAt < System.currentTimeMillis()) {
                System.currentTimeMillis() + PAIRING_CODE_TTL_MS
            } else {
                current.pairingCodeExpiresAt
            }
            context.whatLocalDataStore.edit { prefs ->
                prefs[Keys.DEVICE_ID] = newId
                prefs[Keys.DEVICE_NAME] = newName
                prefs[Keys.LISTEN_PORT] = current.listenPort.takeIf { it in 1024..65535 } ?: DEFAULT_PORT
                prefs[Keys.PAIRING_CODE] = newCode
                prefs[Keys.PAIRING_CODE_EXPIRES] = expires
            }
            return settingsFlow.first()
        }
        return current
    }

    suspend fun regeneratePairingCode(): Pair<String, Long> {
        val code = generateCode()
        val expiresAt = System.currentTimeMillis() + PAIRING_CODE_TTL_MS
        context.whatLocalDataStore.edit { prefs ->
            prefs[Keys.PAIRING_CODE] = code
            prefs[Keys.PAIRING_CODE_EXPIRES] = expiresAt
        }
        return code to expiresAt
    }

    suspend fun setDeviceName(name: String) {
        val trimmed = name.trim().take(40)
        if (trimmed.isNotEmpty()) {
            context.whatLocalDataStore.edit { it[Keys.DEVICE_NAME] = trimmed }
        }
    }

    suspend fun setDeviceAvatarPath(path: String?) {
        context.whatLocalDataStore.edit { prefs ->
            if (path.isNullOrBlank()) prefs.remove(Keys.DEVICE_AVATAR)
            else prefs[Keys.DEVICE_AVATAR] = path
        }
    }

    suspend fun setListenPort(port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        context.whatLocalDataStore.edit { it[Keys.LISTEN_PORT] = safePort }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.whatLocalDataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun setAccentOption(option: AccentOption) {
        context.whatLocalDataStore.edit { it[Keys.ACCENT_COLOR] = option.id }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.whatLocalDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setAutoDiscoveryEnabled(enabled: Boolean) {
        context.whatLocalDataStore.edit { it[Keys.AUTO_DISCOVERY_ENABLED] = enabled }
    }

    suspend fun setVisibleOnLan(visible: Boolean) {
        context.whatLocalDataStore.edit { it[Keys.VISIBLE_ON_LAN] = visible }
    }

    suspend fun setRequireConnectionConfirmation(require: Boolean) {
        context.whatLocalDataStore.edit { it[Keys.REQUIRE_CONN_CONFIRM] = require }
    }

    suspend fun setRequireFileConfirmation(require: Boolean) {
        context.whatLocalDataStore.edit { it[Keys.REQUIRE_FILE_CONFIRM] = require }
    }

    private fun generateCode(): String = buildString {
        repeat(6) {
            append(codeAlphabet[random.nextInt(codeAlphabet.length)])
        }
    }

    private fun defaultDeviceName(): String {
        val model = Build.MODEL.orEmpty().trim()
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            .replaceFirstChar { it.uppercaseChar() }
        return when {
            model.isBlank() -> "Dispositivo Android"
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model".trim()
        }.take(32)
    }

    companion object {
        const val DEFAULT_PORT = 45454
        const val PAIRING_CODE_TTL_MS = 10 * 60 * 1000L
    }
}
