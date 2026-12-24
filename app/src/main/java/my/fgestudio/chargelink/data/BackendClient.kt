package my.fgestudio.chargelink.data

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

class BackendClient(
    baseUrl: String,
    private val accessKey: String = "",
    private val requestTimeoutMs: Int = 8_000,
) {
    private val normalizedBaseUrl: String = AppPreferences.normalizeBackendUrl(baseUrl)

    val isConfigured: Boolean
        get() = AppPreferences.isValidBackendUrl(normalizedBaseUrl)

    suspend fun checkHealth(): ApiResult<HealthStatus> = executeRequest(
        method = "GET",
        path = "/health",
    ) { json ->
        HealthStatus(
            ok = json.optBoolean("ok", false),
            service = json.optString("service", ""),
            protocolVersion = json.optInt("protocolVersion", 1),
            firebaseConfigured = json.optBoolean("firebaseConfigured", true),
            accessKeyRequired = json.optBoolean("accessKeyRequired", false),
        )
    }

    suspend fun createRoom(
        deviceId: String,
        deviceName: String,
        deviceIcon: String = "phone",
    ): ApiResult<PairingResult> = executeRequest(
        method = "POST",
        path = "/v1/rooms",
        body = JSONObject()
            .put("deviceId", deviceId)
            .put("deviceName", deviceName)
            .put("deviceIcon", deviceIcon)
            .put("platform", "android"),
        includeAccessKey = true,
    ) { json ->
        PairingResult(
            roomCode = json.getString("roomCode"),
            authToken = json.getString("authToken"),
            maxDevices = json.optInt("maxDevices", 5),
            expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + 10 * 60_000L),
        )
    }

    suspend fun joinRoom(
        roomCode: String,
        deviceId: String,
        deviceName: String,
        deviceIcon: String = "phone",
    ): ApiResult<PairingResult> = executeRequest(
        method = "POST",
        path = "/v1/rooms/join",
        body = JSONObject()
            .put("roomCode", roomCode.uppercase().trim())
            .put("deviceId", deviceId)
            .put("deviceName", deviceName)
            .put("deviceIcon", deviceIcon)
            .put("platform", "android"),
        includeAccessKey = true,
    ) { json ->
        PairingResult(
            roomCode = json.getString("roomCode"),
            authToken = json.getString("authToken"),
            maxDevices = json.optInt("maxDevices", 5),
        )
    }

    suspend fun createInvite(preferences: AppPreferences): ApiResult<InviteCodeResult> = executeRequest(
        method = "POST",
        path = "/v1/rooms/invite",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId),
        token = preferences.authToken,
    ) { json ->
        InviteCodeResult(
            inviteCode = json.getString("inviteCode"),
            roomCode = json.getString("roomCode"),
            expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + 10 * 60_000L),
            maxDevices = json.optInt("maxDevices", 5),
        )
    }

    suspend fun updateDevice(
        preferences: AppPreferences,
        fcmToken: String? = null,
        battery: BatterySnapshot? = null,
        stoppedSessions: Set<String>? = null,
    ): ApiResult<Unit> {
        val stopsToAck = if (battery != null) {
            stoppedSessions ?: preferences.pendingStoppedSessions
        } else {
            emptySet()
        }
        val body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("deviceName", preferences.deviceName)
            .put("deviceIcon", preferences.deviceIcon)
            .put("platform", "android")
            .put("threshold", preferences.threshold)
            .put("protocolVersion", 3)
            .put("monitorEnabled", preferences.monitorEnabled)
            .put("observedAt", preferences.nextStatusRevision())
        fcmToken?.let { body.put("fcmToken", it) }
        battery?.let {
            body.put("batteryLevel", it.level)
            body.put("charging", it.charging && preferences.monitorEnabled)
            body.put("sessionId", preferences.chargeSessionId ?: JSONObject.NULL)
            body.put("stoppedSessionIds", JSONArray(stopsToAck.toList()))
        }
        val result = executeRequest(
            method = "POST",
            path = "/v1/devices/update",
            body = body,
            token = preferences.authToken,
        ) { Unit }
        if (result is ApiResult.Success && stopsToAck.isNotEmpty()) {
            preferences.acknowledgeStops(stopsToAck)
        }
        return result
    }

    suspend fun registerPushToken(
        preferences: AppPreferences,
        fcmToken: String,
    ): ApiResult<Unit> = executeRequest(
        method = "POST",
        path = "/v1/devices/push-token",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("fcmToken", fcmToken)
            .put("platform", "android"),
        token = preferences.authToken,
    ) { Unit }

    suspend fun sendThresholdAlert(
        preferences: AppPreferences,
        battery: BatterySnapshot,
        eventId: String,
    ): ApiResult<AlertResult> = executeRequest(
        method = "POST",
        path = "/v1/alerts",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("deviceName", preferences.deviceName)
            .put("batteryLevel", battery.level)
            .put("threshold", preferences.threshold)
            .put("eventId", eventId)
            .put("charging", battery.charging)
            .put("sessionId", preferences.chargeSessionId ?: JSONObject.NULL)
            .put("observedAt", preferences.nextStatusRevision())
            .put("protocolVersion", 3)
            .put("testAlert", eventId.startsWith("test-")),
        token = preferences.authToken,
    ) { json ->
        AlertResult(
            sent = json.optInt("sent", 0),
            queuedForPoll = json.optInt("queuedForPoll", 0),
            duplicate = json.optBoolean("duplicate", false),
            reason = json.optString("reason").takeIf { it.isNotBlank() },
        )
    }

    suspend fun requestStatusRefresh(
        preferences: AppPreferences,
        requestId: String,
    ): ApiResult<StatusRefreshResult> = executeRequest(
        method = "POST",
        path = "/v1/status-requests",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("requestId", requestId),
        token = preferences.authToken,
    ) { json ->
        StatusRefreshResult(requested = json.optInt("requested", 0))
    }

    suspend fun roomStatus(preferences: AppPreferences): ApiResult<RoomStatus> {
        val room = preferences.roomCode ?: return ApiResult.Error("Device is not paired", code = "NOT_PAIRED")
        val token = preferences.authToken ?: return ApiResult.Error("Device is not paired", code = "NOT_PAIRED")
        return executeRequest(
            method = "GET",
            path = "/v1/rooms/${Uri.encode(room)}",
            token = token,
        ) { json ->
            val devicesJson = json.optJSONArray("devices") ?: JSONArray()
            val devices = buildList {
                for (index in 0 until devicesJson.length()) {
                    val item = devicesJson.getJSONObject(index)
                    add(
                        RemoteDevice(
                            id = item.getString("id"),
                            name = item.optString("name", "Device"),
                            icon = item.optString("icon", "phone"),
                            platform = item.optString("platform", "android"),
                            threshold = item.optInt("threshold", 95).coerceIn(50, 100),
                            batteryLevel = item.optInt("batteryLevel", 0),
                            charging = item.optBoolean("charging", false),
                            lastSeen = item.optLong("lastSeen", 0L),
                            pushReady = item.optBoolean("pushReady", false),
                            observedAt = item.optLong("observedAt", item.optLong("lastSeen", 0L)),
                            sessionId = item.optString("sessionId").takeIf { it.isNotBlank() && it != "null" },
                        ),
                    )
                }
            }
            val alertsJson = json.optJSONArray("activeAlerts") ?: JSONArray()
            val activeAlerts = buildList {
                for (index in 0 until alertsJson.length()) {
                    val item = alertsJson.optJSONObject(index) ?: continue
                    val eventId = item.optString("eventId", "").trim()
                    val sourceId = item.optString("sourceDeviceId", "").trim()
                    if (eventId.isEmpty() || sourceId.isEmpty()) continue
                    add(
                        DirectAlert(
                            eventId = eventId,
                            sourceDeviceId = sourceId,
                            sourceDeviceName = item.optString("sourceDeviceName", "Device"),
                            batteryLevel = item.optInt("batteryLevel", 0).coerceIn(0, 100),
                            threshold = item.optInt("threshold", 95).coerceIn(50, 100),
                            sessionId = item.optString("sessionId").takeIf { it.isNotBlank() && it != "null" },
                            observedAt = item.optLong("observedAt", 0L),
                            testAlert = item.optBoolean("testAlert", false),
                            createdAt = item.optLong("createdAt", System.currentTimeMillis()),
                        ),
                    )
                }
            }
            RoomStatus(
                devices = devices,
                activeAlerts = activeAlerts,
                maxDevices = json.optInt("maxDevices", 5),
                protocolVersion = json.optInt("protocolVersion", 1),
                pairingExpiresAt = json.optLong("pairingExpiresAt", 0L),
                pairLocked = json.optBoolean("pairLocked", false),
                serverNow = json.optLong("serverNow", System.currentTimeMillis()),
            )
        }
    }

    suspend fun leaveRoom(preferences: AppPreferences): ApiResult<Unit> = executeRequest(
        method = "POST",
        path = "/v1/devices/leave",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId),
        token = preferences.authToken,
    ) { Unit }

    suspend fun removeDevice(preferences: AppPreferences, targetDeviceId: String): ApiResult<Unit> = executeRequest(
        method = "POST",
        path = "/v1/devices/remove",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("targetDeviceId", targetDeviceId),
        token = preferences.authToken,
    ) { Unit }

    private suspend fun <T> executeRequest(
        method: String,
        path: String,
        body: JSONObject? = null,
        token: String? = null,
        includeAccessKey: Boolean = false,
        transform: (JSONObject) -> T,
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext ApiResult.Error("Server URL is not configured", code = "NOT_CONFIGURED")
        var connection: HttpURLConnection? = null
        try {
            suspendCancellableCoroutine<ApiResult<T>> { cont ->
                val result: ApiResult<T> = runCatching {
                    val conn = (URL("$normalizedBaseUrl$path").openConnection() as HttpURLConnection).apply {
                        requestMethod = method
                        instanceFollowRedirects = false
                        connectTimeout = requestTimeoutMs
                        readTimeout = requestTimeoutMs
                        token?.let { setRequestProperty("Authorization", "Bearer $it") }
                        if (includeAccessKey && accessKey.isNotBlank()) {
                            setRequestProperty("X-Access-Key", accessKey)
                        }
                        if (body != null) {
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        }
                    }
                    connection = conn
                    cont.invokeOnCancellation { runCatching { conn.disconnect() } }
                    if (body != null) {
                        conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
                    }
                    readResponse(conn, transform)
                }.getOrElse { err ->
                    if (err is CancellationException) throw err
                    ApiResult.Error(err.userMessage(), code = "NETWORK_ERROR")
                }
                if (cont.isActive) cont.resume(result)
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun <T> readResponse(
        connection: HttpURLConnection,
        transform: (JSONObject) -> T,
    ): ApiResult<T> {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = if (text.isBlank()) {
            JSONObject()
        } else {
            runCatching { JSONObject(text) }.getOrElse { JSONObject() }
        }
        return if (code in 200..299) {
            ApiResult.Success(transform(json))
        } else {
            ApiResult.Error(
                message = json.optString("error").ifBlank { "Request failed (HTTP $code)" },
                code = json.optString("code").takeIf { it.isNotBlank() },
                httpStatus = code,
            )
        }
    }

    private fun Throwable.userMessage(): String = when (this) {
        is java.net.SocketTimeoutException -> "Connection timed out"
        is java.net.UnknownHostException -> "Cannot reach server"
        else -> message ?: "Unexpected network error"
    }

    companion object {
        fun from(preferences: AppPreferences, requestTimeoutMs: Int = 8_000): BackendClient = BackendClient(
            baseUrl = preferences.backendUrl,
            accessKey = preferences.serverAccessKey,
            requestTimeoutMs = requestTimeoutMs,
        )
    }
}
