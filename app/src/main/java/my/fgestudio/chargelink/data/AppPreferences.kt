package my.fgestudio.chargelink.data

import android.content.Context
import android.os.Build
import java.util.UUID

class AppPreferences(context: Context) {
    private val values = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    val deviceId: String
        get() = values.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
            values.edit().putString(KEY_DEVICE_ID, it).apply()
        }

    var deviceName: String
        get() = values.getString(KEY_DEVICE_NAME, null) ?: defaultDeviceName()
        set(value) = values.edit().putString(KEY_DEVICE_NAME, value.trim()).apply()

    var threshold: Int
        get() = values.getInt(KEY_THRESHOLD, 95).coerceIn(50, 100)
        set(value) = values.edit().putInt(KEY_THRESHOLD, value.coerceIn(50, 100)).apply()

    var monitorEnabled: Boolean
        get() = values.getBoolean(KEY_MONITOR_ENABLED, true)
        set(value) = values.edit().putBoolean(KEY_MONITOR_ENABLED, value).apply()

    var monitorHeartbeatAt: Long
        get() = values.getLong(KEY_MONITOR_HEARTBEAT, 0L)
        set(value) = values.edit().putLong(KEY_MONITOR_HEARTBEAT, value).apply()

    var roomCode: String?
        get() = values.getString(KEY_ROOM_CODE, null)
        private set(value) = values.edit().putString(KEY_ROOM_CODE, value).apply()

    var authToken: String?
        get() = values.getString(KEY_AUTH_TOKEN, null)
        private set(value) = values.edit().putString(KEY_AUTH_TOKEN, value).apply()

    var chargeSessionId: String?
        get() = values.getString(KEY_CHARGE_SESSION, null)
        set(value) = values.edit().putString(KEY_CHARGE_SESSION, value).apply()

    var alertSentForSession: Boolean
        get() = values.getBoolean(KEY_ALERT_SENT, false)
        set(value) = values.edit().putBoolean(KEY_ALERT_SENT, value).apply()

    var pendingStoppedSessions: Set<String>
        get() = values.getStringSet("pending_stopped_sessions", emptySet())!!.toSet()
        set(value) = values.edit().putStringSet("pending_stopped_sessions", value.toSet()).apply()

    fun nextStatusRevision(): Long = synchronized(revisionLock) {
        val revision = maxOf(System.currentTimeMillis(), values.getLong("status_revision", 0L) + 1L)
        values.edit().putLong("status_revision", revision).apply()
        revision
    }

    fun acknowledgeStops(sessions: Set<String>) = synchronized(revisionLock) {
        pendingStoppedSessions = pendingStoppedSessions - sessions
    }

    fun endChargingSession() = synchronized(revisionLock) {
        chargeSessionId?.let { pendingStoppedSessions = (pendingStoppedSessions + it).takeLastSessions() }
        chargeSessionId = null
        alertSentForSession = false
    }

    private fun Set<String>.takeLastSessions(): Set<String> = toList().takeLast(8).toSet()

    val isPaired: Boolean
        get() = !roomCode.isNullOrBlank() && !authToken.isNullOrBlank()

    fun savePairing(result: PairingResult) {
        values.edit()
            .putString(KEY_ROOM_CODE, result.roomCode)
            .putString(KEY_AUTH_TOKEN, result.authToken)
            .apply()
    }

    fun leaveRoom() {
        values.edit()
            .remove(KEY_ROOM_CODE)
            .remove(KEY_AUTH_TOKEN)
            .remove(KEY_CHARGE_SESSION)
            .remove("pending_stopped_sessions")
            .putBoolean(KEY_ALERT_SENT, false)
            .apply()
    }

    fun prepareForVersion(versionCode: Int) {
        if (values.getInt(KEY_LAST_VERSION, 0) >= versionCode) return
        endChargingSession()
        values.edit()
            .putInt(KEY_LAST_VERSION, versionCode)
            .remove(KEY_CHARGE_SESSION)
            .putLong(KEY_MONITOR_HEARTBEAT, 0L)
            .putBoolean(KEY_ALERT_SENT, false)
            .apply()
    }

    private fun defaultDeviceName(): String {
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        return "$maker ${Build.MODEL}".trim()
    }

    companion object {
        private val revisionLock = Any()
        private const val FILE_NAME = "chargelink"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_THRESHOLD = "threshold"
        private const val KEY_MONITOR_ENABLED = "monitor_enabled"
        private const val KEY_MONITOR_HEARTBEAT = "monitor_heartbeat"
        private const val KEY_ROOM_CODE = "room_code"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_CHARGE_SESSION = "charge_session"
        private const val KEY_ALERT_SENT = "alert_sent"
        private const val KEY_LAST_VERSION = "last_version"
    }
}

