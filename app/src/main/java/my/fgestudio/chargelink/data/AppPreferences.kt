package my.fgestudio.chargelink.data

import android.content.Context
import android.os.Build
import my.fgestudio.chargelink.BuildConfig
import org.json.JSONArray
import java.net.URI
import java.util.UUID

interface DeviceSessionStore {
    val deviceId: String
    val deviceName: String
    val deviceIcon: String
    val threshold: Int
    val reminderIntervalMinutes: Int
    val monitorEnabled: Boolean
    val roomCode: String?
    val authToken: String?
    var chargeSessionId: String?
    val pendingStoppedSessions: Set<String>
    fun nextStatusRevision(): Long
    fun acknowledgeStops(sessions: Set<String>)
}

class AppPreferences(context: Context) : DeviceSessionStore {
    private val appContext = context.applicationContext
    private val values = appContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override val deviceId: String
        get() = values.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
            values.edit().putString(KEY_DEVICE_ID, it).apply()
        }

    override var deviceName: String
        get() = values.getString(KEY_DEVICE_NAME, null)?.takeIf { it.isNotBlank() } ?: defaultDeviceName()
        set(value) = values.edit().putString(KEY_DEVICE_NAME, value.trim().take(32)).apply()

    override var deviceIcon: String
        get() = values.getString(KEY_DEVICE_ICON, null) ?: defaultDeviceIcon()
        set(value) = values.edit().putString(KEY_DEVICE_ICON, value).apply()

    var backendUrl: String
        get() {
            val saved = values.getString(KEY_BACKEND_URL, null)?.trim().orEmpty()
            val raw = saved.ifBlank { BuildConfig.BACKEND_BASE_URL.trim() }
            return normalizeBackendUrl(raw)
        }
        set(value) {
            values.edit().putString(KEY_BACKEND_URL, normalizeBackendUrl(value)).apply()
        }

    var serverAccessKey: String
        get() {
            val stored = values.getString(KEY_SERVER_ACCESS_KEY, "").orEmpty()
            if (stored.isBlank()) return ""
            val plain = sanitizeHeaderValue(SecureSecretStore.decrypt(stored).orEmpty())
            if (plain.isNotEmpty() && !SecureSecretStore.isEncryptedValue(stored) && SecureSecretStore.ensureProbed()) {
                val enc = SecureSecretStore.encrypt(plain)
                if (SecureSecretStore.isEncryptedValue(enc)) {
                    values.edit().putString(KEY_SERVER_ACCESS_KEY, enc).apply()
                }
            }
            return plain
        }
        set(value) {
            val trimmed = sanitizeHeaderValue(value)
            val encoded = if (trimmed.isEmpty()) "" else SecureSecretStore.encrypt(trimmed)
            values.edit().putString(KEY_SERVER_ACCESS_KEY, encoded).apply()
        }

    var screenShieldEnabled: Boolean
        get() = values.getBoolean(KEY_SCREEN_SHIELD, false)
        set(value) = values.edit().putBoolean(KEY_SCREEN_SHIELD, value).apply()

    var aggressiveWakeEnabled: Boolean
        get() = values.getBoolean(KEY_AGGRESSIVE_WAKE, defaultAggressiveWake())
        set(value) = values.edit().putBoolean(KEY_AGGRESSIVE_WAKE, value).apply()

    /** Plays a brief alarm-stream chime + strong vibration on threshold alerts even in Silent Mode. */
    var alarmOverrideEnabled: Boolean
        get() = values.getBoolean(KEY_ALARM_OVERRIDE, true)
        set(value) = values.edit().putBoolean(KEY_ALARM_OVERRIDE, value).apply()

    /** Shows a full-screen Liquid Glass wake card when a critical alert arrives while the screen is dark. */
    var lockscreenAlertEnabled: Boolean
        get() = values.getBoolean(KEY_LOCKSCREEN_ALERT, true)
        set(value) = values.edit().putBoolean(KEY_LOCKSCREEN_ALERT, value).apply()

    /** Enables HMAC-SHA256 authenticated same-Wi-Fi instant UDP alerts alongside Cloudflare Worker sync. */
    var lanRelayEnabled: Boolean
        get() = values.getBoolean(KEY_LAN_RELAY_ENABLED, true)
        set(value) = values.edit().putBoolean(KEY_LAN_RELAY_ENABLED, value).apply()

    /** Alerts paired devices when battery temperature exceeds [overheatThresholdC] while charging. */
    var overheatAlertEnabled: Boolean
        get() = values.getBoolean(KEY_OVERHEAT_ENABLED, true)
        set(value) = values.edit().putBoolean(KEY_OVERHEAT_ENABLED, value).apply()

    var overheatThresholdC: Int
        get() = values.getInt(KEY_OVERHEAT_THRESHOLD_C, 42).coerceIn(38, 50)
        set(value) = values.edit().putInt(KEY_OVERHEAT_THRESHOLD_C, value.coerceIn(38, 50)).apply()

    /** Suppresses the loud alarm-stream chime during overnight sleep hours (visual banners still appear). */
    var quietHoursEnabled: Boolean
        get() = values.getBoolean(KEY_QUIET_HOURS_ENABLED, false)
        set(value) = values.edit().putBoolean(KEY_QUIET_HOURS_ENABLED, value).apply()

    var quietStartHour: Int
        get() = values.getInt(KEY_QUIET_START_HOUR, 23).coerceIn(0, 23)
        set(value) = values.edit().putInt(KEY_QUIET_START_HOUR, value.coerceIn(0, 23)).apply()

    var quietEndHour: Int
        get() = values.getInt(KEY_QUIET_END_HOUR, 7).coerceIn(0, 23)
        set(value) = values.edit().putInt(KEY_QUIET_END_HOUR, value.coerceIn(0, 23)).apply()

    var lastReminderSentWallMs: Long
        get() = synchronized(revisionLock) { values.getLong(KEY_LAST_REMINDER_WALL_MS, 0L) }
        set(value) = synchronized(revisionLock) { values.edit().putLong(KEY_LAST_REMINDER_WALL_MS, value).apply() }

    var lastCloudReminderSentWallMs: Long
        get() = synchronized(revisionLock) { values.getLong(KEY_LAST_CLOUD_REMINDER_WALL_MS, 0L) }
        set(value) = synchronized(revisionLock) { values.edit().putLong(KEY_LAST_CLOUD_REMINDER_WALL_MS, value).apply() }

    val lastReportedLevel: Int?
        get() = synchronized(revisionLock) { values.getInt(KEY_LAST_REPORTED_LEVEL, -1).takeIf { it in 0..100 } }

    val lastReportedCharging: Boolean?
        get() = synchronized(revisionLock) {
            when (values.getInt(KEY_LAST_REPORTED_CHARGING, -1)) {
                1 -> true
                0 -> false
                else -> null
            }
        }

    val lastReportAtMs: Long
        get() = synchronized(revisionLock) { values.getLong(KEY_LAST_REPORT_AT_MS, 0L) }

    fun recordReportedState(level: Int, charging: Boolean, atMs: Long = System.currentTimeMillis()) = synchronized(revisionLock) {
        values.edit()
            .putInt(KEY_LAST_REPORTED_LEVEL, level.coerceIn(0, 100))
            .putInt(KEY_LAST_REPORTED_CHARGING, if (charging) 1 else 0)
            .putLong(KEY_LAST_REPORT_AT_MS, atMs)
            .apply()
    }

    val isBackendConfigured: Boolean
        get() = isValidBackendUrl(backendUrl)

    override var threshold: Int
        get() = values.getInt(KEY_THRESHOLD, 95).coerceIn(50, 100)
        set(value) = values.edit().putInt(KEY_THRESHOLD, value.coerceIn(50, 100)).apply()

    override var reminderIntervalMinutes: Int
        get() = values.getInt(KEY_REMINDER_INTERVAL_MIN, 2).coerceIn(1, 15)
        set(value) = values.edit().putInt(KEY_REMINDER_INTERVAL_MIN, value.coerceIn(1, 15)).apply()

    var themeMode: String
        get() = values.getString(KEY_THEME_MODE, THEME_SYSTEM) ?: THEME_SYSTEM
        set(value) = values.edit().putString(KEY_THEME_MODE, value).apply()

    override var monitorEnabled: Boolean
        get() = values.getBoolean(KEY_MONITOR_ENABLED, true)
        set(value) = values.edit().putBoolean(KEY_MONITOR_ENABLED, value).apply()

    override var roomCode: String?
        get() = values.getString(KEY_ROOM_CODE, null)
        private set(value) = values.edit().putString(KEY_ROOM_CODE, value).apply()

    override var authToken: String?
        get() {
            val stored = values.getString(KEY_AUTH_TOKEN, null) ?: return null
            val plain = SecureSecretStore.decrypt(stored)?.let(::sanitizeHeaderValue)?.takeIf { it.isNotBlank() }
                ?: return null
            if (!SecureSecretStore.isEncryptedValue(stored) && SecureSecretStore.ensureProbed()) {
                val enc = SecureSecretStore.encrypt(plain)
                if (SecureSecretStore.isEncryptedValue(enc)) {
                    values.edit().putString(KEY_AUTH_TOKEN, enc).apply()
                }
            }
            return plain
        }
        private set(value) {
            val encoded = value?.let(::sanitizeHeaderValue)?.takeIf { it.isNotBlank() }?.let { SecureSecretStore.encrypt(it) }
            values.edit().putString(KEY_AUTH_TOKEN, encoded).apply()
        }

    var lanKey: String?
        get() {
            val stored = values.getString(KEY_LAN_KEY, null) ?: return null
            val plain = SecureSecretStore.decrypt(stored)?.let(::sanitizeHeaderValue)?.takeIf { it.length >= 32 }
                ?: return null
            if (!SecureSecretStore.isEncryptedValue(stored) && SecureSecretStore.ensureProbed()) {
                val enc = SecureSecretStore.encrypt(plain)
                if (SecureSecretStore.isEncryptedValue(enc)) {
                    values.edit().putString(KEY_LAN_KEY, enc).apply()
                }
            }
            return plain
        }
        set(value) {
            val cleaned = value?.let(::sanitizeHeaderValue)?.takeIf { it.length >= 32 }
            val encoded = cleaned?.let { SecureSecretStore.encrypt(it) }
            values.edit().putString(KEY_LAN_KEY, encoded).apply()
        }

    override var chargeSessionId: String?
        get() = synchronized(revisionLock) { values.getString(KEY_CHARGE_SESSION, null) }
        set(value) = synchronized(revisionLock) { values.edit().putString(KEY_CHARGE_SESSION, value).apply() }

    var lastOverheatWallMs: Long
        get() = values.getLong(KEY_LAST_OVERHEAT_WALL_MS, 0L)
        set(value) = values.edit().putLong(KEY_LAST_OVERHEAT_WALL_MS, value).apply()

    var lastKnownSelfPushReady: Boolean
        get() = values.getBoolean(KEY_SELF_PUSH_READY, false)
        set(value) = values.edit().putBoolean(KEY_SELF_PUSH_READY, value).apply()

    var lastKnownPeerPushReady: Boolean
        get() = values.getBoolean(KEY_PEER_PUSH_READY, false)
        set(value) = values.edit().putBoolean(KEY_PEER_PUSH_READY, value).apply()

    override var pendingStoppedSessions: Set<String>
        get() = synchronized(revisionLock) { readOrderedStoppedSessions().toSet() }
        set(value) = synchronized(revisionLock) { writeOrderedStoppedSessions(value.toList().takeLast(8)) }

    override fun nextStatusRevision(): Long = synchronized(revisionLock) {
        val revision = maxOf(System.currentTimeMillis(), values.getLong(KEY_STATUS_REVISION, 0L) + 1L)
        values.edit().putLong(KEY_STATUS_REVISION, revision).apply()
        revision
    }

    override fun acknowledgeStops(sessions: Set<String>) = synchronized(revisionLock) {
        if (sessions.isEmpty()) return@synchronized
        val remaining = readOrderedStoppedSessions().filterNot { it in sessions }
        writeOrderedStoppedSessions(remaining)
    }

    fun endChargingSession() = synchronized(revisionLock) {
        values.getString(KEY_CHARGE_SESSION, null)?.let { id ->
            val current = readOrderedStoppedSessions().filterNot { it == id } + id
            writeOrderedStoppedSessions(current.takeLast(8))
        }
        values.edit()
            .remove(KEY_CHARGE_SESSION)
            .putLong(KEY_LAST_REMINDER_WALL_MS, 0L)
            .putLong(KEY_LAST_CLOUD_REMINDER_WALL_MS, 0L)
            .putLong(KEY_LAST_OVERHEAT_WALL_MS, 0L)
            .apply()
    }

    private fun readOrderedStoppedSessions(): List<String> {
        val orderedJson = values.getString(KEY_PENDING_STOPPED_LIST, null)
        if (!orderedJson.isNullOrBlank()) {
            return runCatching {
                val array = JSONArray(orderedJson)
                (0 until array.length()).mapNotNull { array.optString(it).takeIf { s -> s.isNotBlank() } }
            }.getOrElse { emptyList() }
        }
        // Migrate legacy StringSet if present
        return runCatching {
            values.getStringSet(KEY_PENDING_STOPPED_LEGACY, emptySet()).orEmpty().toList()
        }.getOrElse { emptyList() }
    }

    private fun writeOrderedStoppedSessions(list: List<String>) {
        val json = JSONArray(list.takeLast(8)).toString()
        values.edit()
            .putString(KEY_PENDING_STOPPED_LIST, json)
            .remove(KEY_PENDING_STOPPED_LEGACY)
            .apply()
    }

    // Check raw stored credential presence without triggering AndroidKeyStore Binder IPC on the
    // Main thread, so a transient TEE/Keystore glitch in Doze can never cancel Watchdog/WorkManager.
    val isPaired: Boolean
        get() = !values.getString(KEY_ROOM_CODE, null).isNullOrBlank() &&
            !values.getString(KEY_AUTH_TOKEN, null).isNullOrBlank()

    var pairingExpiresAt: Long
        get() = values.getLong(KEY_PAIRING_EXPIRES_AT, 0L)
        set(value) = values.edit().putLong(KEY_PAIRING_EXPIRES_AT, value).apply()

    fun savePairing(result: PairingResult) {
        val editor = values.edit()
            .putString(KEY_ROOM_CODE, result.roomCode)
            .putString(KEY_AUTH_TOKEN, SecureSecretStore.encrypt(result.authToken))
            .putLong(KEY_PAIRING_EXPIRES_AT, result.expiresAt)
            .putBoolean(KEY_SELF_PUSH_READY, false)
            .putBoolean(KEY_PEER_PUSH_READY, false)
            .putLong(KEY_LAST_REMINDER_WALL_MS, 0L)
            .putLong(KEY_LAST_CLOUD_REMINDER_WALL_MS, 0L)
            .remove(KEY_LAST_REPORTED_LEVEL)
            .remove(KEY_LAST_REPORTED_CHARGING)
            .remove(KEY_LAST_REPORT_AT_MS)
        val cleanedLan = result.lanKey?.let(::sanitizeHeaderValue)?.takeIf { it.length >= 32 }
        if (cleanedLan != null) {
            editor.putString(KEY_LAN_KEY, SecureSecretStore.encrypt(cleanedLan))
        } else {
            editor.remove(KEY_LAN_KEY)
        }
        editor.apply()
    }

    fun leaveRoom() = synchronized(revisionLock) {
        SecureSecretStore.clearMemoryCache()
        values.edit()
            .remove(KEY_ROOM_CODE)
            .remove(KEY_AUTH_TOKEN)
            .remove(KEY_LAN_KEY)
            .remove(KEY_PAIRING_EXPIRES_AT)
            .remove(KEY_CHARGE_SESSION)
            .remove(KEY_PENDING_STOPPED_LEGACY)
            .remove(KEY_PENDING_STOPPED_LIST)
            .remove(KEY_LAST_REPORTED_LEVEL)
            .remove(KEY_LAST_REPORTED_CHARGING)
            .remove(KEY_LAST_REPORT_AT_MS)
            .putBoolean(KEY_SELF_PUSH_READY, false)
            .putBoolean(KEY_PEER_PUSH_READY, false)
            .putLong(KEY_LAST_REMINDER_WALL_MS, 0L)
            .putLong(KEY_LAST_CLOUD_REMINDER_WALL_MS, 0L)
            .putLong(KEY_LAST_OVERHEAT_WALL_MS, 0L)
            .apply()
    }

    fun prepareForVersion(versionCode: Int): Int {
        val previous = values.getInt(KEY_LAST_VERSION, 0)
        if (previous >= versionCode) return previous
        endChargingSession()
        values.edit()
            .putInt(KEY_LAST_VERSION, versionCode)
            .remove(KEY_CHARGE_SESSION)
            .apply()
        return previous
    }

    private fun defaultDeviceName(): String {
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        val raw = if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
        return raw.trim().take(32)
    }

    private fun defaultDeviceIcon(): String {
        val smallestWidthDp = appContext.resources.configuration.smallestScreenWidthDp
        return if (smallestWidthDp >= 600) "tablet" else "phone"
    }

    private fun defaultAggressiveWake(): Boolean {
        val maker = Build.MANUFACTURER.orEmpty().lowercase()
        return maker.contains("honor") ||
            maker.contains("huawei") ||
            maker.contains("xiaomi") ||
            maker.contains("redmi") ||
            maker.contains("oppo") ||
            maker.contains("vivo") ||
            maker.contains("realme") ||
            maker.contains("oneplus")
    }

    companion object {
        private val revisionLock = Any()
        private const val FILE_NAME = "chargelink"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_DEVICE_ICON = "device_icon"
        private const val KEY_BACKEND_URL = "backend_url"
        private const val KEY_SERVER_ACCESS_KEY = "server_access_key"
        private const val KEY_SCREEN_SHIELD = "screen_shield_enabled"
        private const val KEY_AGGRESSIVE_WAKE = "aggressive_wake_enabled"
        private const val KEY_ALARM_OVERRIDE = "alarm_override_enabled"
        private const val KEY_LOCKSCREEN_ALERT = "lockscreen_alert_enabled"
        private const val KEY_LAN_RELAY_ENABLED = "lan_relay_enabled"
        private const val KEY_OVERHEAT_ENABLED = "overheat_alert_enabled"
        private const val KEY_OVERHEAT_THRESHOLD_C = "overheat_threshold_c"
        private const val KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled"
        private const val KEY_QUIET_START_HOUR = "quiet_start_hour"
        private const val KEY_QUIET_END_HOUR = "quiet_end_hour"
        private const val KEY_LAST_REMINDER_WALL_MS = "last_reminder_sent_wall_ms"
        private const val KEY_LAST_CLOUD_REMINDER_WALL_MS = "last_cloud_reminder_sent_wall_ms"
        private const val KEY_LAST_OVERHEAT_WALL_MS = "last_overheat_sent_wall_ms"
        private const val KEY_LAST_REPORTED_LEVEL = "last_reported_level"
        private const val KEY_LAST_REPORTED_CHARGING = "last_reported_charging"
        private const val KEY_LAST_REPORT_AT_MS = "last_report_at_ms"
        private const val KEY_SELF_PUSH_READY = "self_push_ready"
        private const val KEY_PEER_PUSH_READY = "peer_push_ready"
        private const val KEY_THRESHOLD = "threshold"
        private const val KEY_REMINDER_INTERVAL_MIN = "reminder_interval_min"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_MONITOR_ENABLED = "monitor_enabled"
        private const val KEY_ROOM_CODE = "room_code"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_LAN_KEY = "lan_key"
        private const val KEY_PAIRING_EXPIRES_AT = "pairing_expires_at"
        private const val KEY_CHARGE_SESSION = "charge_session"
        private const val KEY_PENDING_STOPPED_LEGACY = "pending_stopped_sessions"
        private const val KEY_PENDING_STOPPED_LIST = "pending_stopped_sessions_ordered"
        private const val KEY_STATUS_REVISION = "status_revision"
        private const val KEY_LAST_VERSION = "last_version"

        const val THEME_SYSTEM = "system"
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"

        fun normalizeBackendUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return ""
            return if (trimmed.startsWith("https://", ignoreCase = true)) {
                "https://" + trimmed.substring(8)
            } else {
                trimmed
            }
        }

        fun isValidBackendUrl(url: String): Boolean {
            val normalized = normalizeBackendUrl(url)
            if (normalized.isBlank() || normalized.any { it.isWhitespace() || it.code < 32 }) return false
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return false
            val rawPath = uri.rawPath.orEmpty()
            if (rawPath.contains("..") || rawPath.contains('\\')) return false
            val host = uri.host?.lowercase(java.util.Locale.US) ?: return false
            if (host.isBlank() || host.startsWith('.') || host.endsWith('.') || host.contains("..")) return false
            // Reject bracketed/colon IPv6 literals (blocks [::ffff:127.0.0.1], fe80::/10, etc.)
            if (host.startsWith('[') || host.endsWith(']') || host.contains(':')) return false
            if (!host.contains('.')) return false
            if (isPrivateOrLoopbackHost(host)) return false
            if (uri.port != -1 && uri.port !in 1..65535) return false
            return true
        }

        private fun isPrivateOrLoopbackHost(host: String): Boolean {
            val bare = host.removePrefix("[").removeSuffix("]")
            if (bare == "localhost" || bare.endsWith(".localhost") || bare.endsWith(".local") || bare.endsWith(".internal")) {
                return true
            }
            val labels = bare.split('.')
            // Reject non-standard octal (0177.0.0.1), hex (0x7f.0.0.1), or shorthand numeric IPv4 (127.1)
            val allNumericLike = labels.all { label ->
                label.isNotEmpty() && (
                    label.all { it.isDigit() } ||
                        (label.startsWith("0x") && label.length > 2 && label.substring(2).all { it in "0123456789abcdef" })
                    )
            }
            if (allNumericLike) {
                if (labels.size != 4) return true
                if (labels.any { it.startsWith("0x") || (it.length > 1 && it.startsWith('0')) }) return true
                val octets = labels.map { it.toIntOrNull() }
                if (octets.any { it == null || it !in 0..255 }) return true
                val a = octets[0]!!
                val b = octets[1]!!
                if (a == 0 || a == 10 || a == 127 || a >= 224) return true
                if (a == 169 && b == 254) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
                if (a == 100 && b in 64..127) return true
            }
            return false
        }

        fun sanitizeHeaderValue(raw: String): String =
            raw.trim().filter { ch -> ch.code in 0x20..0x7E }
    }
}
