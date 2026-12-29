package my.fgestudio.chargelink.e2e

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Deterministic in-process HTTP/1.1 server (built on standard [ServerSocket] with zero external deps)
 * mirroring ChargeLink Worker v4 (and optional legacy v1 mode) for true end-to-end Android JVM tests
 * exercising real [BackendClient] HTTP/JSON wire calls.
 */
class LocalWorkerTestServer : AutoCloseable {
    private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val running = AtomicBoolean(true)
    private val workers = Executors.newCachedThreadPool { r -> Thread(r, "LocalWorker-Conn").apply { isDaemon = true } }
    private val acceptThread = Thread({ acceptLoop() }, "LocalWorker-Accept").apply { isDaemon = true }

    @Volatile var serverNowMs: Long = 1_700_000_000_000L
    @Volatile var legacyProtocolVersion: Int? = null
    @Volatile var failNextWithStatus: Int? = null
    @Volatile var failNextErrorCode: String? = null
    @Volatile var webhookConfigured: Boolean = true
    val requestCount = java.util.concurrent.atomic.AtomicInteger(0)

    private data class DeviceRecord(
        val id: String,
        var name: String,
        val token: String,
        var threshold: Int = 95,
        var batteryLevel: Int = 0,
        var charging: Boolean = false,
        var lastSeen: Long = 0L,
        var observedAt: Long = 0L,
        var sessionId: String? = null,
        var reminderIntervalMinutes: Int = 1,
        var temperatureC: Double? = null,
        var etaMinutes: Int? = null,
        var powerWatts: Double? = null,
        val stoppedSessions: MutableSet<String> = mutableSetOf(),
        val recentEventIds: MutableSet<String> = mutableSetOf(),
    )

    private data class AlertRecord(
        val eventId: String,
        val sourceDeviceId: String,
        val sourceDeviceName: String,
        val batteryLevel: Int,
        val threshold: Int,
        val sessionId: String?,
        val observedAt: Long,
        val testAlert: Boolean,
        val alertKind: String = if (testAlert) "test" else "threshold",
        val temperatureC: Double? = null,
        val createdAt: Long,
    )

