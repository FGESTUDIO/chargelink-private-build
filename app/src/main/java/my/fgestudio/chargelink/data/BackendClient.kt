package my.fgestudio.chargelink.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.EOFException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException
import kotlin.coroutines.resume

class BackendClient internal constructor(
    baseUrl: String,
    private val accessKey: String = "",
    private val requestTimeoutMs: Int = 8_000,
    private val allowLoopbackForTest: Boolean = false,
) {
    constructor(
        baseUrl: String,
        accessKey: String = "",
        requestTimeoutMs: Int = 8_000,
    ) : this(baseUrl, accessKey, requestTimeoutMs, allowLoopbackForTest = false)

    private val normalizedBaseUrl: String = if (allowLoopbackForTest) {
        baseUrl.trim().trimEnd('/')
    } else {
        AppPreferences.normalizeBackendUrl(baseUrl)
    }

    val isConfigured: Boolean
        get() = if (allowLoopbackForTest) {
            normalizedBaseUrl.startsWith("http://127.0.0.1:")
        } else {
            AppPreferences.isValidBackendUrl(normalizedBaseUrl)
        }

    suspend fun checkHealth(): ApiResult<HealthStatus> = executeRequest(
        method = "GET",
        path = "/health",
        requireJsonObject = true,
    ) { json ->
        HealthStatus(
            ok = json.optBoolean("ok", false),
            service = json.optString("service", ""),
            protocolVersion = json.optInt("protocolVersion", 1),
            firebaseConfigured = json.optBoolean("firebaseConfigured", true),
            accessKeyRequired = json.optBoolean("accessKeyRequired", false),
            webhookConfigured = json.optBoolean("webhookConfigured", false),
            workerVersion = json.optString("workerVersion", ""),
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
        requireJsonObject = true,
    ) { json ->
        PairingResult(
            roomCode = json.getString("roomCode"),
            authToken = sanitizeHeaderToken(json.getString("authToken")),
            maxDevices = json.optInt("maxDevices", 5),
            expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + 10 * 60_000L),
            lanKey = json.optString("lanKey", "").let(::sanitizeHeaderToken).takeIf { it.length >= 32 },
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
        requireJsonObject = true,
    ) { json ->
        PairingResult(
            roomCode = json.getString("roomCode"),
            authToken = sanitizeHeaderToken(json.getString("authToken")),
            maxDevices = json.optInt("maxDevices", 5),
            lanKey = json.optString("lanKey", "").let(::sanitizeHeaderToken).takeIf { it.length >= 32 },
        )
    }

    suspend fun createInvite(preferences: DeviceSessionStore): ApiResult<InviteCodeResult> = executeRequest(
        method = "POST",
        path = "/v1/rooms/invite",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId),
        token = preferences.authToken,
        requiresAuth = true,
        requireJsonObject = true,
    ) { json ->
        InviteCodeResult(
            inviteCode = json.getString("inviteCode"),
            roomCode = json.getString("roomCode"),
            expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + 10 * 60_000L),
            maxDevices = json.optInt("maxDevices", 5),
        )
    }

    suspend fun updateDevice(
        preferences: DeviceSessionStore,
        fcmToken: String? = null,
        battery: BatterySnapshot? = null,
        stoppedSessions: Set<String>? = null,
        etaMinutes: Int? = null,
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
            .put("reminderIntervalMinutes", preferences.reminderIntervalMinutes)
            .put("protocolVersion", 4)
            .put("monitorEnabled", preferences.monitorEnabled)
            .put("observedAt", preferences.nextStatusRevision())
        fcmToken?.let { body.put("fcmToken", it) }
        battery?.let {
            val effectiveCharging = it.charging && preferences.monitorEnabled
            body.put("batteryLevel", it.level)
            body.put("charging", effectiveCharging)
            body.put("sessionId", preferences.chargeSessionId ?: JSONObject.NULL)
            body.put("stoppedSessionIds", JSONArray(stopsToAck.toList()))
            it.temperatureC?.takeIf { t -> t in -20f..100f }?.let { t ->
                body.put("temperatureC", kotlin.math.round(t * 10.0) / 10.0)
            }
            if (effectiveCharging && etaMinutes != null && etaMinutes in 0..1440) {
                body.put("etaMinutes", etaMinutes)
            } else {
                body.put("etaMinutes", JSONObject.NULL)
            }
            val watts = it.powerWatts?.takeIf { w -> effectiveCharging && w in 0f..300f }
            if (watts != null) {
                body.put("powerWatts", kotlin.math.round(watts * 10.0) / 10.0)
            } else {
                body.put("powerWatts", JSONObject.NULL)
            }
        }
        val result = executeRequest(
            method = "POST",
            path = "/v1/devices/update",
            body = body,
            token = preferences.authToken,
            requiresAuth = true,
        ) { Unit }
        if (result is ApiResult.Success && stopsToAck.isNotEmpty()) {
            preferences.acknowledgeStops(stopsToAck)
        }
        return result
    }

    suspend fun registerPushToken(
        preferences: DeviceSessionStore,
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
        requiresAuth = true,
    ) { Unit }

    suspend fun sendThresholdAlert(
        preferences: DeviceSessionStore,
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
            .put("protocolVersion", 4)
            .put("testAlert", eventId.startsWith("test-"))
            .put("alertKind", if (eventId.startsWith("test-")) "test" else "threshold")
            .apply {
                battery.temperatureC?.takeIf { t -> t in -20f..100f }?.let { t ->
                    put("temperatureC", kotlin.math.round(t * 10.0) / 10.0)
                }
            },
        token = preferences.authToken,
        requiresAuth = true,
        requireJsonObject = true,
    ) { json ->
        AlertResult(
            sent = json.optInt("sent", 0),
            queuedForPoll = json.optInt("queuedForPoll", 0),
            duplicate = json.optBoolean("duplicate", false),
            reason = json.optString("reason").takeIf { it.isNotBlank() },
            webhookDelivered = json.optBoolean("webhookDelivered", false),
            webhookStatus = json.optString("webhookStatus").ifBlank {
                if (json.optBoolean("webhookDelivered", false)) "delivered" else "unconfigured"
            },
        )
    }

    suspend fun sendOverheatAlert(
        preferences: DeviceSessionStore,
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
            .put("protocolVersion", 4)
            .put("testAlert", false)
            .put("alertKind", "overheat")
            .apply {
                battery.temperatureC?.takeIf { t -> t in -20f..100f }?.let { t ->
                    put("temperatureC", kotlin.math.round(t * 10.0) / 10.0)
                }
            },
        token = preferences.authToken,
        requiresAuth = true,
        requireJsonObject = true,
    ) { json ->
        AlertResult(
            sent = json.optInt("sent", 0),
            queuedForPoll = json.optInt("queuedForPoll", 0),
            duplicate = json.optBoolean("duplicate", false),
            reason = json.optString("reason").takeIf { it.isNotBlank() },
            webhookDelivered = json.optBoolean("webhookDelivered", false),
            webhookStatus = json.optString("webhookStatus").ifBlank {
                if (json.optBoolean("webhookDelivered", false)) "delivered" else "unconfigured"
            },
        )
    }

    suspend fun testWebhook(
        preferences: DeviceSessionStore,
        battery: BatterySnapshot? = null,
    ): ApiResult<WebhookTestResult> = executeRequest(
        method = "POST",
        path = "/v1/webhooks/test",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("deviceName", preferences.deviceName)
            .put("threshold", preferences.threshold)
            .apply {
                battery?.let { put("batteryLevel", it.level) }
            },
        token = preferences.authToken,
        requiresAuth = true,
        requireJsonObject = true,
    ) { json ->
        WebhookTestResult(
            configured = json.optBoolean("configured", false),
            delivered = json.optBoolean("delivered", false),
            webhookStatus = json.optString("webhookStatus").ifBlank {
                if (json.optBoolean("delivered", false)) "delivered" else "unconfigured"
            },
            httpStatus = if (json.has("status") && !json.isNull("status")) json.optInt("status") else null,
            error = json.optString("error").takeIf { it.isNotBlank() && it != "null" },
            latencyMs = json.optLong("latencyMs", 0L).coerceAtLeast(0L),
        )
    }

    suspend fun requestStatusRefresh(
        preferences: DeviceSessionStore,
        requestId: String,
    ): ApiResult<StatusRefreshResult> = executeRequest(
        method = "POST",
        path = "/v1/status-requests",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("requestId", requestId),
        token = preferences.authToken,
        requiresAuth = true,
        requireJsonObject = true,
    ) { json ->
        StatusRefreshResult(requested = json.optInt("requested", 0))
    }

    suspend fun roomStatus(preferences: DeviceSessionStore): ApiResult<RoomStatus> {
        val room = preferences.roomCode ?: return ApiResult.Error("Device is not paired", code = "NOT_PAIRED")
        val token = preferences.authToken ?: return ApiResult.Error("Credential temporarily unavailable", code = "KEYSTORE_UNAVAILABLE")
        val encodedRoom = URLEncoder.encode(room, "UTF-8").replace("+", "%20")
        return executeRequest(
            method = "GET",
            path = "/v1/rooms/$encodedRoom",
            token = token,
            requiresAuth = true,
            requireJsonObject = true,
        ) { json ->
            val devicesJson = json.optJSONArray("devices") ?: JSONArray()
            val devices = buildList {
                for (index in 0 until devicesJson.length()) {
                    val item = devicesJson.getJSONObject(index)
                    val tempC = if (item.has("temperatureC") && !item.isNull("temperatureC")) {
                        item.optDouble("temperatureC", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
                    } else {
                        null
                    }
                    val etaMin = if (item.has("etaMinutes") && !item.isNull("etaMinutes")) {
                        item.optInt("etaMinutes", -1).takeIf { it in 0..1440 }
                    } else {
                        null
                    }
                    val pwrW = if (item.has("powerWatts") && !item.isNull("powerWatts")) {
                        item.optDouble("powerWatts", Double.NaN).takeIf { !it.isNaN() && it in 0.0..300.0 }?.toFloat()
                    } else {
                        null
                    }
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
                            observedAt = item.optLong("observedAt", 0L),
                            sessionId = item.optString("sessionId").takeIf { it.isNotBlank() && it != "null" },
                            reminderIntervalMinutes = item.optInt("reminderIntervalMinutes", 1).coerceIn(1, 60),
                            temperatureC = tempC,
                            etaMinutes = etaMin,
                            powerWatts = pwrW,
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
                    val isTest = item.optBoolean("testAlert", false)
                    val alertKind = item.optString("alertKind", "").trim().ifEmpty {
                        if (isTest) "test" else "threshold"
                    }
                    val alertTempC = if (item.has("temperatureC") && !item.isNull("temperatureC")) {
                        item.optDouble("temperatureC", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
                    } else {
                        null
                    }
                    add(
                        DirectAlert(
                            eventId = eventId,
                            sourceDeviceId = sourceId,
                            sourceDeviceName = item.optString("sourceDeviceName", "Device"),
                            batteryLevel = item.optInt("batteryLevel", 0).coerceIn(0, 100),
                            threshold = item.optInt("threshold", 95).coerceIn(50, 100),
                            sessionId = item.optString("sessionId").takeIf { it.isNotBlank() && it != "null" },
                            observedAt = item.optLong("observedAt", 0L),
                            testAlert = isTest,
                            alertKind = alertKind,
                            temperatureC = alertTempC,
                            // Default to 0L (never local wall clock) so missing createdAt cannot trigger false EXPIRED under clock skew.
                            createdAt = item.optLong("createdAt", 0L),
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
                // Default to 0L so legacy Workers omitting serverNow do not compare local clock against server lastSeen.
                serverNow = json.optLong("serverNow", 0L),
                webhookConfigured = json.optBoolean("webhookConfigured", false),
                workerVersion = json.optString("workerVersion", ""),
                lanKey = json.optString("lanKey", "").let(::sanitizeHeaderToken).takeIf { it.length >= 32 },
            )
        }
    }

    suspend fun leaveRoom(preferences: DeviceSessionStore): ApiResult<Unit> = executeRequest(
        method = "POST",
        path = "/v1/devices/leave",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId),
        token = preferences.authToken,
        requiresAuth = true,
    ) { Unit }

    suspend fun removeDevice(preferences: DeviceSessionStore, targetDeviceId: String): ApiResult<Unit> = executeRequest(
        method = "POST",
        path = "/v1/devices/remove",
        body = JSONObject()
            .put("roomCode", preferences.roomCode)
            .put("deviceId", preferences.deviceId)
            .put("targetDeviceId", targetDeviceId),
        token = preferences.authToken,
        requiresAuth = true,
    ) { Unit }

    private suspend fun <T> executeRequest(
        method: String,
        path: String,
        body: JSONObject? = null,
        token: String? = null,
        requiresAuth: Boolean = false,
        includeAccessKey: Boolean = false,
        requireJsonObject: Boolean = false,
        transform: (JSONObject) -> T,
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext ApiResult.Error("Server URL is not configured", code = "NOT_CONFIGURED")
        val safeToken = token?.let(::sanitizeHeaderToken)?.takeIf { it.isNotEmpty() }
        // Guard EVERY authenticated endpoint so a transient AndroidKeyStore/TEE hiccup in Doze
        // NEVER sends a headerless request that triggers HTTP 401 and wipes pairing.
        if (requiresAuth && safeToken == null) {
            return@withContext ApiResult.Error("Credential temporarily unavailable", code = "KEYSTORE_UNAVAILABLE")
        }
        val payloadBytes = body?.toString()?.toByteArray(Charsets.UTF_8)
        // Perform 1 fast retry with "Connection: close" when Doze leaves a stale keep-alive/TLS socket.
        for (attempt in 0..1) {
            val outcome = executeSingleAttempt(
                method = method,
                path = path,
                payloadBytes = payloadBytes,
                safeToken = safeToken,
                includeAccessKey = includeAccessKey,
                requireJsonObject = requireJsonObject,
                forceClose = attempt > 0,
                transform = transform,
            )
            if (outcome.retryable && attempt == 0) {
                delay(250L)
                continue
            }
            return@withContext outcome.result
        }
        ApiResult.Error("Network request failed", code = "NETWORK_ERROR")
    }

    private data class AttemptOutcome<T>(
        val result: ApiResult<T>,
        val retryable: Boolean = false,
    )

    private suspend fun <T> executeSingleAttempt(
        method: String,
        path: String,
        payloadBytes: ByteArray?,
        safeToken: String?,
        includeAccessKey: Boolean,
        requireJsonObject: Boolean,
        forceClose: Boolean,
        transform: (JSONObject) -> T,
    ): AttemptOutcome<T> = suspendCancellableCoroutine { cont ->
        val connectionRef = java.util.concurrent.atomic.AtomicReference<HttpURLConnection?>(null)
        val dnsFutureRef = java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<Array<InetAddress>>?>(null)
        cont.invokeOnCancellation {
            dnsFutureRef.getAndSet(null)?.cancel(true)
            val connToClose = connectionRef.getAndSet(null)
            if (connToClose != null) {
                // Always disconnect off the cancelling thread (which is often Main/UI) so Android never
                // throws NetworkOnMainThreadException and leaves the socket hung.
                disconnectExecutor.execute { runCatching { connToClose.disconnect() } }
            }
        }
        val outcome: AttemptOutcome<T> = try {
            val targetUrl = URL("$normalizedBaseUrl$path")
            if (!allowLoopbackForTest && !resolvesToPublicIp(targetUrl.host, requestTimeoutMs.toLong()) { dnsFutureRef.set(it) }) {
                AttemptOutcome(ApiResult.Error("Blocked private/loopback server host", code = "UNSAFE_SERVER_URL"))
            } else {
                val safeAccessKey = sanitizeHeaderToken(accessKey)
                val conn = (targetUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    instanceFollowRedirects = false
                    useCaches = false
                    connectTimeout = requestTimeoutMs
                    readTimeout = requestTimeoutMs
                    setRequestProperty("Cache-Control", "no-cache")
                    if (forceClose) {
                        setRequestProperty("Connection", "close")
                    }
                    safeToken?.let { setRequestProperty("Authorization", "Bearer $it") }
                    if (includeAccessKey && safeAccessKey.isNotEmpty()) {
                        setRequestProperty("X-Access-Key", safeAccessKey)
                    }
                    if (payloadBytes != null) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                }
                connectionRef.set(conn)
                if (!cont.isActive) {
                    connectionRef.getAndSet(null)?.let { c ->
                        disconnectExecutor.execute { runCatching { c.disconnect() } }
                    }
                    AttemptOutcome(ApiResult.Error("Cancelled", code = "CANCELLED"))
                } else {
                    if (payloadBytes != null) {
                        conn.outputStream.use { it.write(payloadBytes) }
                    }
                    AttemptOutcome(readResponse(conn, requireJsonObject, transform))
                }
            }
        } catch (err: Throwable) {
            if (err is CancellationException) throw err
            connectionRef.getAndSet(null)?.let { c -> disconnectExecutor.execute { runCatching { c.disconnect() } } }
            val idempotent = method == "GET" ||
                path == "/v1/devices/update" ||
                path == "/v1/alerts" ||
                path == "/v1/status-requests"
            val isCertError = err is javax.net.ssl.SSLPeerUnverifiedException ||
                generateSequence(err) { it.cause }.any { it is java.security.cert.CertificateException }
            val transientSsl = err is SSLException && !isCertError
            val retryableTransport = idempotent && (
                err is EOFException ||
                    err is SocketException ||
                    err is ProtocolException ||
                    transientSsl
                )
            AttemptOutcome(
                result = ApiResult.Error(err.userMessage(), code = "NETWORK_ERROR"),
                retryable = retryableTransport && cont.isActive,
            )
        }
        if (cont.isActive) cont.resume(outcome)
    }

    private fun <T> readResponse(
        connection: HttpURLConnection,
        requireJsonObject: Boolean,
        transform: (JSONObject) -> T,
    ): ApiResult<T> {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val parsedJson = if (text.isBlank()) null else runCatching { JSONObject(text) }.getOrNull()
        if (code in 200..299 && requireJsonObject && parsedJson == null) {
            return ApiResult.Error("Invalid server response (expected JSON)", code = "INVALID_RESPONSE", httpStatus = code)
        }
        val json = parsedJson ?: JSONObject()
        return if (code in 200..299) {
            runCatching { ApiResult.Success(transform(json)) }.getOrElse {
                ApiResult.Error("Malformed server payload", code = "INVALID_RESPONSE", httpStatus = code)
            }
        } else {
            ApiResult.Error(
                message = json.optString("error").ifBlank { "Request failed (HTTP $code)" },
                code = json.optString("code").takeIf { it.isNotBlank() },
                httpStatus = code,
            )
        }
    }

    private fun Throwable.userMessage(): String = when (this) {
        is SocketTimeoutException, is TimeoutException -> "Connection timed out"
        is java.net.UnknownHostException -> "Cannot reach server (DNS)"
        is SSLException -> "TLS handshake failed"
        is ConnectException -> "Connection refused"
        is EOFException, is SocketException, is ProtocolException -> "Connection reset"
        is IllegalArgumentException -> "Invalid request configuration"
        else -> "Network request failed"
    }

    private fun sanitizeHeaderToken(raw: String): String =
        raw.trim().filter { ch -> ch.code in 0x20..0x7E }

    private fun resolvesToPublicIp(
        host: String,
        timeoutMs: Long,
        onFuture: (java.util.concurrent.Future<Array<InetAddress>>) -> Unit = {},
    ): Boolean {
        val normalizedHost = host.lowercase(java.util.Locale.US)
        val nowNs = System.nanoTime()
        val cachedUntilNs = verifiedPublicHosts[normalizedHost]
        if (cachedUntilNs != null && (cachedUntilNs - nowNs) > 0L) {
            return true
        }
        val future = try {
            dnsExecutor.submit<Array<InetAddress>> { InetAddress.getAllByName(normalizedHost) }
        } catch (_: RejectedExecutionException) {
            throw SocketTimeoutException("DNS resolver saturated")
        }
        onFuture(future)
        val addresses = try {
            future.get(timeoutMs.coerceIn(2_000L, 6_000L), TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            future.cancel(true)
            throw SocketTimeoutException("DNS lookup timed out")
        } catch (e: java.util.concurrent.ExecutionException) {
            throw (e.cause ?: e)
        }
        if (addresses.isEmpty()) return false
        val hasIpv4FakeIp = addresses.any { isIpv4FakeIp(it) }
        val allPublic = addresses.all { addr ->
            !isPrivateOrNonPublicAddress(addr, allowIpv6FakeIpUla = hasIpv4FakeIp)
        }
        if (allPublic) {
            if (verifiedPublicHosts.size > 32) verifiedPublicHosts.clear()
            verifiedPublicHosts[normalizedHost] = nowNs + (DNS_CACHE_TTL_MS * 1_000_000L)
        }
        return allPublic
    }

    private fun isIpv4FakeIp(addr: InetAddress): Boolean {
        if (addr !is Inet4Address) return false
        val bytes = addr.address
        if (bytes.size != 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        return b0 == 198 && (b1 == 18 || b1 == 19)
    }

    private fun isPrivateOrNonPublicAddress(addr: InetAddress, allowIpv6FakeIpUla: Boolean = false): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress
        ) {
            return true
        }
        val bytes = addr.address
        if (addr is Inet4Address && bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0 || b0 == 10 || b0 == 127 || b0 >= 224) return true
            if (b0 == 169 && b1 == 254) return true
            if (b0 == 172 && b1 in 16..31) return true
            if (b0 == 192 && b1 == 168) return true
            // Intentionally allow 198.18.0.0/15 (Clash/Mihomo/sing-box Fake-IP VPNs) and
            // 100.64.0.0/10 (Tailscale/CGNAT) for validated public domain names.
        }
        if (addr is Inet6Address && bytes.size == 16) {
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            // Allow Clash/Mihomo/sing-box IPv6 Fake-IP ranges (fc00::/18, fdfe::/16) when paired with 198.18/15 or standard Fake-IP prefix.
            val isFakeIpV6 = (first == 0xFC && (second and 0xC0) == 0) || (first == 0xFD && second == 0xFE)
            if ((first and 0xFE) == 0xFC && !(allowIpv6FakeIpUla || isFakeIpV6)) return true
            // IPv4-mapped ::ffff:0:0/96
            val isV4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF && (bytes[11].toInt() and 0xFF) == 0xFF
            if (isV4Mapped) {
                val v4 = InetAddress.getByAddress(bytes.copyOfRange(12, 16))
                return isPrivateOrNonPublicAddress(v4)
            }
        }
        return false
    }

    companion object {
        private const val DNS_CACHE_TTL_MS = 60_000L
        private val verifiedPublicHosts = ConcurrentHashMap<String, Long>()
        // Bounded 16-thread cached DNS pool prevents uninterruptible bionic getaddrinfo() Doze timeouts
        // from starving concurrent uploads/alerts/polls across the app.
        private val dnsExecutor = ThreadPoolExecutor(
            0,
            16,
            30L,
            TimeUnit.SECONDS,
            SynchronousQueue(),
        ) { runnable ->
            Thread(runnable, "ChargeLink-DNS").apply { isDaemon = true }
        }
        private val disconnectExecutor = Executors.newFixedThreadPool(2) { runnable ->
            Thread(runnable, "ChargeLink-Close").apply { isDaemon = true }
        }

        fun from(preferences: AppPreferences, requestTimeoutMs: Int = 8_000): BackendClient = BackendClient(
            baseUrl = preferences.backendUrl,
            accessKey = preferences.serverAccessKey,
            requestTimeoutMs = requestTimeoutMs,
        )
    }
}
