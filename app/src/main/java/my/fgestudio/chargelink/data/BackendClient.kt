package my.fgestudio.chargelink.data

import my.fgestudio.chargelink.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class BackendClient(
    private val baseUrl: String = BuildConfig.BACKEND_BASE_URL.trimEnd('/'),
    private val requestTimeoutMs: Int = 8_000,
) {
    val isConfigured: Boolean
        get() = baseUrl.startsWith("https://")

    suspend fun createRoom(deviceId: String, deviceName: String): ApiResult<PairingResult> = post(
        path = "/v1/rooms",
        body = JSONObject()
            .put("deviceId", deviceId)
            .put("deviceName", deviceName),
    ) { json ->
        PairingResult(json.getString("roomCode"), json.getString("authToken"))
    }

    suspend fun joinRoom(
        roomCode: String,
        deviceId: String,
        deviceName: String,
    ): ApiResult<PairingResult> = post(
        path = "/v1/rooms/join",
        body = JSONObject()
            .put("roomCode", roomCode.uppercase().trim())
            .put("deviceId", deviceId)
            .put("deviceName", deviceName),
    ) { json ->
        PairingResult(json.getString("roomCode"), json.getString("authToken"))
    }

    suspend fun updateDevice(
        preferences: AppPreferences,
        fcmToken: String? = null,
        battery: BatterySnapshot? = null,
    ): ApiResult<Unit> {
        val body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("deviceName", preferences.deviceName)
            .put("threshold", preferences.threshold)
            .put("protocolVersion", 2)
            .put("monitorEnabled", preferences.monitorEnabled)
            .put("observedAt", preferences.nextStatusRevision())
        fcmToken?.let { body.put("fcmToken", it) }
        battery?.let {
            body.put("batteryLevel", it.level)
            body.put("charging", it.charging)
            body.put("sessionId", preferences.chargeSessionId ?: JSONObject.NULL)
            body.put("stoppedSessionIds", JSONArray(preferences.pendingStoppedSessions.toList()))
        }
        return post("/v1/devices/update", body, preferences.authToken) { Unit }
    }

    suspend fun registerPushToken(
        preferences: AppPreferences,
        fcmToken: String,
    ): ApiResult<Unit> = post(
        path = "/v1/devices/push-token",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("fcmToken", fcmToken),
        token = preferences.authToken,
    ) { Unit }

    suspend fun sendThresholdAlert(
        preferences: AppPreferences,
        battery: BatterySnapshot,
        sessionId: String,
    ): ApiResult<AlertResult> = post(
        path = "/v1/alerts",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("deviceName", preferences.deviceName)
            .put("batteryLevel", battery.level)
            .put("threshold", preferences.threshold)
            .put("eventId", sessionId)
            .put("charging", battery.charging)
            .put("sessionId", preferences.chargeSessionId ?: JSONObject.NULL)
            .put("observedAt", preferences.nextStatusRevision())
            .put("protocolVersion", 2)
            .put("testAlert", sessionId.startsWith("test-")),
        token = preferences.authToken,
    ) { json ->
        AlertResult(
            sent = json.optInt("sent", 0),
            duplicate = json.optBoolean("duplicate", false),
            reason = json.optString("reason").takeIf { it.isNotBlank() },
        )
    }

    suspend fun requestStatusRefresh(
        preferences: AppPreferences,
        requestId: String,
    ): ApiResult<StatusRefreshResult> = post(
        path = "/v1/status-requests",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("requestId", requestId),
        token = preferences.authToken,
    ) { json ->
        StatusRefreshResult(requested = json.optInt("requested", 0))
    }

    suspend fun roomStatus(preferences: AppPreferences): ApiResult<RoomStatus> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext ApiResult.Error("尚未设置云端地址")
        val room = preferences.roomCode ?: return@withContext ApiResult.Error("设备尚未配对")
        val token = preferences.authToken ?: return@withContext ApiResult.Error("设备尚未配对")

        runCatching {
            val connection = (URL("$baseUrl/v1/rooms/$room").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = requestTimeoutMs
                readTimeout = requestTimeoutMs
                setRequestProperty("Authorization", "Bearer $token")
            }
            readResponse(connection) { json ->
                val devicesJson = json.optJSONArray("devices") ?: JSONArray()
                val devices = buildList {
                    for (index in 0 until devicesJson.length()) {
                        val item = devicesJson.getJSONObject(index)
                        add(
                            RemoteDevice(
                                id = item.getString("id"),
                                name = item.optString("name", "未命名设备"),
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
                RoomStatus(devices, json.optInt("protocolVersion", 1), json.optLong("serverNow", System.currentTimeMillis()))
            }
        }.getOrElse { if (it is CancellationException) throw it else ApiResult.Error(it.userMessage()) }
    }

    suspend fun leaveRoom(preferences: AppPreferences): ApiResult<Unit> = post(
        path = "/v1/devices/leave",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId),
        token = preferences.authToken,
    ) { Unit }

    private suspend fun <T> post(
        path: String,
        body: JSONObject,
        token: String? = null,
        transform: (JSONObject) -> T,
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext ApiResult.Error("尚未设置云端地址")
        runCatching {
            val connection = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = requestTimeoutMs
                readTimeout = requestTimeoutMs
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                token?.let { setRequestProperty("Authorization", "Bearer $it") }
            }
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
            readResponse(connection, transform)
        }.getOrElse { if (it is CancellationException) throw it else ApiResult.Error(it.userMessage()) }
    }

    private fun <T> readResponse(
        connection: HttpURLConnection,
        transform: (JSONObject) -> T,
    ): ApiResult<T> {
        try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = if (text.isBlank()) JSONObject() else JSONObject(text)
        return if (code in 200..299) {
            ApiResult.Success(transform(json))
        } else {
            ApiResult.Error(json.optString("error", "云端请求失败（$code）"))
        }
        } finally {
            connection.disconnect()
        }
    }

    private fun Throwable.userMessage(): String = when (this) {
        is java.net.SocketTimeoutException -> "连接超时，请检查网络后重试"
        is java.net.UnknownHostException -> "无法连接云端，请检查网络"
        else -> message ?: "发生未知错误"
    }
}