    private class RoomRecord(
        val code: String,
        var lanKey: String = (UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "")),
    ) {
        val devices = ConcurrentHashMap<String, DeviceRecord>()
        val thresholdAlerts = ConcurrentHashMap<String, AlertRecord>()
        val overheatAlerts = ConcurrentHashMap<String, AlertRecord>()
        val testAlerts = ConcurrentHashMap<String, AlertRecord>()
        var pairLocked: Boolean = false
    }

    private val rooms = ConcurrentHashMap<String, RoomRecord>()

    val baseUrl: String
        get() = "http://127.0.0.1:${serverSocket.localPort}"

    init {
        acceptThread.start()
    }

    override fun close() {
        running.set(false)
        runCatching { serverSocket.close() }
        workers.shutdownNow()
    }

    private fun acceptLoop() {
        while (running.get()) {
            val socket = try {
                serverSocket.accept()
            } catch (_: Exception) {
                break
            }
            workers.submit { handleSocket(socket) }
        }
    }

    private fun readLineCrLf(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
            if (b == '\n'.code) {
                val str = out.toString(Charsets.UTF_8.name())
                return if (prev == '\r'.code && str.endsWith("\r")) str.dropLast(1) else str
            }
            out.write(b)
            prev = b
        }
    }

    private fun handleSocket(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 5_000
            val input = BufferedInputStream(s.getInputStream())
            val requestLine = readLineCrLf(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1].substringBefore('?')
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLineCrLf(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }
            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            val bodyBytes = ByteArray(contentLength)
            var read = 0
            while (read < contentLength) {
                val n = input.read(bodyBytes, read, contentLength - read)
                if (n <= 0) break
                read += n
            }
            val bodyText = String(bodyBytes, 0, read, Charsets.UTF_8)
            val token = headers["authorization"]?.removePrefix("Bearer ")?.trim()
            val (status, json) = handleRequest(method, path, bodyText, token)
            sendJson(s, status, json)
        }
    }

    private fun handleRequest(
        method: String,
        path: String,
        bodyText: String,
        token: String?,
    ): Pair<Int, JSONObject> {
        requestCount.incrementAndGet()
        try {
            val forced = failNextWithStatus
            if (forced != null) {
                failNextWithStatus = null
                val code = failNextErrorCode
                failNextErrorCode = null
                return forced to JSONObject().put("error", "Forced $forced").apply {
                    if (code != null) put("code", code)
                }
            }

            val body = if (bodyText.isBlank()) JSONObject() else JSONObject(bodyText)

            return when {
                method == "GET" && path == "/health" -> {
                    200 to JSONObject()
                        .put("ok", true)
                        .put("service", "charge-link-api")
                        .put("protocolVersion", legacyProtocolVersion ?: 4)
                        .put("workerVersion", if (legacyProtocolVersion == null) "4.2" else "")
                        .put("firebaseConfigured", false)
                        .put("accessKeyRequired", false)
                        .put("webhookConfigured", webhookConfigured)
                }
                method == "POST" && path == "/v1/rooms" -> {
                    val code = "TEST${(1000..9999).random()}"
                    val devId = body.getString("deviceId")
                    val devName = body.getString("deviceName")
                    val auth = "tok-${UUID.randomUUID()}"
                    val room = RoomRecord(code)
                    room.devices[devId] = DeviceRecord(id = devId, name = devName, token = auth, lastSeen = serverNowMs)
                    rooms[code] = room
                    201 to JSONObject()
                        .put("roomCode", code)
                        .put("authToken", auth)
                        .put("maxDevices", 5)
                        .put("lanKey", room.lanKey)
                }
                method == "POST" && path == "/v1/rooms/join" -> {
                    val code = body.getString("roomCode")
                    val room = rooms[code] ?: return 404 to JSONObject().put("code", "ROOM_NOT_FOUND")
                    val devId = body.getString("deviceId")
                    val devName = body.getString("deviceName")
                    val auth = "tok-${UUID.randomUUID()}"
                    room.devices[devId] = DeviceRecord(id = devId, name = devName, token = auth, lastSeen = serverNowMs)
                    room.pairLocked = true
                    200 to JSONObject()
                        .put("roomCode", code)
                        .put("authToken", auth)
                        .put("maxDevices", 5)
                        .put("lanKey", room.lanKey)
                }
                method == "POST" && path == "/v1/devices/update" -> {
                    val code = body.getString("roomCode")
                    val devId = body.getString("deviceId")
                    val room = rooms[code] ?: return 401 to JSONObject().put("code", "UNAUTHORIZED")
                    val dev = room.devices[devId]?.takeIf { it.token == token }
                        ?: return 401 to JSONObject().put("code", "UNAUTHORIZED")

                    val obs = body.optLong("observedAt", serverNowMs)
                    val stops = body.optJSONArray("stoppedSessionIds")
                    if (stops != null) {
                        for (i in 0 until stops.length()) {
                            dev.stoppedSessions += stops.getString(i)
                        }
                    }
                    val ending = body.optBoolean("charging", dev.charging).not() || !body.optBoolean("monitorEnabled", true)
                    if (ending && dev.charging && dev.sessionId != null && obs >= dev.observedAt) {
                        dev.stoppedSessions += dev.sessionId!!
                    }
                    if (obs >= dev.observedAt) {
                        dev.name = body.optString("deviceName", dev.name)
                        dev.observedAt = obs
                        dev.lastSeen = serverNowMs
                        if (body.has("threshold")) dev.threshold = body.getInt("threshold")
                        if (body.has("batteryLevel")) dev.batteryLevel = body.getInt("batteryLevel")
                        if (body.has("reminderIntervalMinutes")) dev.reminderIntervalMinutes = body.getInt("reminderIntervalMinutes")
                        if (body.has("charging")) dev.charging = body.getBoolean("charging") && body.optBoolean("monitorEnabled", true)
                        if (body.has("sessionId")) {
                            dev.sessionId = if (body.isNull("sessionId")) null else body.optString("sessionId").takeIf { it.isNotBlank() }
                        }
                        if (body.has("temperatureC")) {
                            dev.temperatureC = if (body.isNull("temperatureC")) null else body.optDouble("temperatureC")
                        }
                        if (body.has("etaMinutes")) {
                            dev.etaMinutes = if (body.isNull("etaMinutes")) null else body.optInt("etaMinutes")
                        }
                        if (body.has("powerWatts")) {
                            dev.powerWatts = if (body.isNull("powerWatts")) null else body.optDouble("powerWatts")
                        }
                        if (!dev.charging) {
                            dev.sessionId = null
                            dev.etaMinutes = null
                            dev.powerWatts = null
                            room.thresholdAlerts.remove(dev.id)
                            room.overheatAlerts.remove(dev.id)
                        } else if (dev.batteryLevel < dev.threshold) {
                            room.thresholdAlerts.remove(dev.id)
                        }
                    }
                    200 to JSONObject().put("ok", true)
                }
                method == "POST" && path == "/v1/alerts" -> {
                    val code = body.getString("roomCode")
                    val devId = body.getString("deviceId")
                    val room = rooms[code] ?: return 401 to JSONObject().put("code", "UNAUTHORIZED")
                    val dev = room.devices[devId]?.takeIf { it.token == token }
                        ?: return 401 to JSONObject().put("code", "UNAUTHORIZED")
                    val eventId = body.getString("eventId")
                    if (eventId in dev.recentEventIds) {
                        return 200 to JSONObject().put("ok", true).put("duplicate", true).put("sent", 0)
                    }
                    val testAlert = body.optBoolean("testAlert", false) || eventId.startsWith("test-")
                    val alertKind = if (testAlert) "test" else if (body.optString("alertKind") == "overheat") "overheat" else "threshold"
                    val tempC = if (body.has("temperatureC") && !body.isNull("temperatureC")) body.optDouble("temperatureC") else null
                    val level = body.getInt("batteryLevel")
                    val threshold = body.getInt("threshold")
                    val obs = body.optLong("observedAt", serverNowMs)
                    val sessionId = if (body.isNull("sessionId")) null else body.optString("sessionId").takeIf { it.isNotBlank() }
                    val peerCount = room.devices.size - 1

                    if (!testAlert) {
                        if (!body.optBoolean("charging", true) || (alertKind == "threshold" && level < threshold)) {
                            return 200 to JSONObject().put("ok", true).put("sent", 0).put("reason", "not_charging_at_threshold")
                        }
                        val sameActive = dev.charging && sessionId != null && sessionId == dev.sessionId
                        if ((!sameActive && obs < dev.observedAt) || (sessionId != null && sessionId in dev.stoppedSessions)) {
                            return 200 to JSONObject().put("ok", true).put("sent", 0).put("reason", "charging_cycle_stopped")
                        }
                        dev.charging = true
                        dev.batteryLevel = if (sameActive) maxOf(dev.batteryLevel, level) else level
                        dev.threshold = threshold
                        dev.sessionId = sessionId
                        dev.observedAt = maxOf(dev.observedAt, obs)
                        dev.lastSeen = serverNowMs
                        if (tempC != null) dev.temperatureC = tempC
                        val rec = AlertRecord(
                            eventId = eventId,
                            sourceDeviceId = dev.id,
                            sourceDeviceName = body.optString("deviceName", dev.name),
                            batteryLevel = dev.batteryLevel,
                            threshold = threshold,
                            sessionId = sessionId,
                            observedAt = dev.observedAt,
                            testAlert = false,
                            alertKind = alertKind,
                            temperatureC = tempC,
                            createdAt = serverNowMs,
                        )
                        if (alertKind == "overheat") {
                            room.overheatAlerts[dev.id] = rec
                        } else {
                            room.thresholdAlerts[dev.id] = rec
                        }
                    } else {
                        room.testAlerts[dev.id] = AlertRecord(
                            eventId = eventId,
                            sourceDeviceId = dev.id,
                            sourceDeviceName = body.optString("deviceName", dev.name),
                            batteryLevel = level,
                            threshold = threshold,
                            sessionId = sessionId,
                            observedAt = obs,
                            testAlert = true,
                            alertKind = "test",
                            createdAt = serverNowMs,
                        )
                    }
                    dev.recentEventIds += eventId
                    200 to JSONObject()
                        .put("ok", true)
                        .put("sent", 0)
                        .put("queuedForPoll", peerCount)
                        .put("webhookDelivered", webhookConfigured)
                        .put("webhookStatus", if (webhookConfigured) "delivered" else "unconfigured")
                        .put("reason", if (peerCount == 0 && webhookConfigured) JSONObject.NULL else "no_registered_targets")
                }
                method == "POST" && path == "/v1/webhooks/test" -> {
                    val code = body.getString("roomCode")
                    val devId = body.getString("deviceId")
                    val room = rooms[code] ?: return 401 to JSONObject().put("code", "UNAUTHORIZED")
                    room.devices[devId]?.takeIf { it.token == token }
                        ?: return 401 to JSONObject().put("code", "UNAUTHORIZED")
                    if (!webhookConfigured) {
                        200 to JSONObject()
                            .put("ok", true)
                            .put("configured", false)
                            .put("delivered", false)
                            .put("webhookStatus", "unconfigured")
                            .put("status", JSONObject.NULL)
                            .put("error", JSONObject.NULL)
                            .put("latencyMs", 0)
                    } else {
                        200 to JSONObject()
                            .put("ok", true)
                            .put("configured", true)
                            .put("delivered", true)
                            .put("webhookStatus", "delivered")
                            .put("status", 204)
                            .put("error", JSONObject.NULL)
                            .put("latencyMs", 42)
                    }
                }
                method == "GET" && path.startsWith("/v1/rooms/") -> {
                    val code = path.removePrefix("/v1/rooms/")
                    val room = rooms[code] ?: return 401 to JSONObject().put("code", "UNAUTHORIZED")
                    val caller = room.devices.values.firstOrNull { it.token == token }
                        ?: return 401 to JSONObject().put("code", "UNAUTHORIZED")

                    val legacy = legacyProtocolVersion
                    val devicesArr = JSONArray()
                    room.devices.values.forEach { d ->
                        val obj = JSONObject()
                            .put("id", d.id)
                            .put("name", d.name)
                            .put("threshold", d.threshold)
                            .put("batteryLevel", d.batteryLevel)
                            .put("charging", d.charging)
                            .put("lastSeen", d.lastSeen)
                            .put("pushReady", false)
                            .put("observedAt", d.observedAt)
                            .put("sessionId", d.sessionId ?: JSONObject.NULL)
                        if (legacy == null) {
                            obj.put("reminderIntervalMinutes", d.reminderIntervalMinutes)
                            obj.put("temperatureC", d.temperatureC ?: JSONObject.NULL)
                            obj.put("etaMinutes", d.etaMinutes ?: JSONObject.NULL)
                            obj.put("powerWatts", d.powerWatts ?: JSONObject.NULL)
                        }
                        devicesArr.put(obj)
                    }

                    val resp = JSONObject()
                        .put("roomCode", code)
                        .put("devices", devicesArr)
                        .put("maxDevices", 5)
                        .put("protocolVersion", legacy ?: 4)
                        .put("pairLocked", room.pairLocked)
                        .put("webhookConfigured", webhookConfigured)

                    if (legacy == null) {
                        resp.put("workerVersion", "4.2")
                        resp.put("lanKey", room.lanKey)
                        resp.put("serverNow", serverNowMs)
                        val alertsArr = JSONArray()
                        room.devices.values.filter { it.id != caller.id }.forEach { d ->
                            room.thresholdAlerts[d.id]?.let { al ->
                                if (serverNowMs - al.createdAt <= 15 * 60_000L && d.charging && d.batteryLevel >= d.threshold) {
                                    alertsArr.put(
                                        JSONObject()
                                            .put("eventId", al.eventId)
                                            .put("sourceDeviceId", d.id)
                                            .put("sourceDeviceName", al.sourceDeviceName)
                                            .put("batteryLevel", maxOf(al.batteryLevel, d.batteryLevel))
                                            .put("threshold", d.threshold)
                                            .put("sessionId", al.sessionId ?: "")
                                            .put("observedAt", maxOf(al.observedAt, d.observedAt))
                                            .put("testAlert", false)
                                            .put("alertKind", "threshold")
                                            .put("temperatureC", d.temperatureC ?: JSONObject.NULL)
                                            .put("createdAt", al.createdAt),
                                    )
                                }
                            }
                            room.overheatAlerts[d.id]?.let { al ->
                                if (serverNowMs - al.createdAt <= 5 * 60_000L && d.charging) {
                                    alertsArr.put(
                                        JSONObject()
                                            .put("eventId", al.eventId)
                                            .put("sourceDeviceId", d.id)
                                            .put("sourceDeviceName", al.sourceDeviceName)
                                            .put("batteryLevel", d.batteryLevel)
                                            .put("threshold", d.threshold)
                                            .put("sessionId", al.sessionId ?: "")
                                            .put("observedAt", maxOf(al.observedAt, d.observedAt))
                                            .put("testAlert", false)
                                            .put("alertKind", "overheat")
                                            .put("temperatureC", al.temperatureC ?: d.temperatureC ?: JSONObject.NULL)
                                            .put("createdAt", al.createdAt),
                                    )
                                }
                            }
                            room.testAlerts[d.id]?.let { al ->
                                if (serverNowMs - al.createdAt <= 2 * 60_000L) {
                                    alertsArr.put(
                                        JSONObject()
                                            .put("eventId", al.eventId)
                                            .put("sourceDeviceId", d.id)
                                            .put("sourceDeviceName", al.sourceDeviceName)
                                            .put("batteryLevel", al.batteryLevel)
                                            .put("threshold", al.threshold)
                                            .put("sessionId", al.sessionId ?: "")
                                            .put("observedAt", al.observedAt)
                                            .put("testAlert", true)
                                            .put("alertKind", "test")
                                            .put("createdAt", al.createdAt),
                                    )
                                }
                            }
                        }
                        resp.put("activeAlerts", alertsArr)
                    }
                    200 to resp
                }
                else -> 404 to JSONObject().put("code", "NOT_FOUND")
            }
        } catch (err: Exception) {
            return 500 to JSONObject().put("error", err.message ?: "error")
        }
    }

    private fun sendJson(socket: Socket, status: Int, obj: JSONObject) {
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $status OK\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        val out = socket.getOutputStream()
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }
}
