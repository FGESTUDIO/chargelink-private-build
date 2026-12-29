package my.fgestudio.chargelink.monitor

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.RoomStatus
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Authenticated same-Wi-Fi instant UDP alert relay (<100ms delivery alongside Cloudflare Worker).
 *
 * Security & network isolation guarantees:
 * - Only transmits when an active Wi-Fi or Ethernet LAN network is present (never leaks telemetry
 *   on cellular-only connections or across Wi-Fi network handoffs).
 * - Binds outbound sockets to the active Wi-Fi [Network] so full-tunnel Android VPNs (Clash,
 *   Mihomo, WireGuard, sing-box) never hijack local LAN packets into `tun0`.
 * - Prunes evicted peers on every [RoomStatus] sync and immediately clears cached endpoints +
 *   re-announces `hello` whenever the Worker rotates `lanKey`.
 * - Every received alert passes through the exact same [RemoteAlertTracker] / `AlertDeliveryPolicy`
 *   pipeline as FCM and Direct-Poll, guaranteeing zero duplicate rings.
 */
object LanAlertRelay {
    const val PORT = 45917
    private const val PEER_TTL_MS = 2 * 60 * 60_000L
    private const val HELLO_REPLY_COOLDOWN_MS = 30_000L
    private const val HELLO_ANNOUNCE_COOLDOWN_MS = 45_000L

    private data class PeerEndpoint(
        val address: InetAddress,
        val lastSeenElapsedMs: Long,
    )

    private val running = AtomicBoolean(false)
    private val peerEndpoints = ConcurrentHashMap<String, PeerEndpoint>()
    private val lastHelloReplyElapsed = ConcurrentHashMap<String, Long>()
    @Volatile private var lastHelloAnnounceElapsed = 0L
    @Volatile private var listenSocket: DatagramSocket? = null
    @Volatile private var listenThread: Thread? = null
    @Volatile private var activeWifiNetwork: Network? = null
    @Volatile private var lastWifiNetworkHandle: Long = -1L
    @Volatile private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var registeredAppContext: Context? = null

    private val ioScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> },
    )

    val activePeerCount: Int
        get() {
            pruneStalePeers()
            return peerEndpoints.size
        }

    val isListening: Boolean
        get() = running.get()

    @Synchronized
    fun start(context: Context) {
        val appContext = context.applicationContext
        val prefs = AppPreferences(appContext)
        if (!prefs.lanRelayEnabled || !prefs.isPaired || prefs.lanKey == null) {
            stop()
            return
        }
        ensureWifiMonitorRegistered(appContext)
        if (running.get() && listenThread?.isAlive == true) return
        running.set(true)
        val thread = Thread({
            listenLoop(appContext)
        }, "ChargeLink-LanRelay").apply {
            isDaemon = true
        }
        listenThread = thread
        thread.start()
        MonitorRuntime.recordLanState(active = true, peerCount = activePeerCount)
        announceHello(appContext, force = true)
    }

    @Synchronized
    fun stop() {
        running.set(false)
        listenThread = null
        val oldSocket = listenSocket
        listenSocket = null
        runCatching { oldSocket?.close() }
        unregisterWifiMonitorLocked()
        MonitorRuntime.recordLanState(active = false, peerCount = peerEndpoints.size)
    }

    fun clearPeers() {
        peerEndpoints.clear()
        lastHelloReplyElapsed.clear()
        lastHelloAnnounceElapsed = 0L
        MonitorRuntime.recordLanState(active = running.get(), peerCount = 0)
    }

    /**
     * Synchronizes local LAN state with the latest authoritative [RoomStatus]:
     * - Rotates and persists `lanKey` when changed, purging all cached peer IPs and re-announcing.
     * - Evicts cached IPs of any device no longer in the pairing room immediately.
     */
    fun onRoomStatusSynced(
        context: Context,
        preferences: AppPreferences,
        status: RoomStatus,
        allowStartListener: Boolean = true,
    ) {
        val appContext = context.applicationContext
        val incomingKey = status.lanKey?.takeIf { it.length >= 32 }
        val previousKey = preferences.lanKey
        val keyChanged = incomingKey != null && incomingKey != previousKey
        if (keyChanged) {
            preferences.lanKey = incomingKey
            clearPeers()
        } else {
            val activePeerIds = status.devices
                .asSequence()
                .map { it.id }
                .filter { it != preferences.deviceId }
                .toSet()
            val removedAny = peerEndpoints.keys.removeIf { it !in activePeerIds }
            if (removedAny) {
                lastHelloReplyElapsed.keys.removeIf { it !in activePeerIds }
                MonitorRuntime.recordLanState(active = running.get(), peerCount = activePeerCount)
            }
        }
        if (allowStartListener && preferences.lanRelayEnabled && preferences.monitorEnabled && preferences.lanKey != null) {
            if (!isListening) {
                start(appContext)
            } else if (keyChanged) {
                announceHello(appContext, force = true)
            }
        }
    }

    fun announceHello(context: Context, force: Boolean = false) {
        val appContext = context.applicationContext
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!force && nowElapsed - lastHelloAnnounceElapsed < HELLO_ANNOUNCE_COOLDOWN_MS) return
        val prefs = AppPreferences(appContext)
        val roomCode = prefs.roomCode ?: return
        val lanKey = prefs.lanKey ?: return
        if (!prefs.lanRelayEnabled || !prefs.monitorEnabled) return
        val localNetwork = resolveLocalLanNetwork(appContext) ?: return
        lastHelloAnnounceElapsed = nowElapsed

        val nowWall = System.currentTimeMillis()
        val packet = LanAlertPacket(
            kind = LanAlertPacketCodec.KIND_HELLO,
            sourceId = prefs.deviceId,
            sourceName = prefs.deviceName,
            batteryLevel = MonitorRuntime.lastKnownBattery?.level ?: 50,
            threshold = prefs.threshold,
            temperatureC = MonitorRuntime.lastKnownBattery?.temperatureC,
            sessionId = prefs.chargeSessionId,
            observedAt = nowWall,
            eventId = "",
            sentAtMs = nowWall,
        )
        val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, packet) ?: return
        ioScope.launch { sendDatagramBurst(localNetwork, bytes, repeats = 1) }
    }

    fun sendThresholdAlert(
        context: Context,
        preferences: AppPreferences,
        battery: BatterySnapshot,
        eventId: String,
        isTest: Boolean = eventId.startsWith("test-"),
    ): Job? {
        if (!preferences.lanRelayEnabled) return null
        val appContext = context.applicationContext
        val roomCode = preferences.roomCode ?: return null
        val lanKey = preferences.lanKey ?: return null
        val localNetwork = resolveLocalLanNetwork(appContext) ?: return null
        val revision = preferences.nextStatusRevision()
        val nowWall = System.currentTimeMillis()
        val packet = LanAlertPacket(
            kind = if (isTest) LanAlertPacketCodec.KIND_TEST else LanAlertPacketCodec.KIND_THRESHOLD,
            sourceId = preferences.deviceId,
            sourceName = preferences.deviceName,
            batteryLevel = battery.level,
            threshold = preferences.threshold,
            temperatureC = battery.temperatureC,
            sessionId = preferences.chargeSessionId,
            observedAt = revision,
            eventId = eventId,
            sentAtMs = nowWall,
        )
        val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, packet) ?: return null
        return ioScope.launch {
            val targets = sendDatagramBurst(localNetwork, bytes, repeats = 3)
            if (targets > 0) {
                MonitorRuntime.recordEvent(
                    "LAN_TX",
                    DiagnosticLevel.OK,
                    "${packet.kind} ${battery.level}% -> $targets target(s)",
                )
            }
        }
    }

    fun sendOverheatAlert(
        context: Context,
        preferences: AppPreferences,
        battery: BatterySnapshot,
        eventId: String,
    ): Job? {
        if (!preferences.lanRelayEnabled) return null
        val appContext = context.applicationContext
        val roomCode = preferences.roomCode ?: return null
        val lanKey = preferences.lanKey ?: return null
        val localNetwork = resolveLocalLanNetwork(appContext) ?: return null
        val revision = preferences.nextStatusRevision()
        val nowWall = System.currentTimeMillis()
        val packet = LanAlertPacket(
            kind = LanAlertPacketCodec.KIND_OVERHEAT,
            sourceId = preferences.deviceId,
            sourceName = preferences.deviceName,
            batteryLevel = battery.level,
            threshold = preferences.threshold,
            temperatureC = battery.temperatureC,
            sessionId = preferences.chargeSessionId,
            observedAt = revision,
            eventId = eventId,
            sentAtMs = nowWall,
        )
        val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, packet) ?: return null
        return ioScope.launch {
            sendDatagramBurst(localNetwork, bytes, repeats = 3)
        }
    }

    fun sendStopped(
        context: Context,
        preferences: AppPreferences,
        sessionId: String?,
        level: Int,
    ): Job? {
        if (!preferences.lanRelayEnabled) return null
        val appContext = context.applicationContext
        val roomCode = preferences.roomCode ?: return null
        val lanKey = preferences.lanKey ?: return null
        val localNetwork = resolveLocalLanNetwork(appContext) ?: return null
        val revision = preferences.nextStatusRevision()
        val nowWall = System.currentTimeMillis()
        val packet = LanAlertPacket(
            kind = LanAlertPacketCodec.KIND_STOPPED,
            sourceId = preferences.deviceId,
            sourceName = preferences.deviceName,
            batteryLevel = level,
            threshold = preferences.threshold,
            temperatureC = null,
            sessionId = sessionId,
            observedAt = revision,
            eventId = "",
            sentAtMs = nowWall,
        )
        val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, packet) ?: return null
        return ioScope.launch {
            sendDatagramBurst(localNetwork, bytes, repeats = 3)
        }
    }

    @Synchronized
    private fun ensureWifiMonitorRegistered(appContext: Context) {
        if (wifiCallback != null) return
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val handle = network.networkHandle
                val changed = lastWifiNetworkHandle != -1L && lastWifiNetworkHandle != handle
                activeWifiNetwork = network
                lastWifiNetworkHandle = handle
                if (changed) {
                    // Switched Wi-Fi networks: purge stale LAN IPs so we never unicast telemetry on a foreign LAN.
                    clearPeers()
                }
                if (running.get()) {
                    announceHello(appContext, force = true)
                }
            }

            override fun onLost(network: Network) {
                if (activeWifiNetwork == network) {
                    activeWifiNetwork = null
                    clearPeers()
                }
            }
        }
        val registered = runCatching {
            cm.registerNetworkCallback(request, cb)
            true
        }.getOrDefault(false)
        if (registered) {
            wifiCallback = cb
            registeredAppContext = appContext
        }
    }

    private fun unregisterWifiMonitorLocked() {
        val cb = wifiCallback ?: return
        val ctx = registeredAppContext
        wifiCallback = null
        registeredAppContext = null
        activeWifiNetwork = null
        if (ctx != null) {
            runCatching {
                ctx.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb)
            }
        }
    }

    private fun resolveLocalLanNetwork(appContext: Context): Network? {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return null
        val tracked = activeWifiNetwork
        if (tracked != null) {
            val caps = runCatching { cm.getNetworkCapabilities(tracked) }.getOrNull()
            if (caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            ) {
                return tracked
            }
            activeWifiNetwork = null
        }
        val active = cm.activeNetwork ?: return null
        val caps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull() ?: return null
        return if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        ) {
            active
        } else {
            null
        }
    }

    private fun isCurrentListenerThread(): Boolean = synchronized(this) {
        running.get() && listenThread === Thread.currentThread()
    }

    private fun listenLoop(appContext: Context) {
        val selfThread = Thread.currentThread()
        var socket: DatagramSocket? = null
        try {
            val boundSocket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(PORT))
            }
            val accepted = synchronized(this) {
                if (running.get() && listenThread === selfThread) {
                    listenSocket = boundSocket
                    true
                } else {
                    false
                }
            }
            if (!accepted) {
                runCatching { boundSocket.close() }
                return
            }
            socket = boundSocket
            val buffer = ByteArray(LanAlertPacketCodec.MAX_PACKET_BYTES + 64)
            while (isCurrentListenerThread() && !boundSocket.isClosed) {
                val datagram = DatagramPacket(buffer, buffer.size)
                boundSocket.receive(datagram)
                handleIncomingDatagram(appContext, datagram.address, buffer, datagram.length)
            }
        } catch (_: Throwable) {
            // Socket closed intentionally during stop() or port temporarily unavailable.
        } finally {
            runCatching { socket?.close() }
            synchronized(this) {
                if (listenThread === selfThread) {
                    if (listenSocket === socket) {
                        listenSocket = null
                    }
                    listenThread = null
                    running.set(false)
                    MonitorRuntime.recordLanState(active = false, peerCount = activePeerCount)
                }
            }
        }
    }

    private fun handleIncomingDatagram(
        appContext: Context,
        remoteAddr: InetAddress?,
        buffer: ByteArray,
        length: Int,
    ) {
        if (remoteAddr == null || length <= 0) return
        val prefs = AppPreferences(appContext)
        if (!prefs.lanRelayEnabled || !prefs.isPaired) return
        val roomCode = prefs.roomCode ?: return
        val lanKey = prefs.lanKey ?: return

        val packet = LanAlertPacketCodec.decodeAndVerify(
            rawBytes = buffer,
            length = length,
            expectedRoomCode = roomCode,
            lanKey = lanKey,
            selfDeviceId = prefs.deviceId,
            nowMs = System.currentTimeMillis(),
        ) ?: return

        val nowElapsed = SystemClock.elapsedRealtime()
        peerEndpoints[packet.sourceId] = PeerEndpoint(remoteAddr, nowElapsed)
        MonitorRuntime.recordLanState(active = running.get(), peerCount = activePeerCount)

        when (packet.kind) {
            LanAlertPacketCodec.KIND_HELLO -> {
                val prevReply = lastHelloReplyElapsed[packet.sourceId] ?: 0L
                if (nowElapsed - prevReply >= HELLO_REPLY_COOLDOWN_MS) {
                    lastHelloReplyElapsed[packet.sourceId] = nowElapsed
                    val localNet = resolveLocalLanNetwork(appContext) ?: return
                    val nowWall = System.currentTimeMillis()
                    val reply = LanAlertPacket(
                        kind = LanAlertPacketCodec.KIND_HELLO,
                        sourceId = prefs.deviceId,
                        sourceName = prefs.deviceName,
                        batteryLevel = MonitorRuntime.lastKnownBattery?.level ?: 50,
                        threshold = prefs.threshold,
                        temperatureC = MonitorRuntime.lastKnownBattery?.temperatureC,
                        sessionId = prefs.chargeSessionId,
                        observedAt = nowWall,
                        eventId = "",
                        sentAtMs = nowWall,
                    )
                    val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, reply) ?: return
                    ioScope.launch { sendUnicast(localNet, remoteAddr, bytes) }
                }
            }

            LanAlertPacketCodec.KIND_THRESHOLD,
            LanAlertPacketCodec.KIND_TEST,
            -> {
                val isTest = packet.kind == LanAlertPacketCodec.KIND_TEST
                val shown = RemoteAlertTracker.show(
                    context = appContext,
                    sourceId = packet.sourceId,
                    sourceName = packet.sourceName,
                    level = packet.batteryLevel,
                    threshold = packet.threshold,
                    sessionId = packet.sessionId,
                    revision = packet.observedAt,
                    eventId = packet.eventId,
                    // Timestamp freshness (+/-2 min) was already verified by LanAlertPacketCodec.
                    sentAt = 0L,
                    test = isTest,
                )
                if (shown) {
                    MonitorRuntime.recordEvent(
                        "LAN_RX",
                        DiagnosticLevel.OK,
                        "${if (isTest) "Test" else "${packet.batteryLevel}%"} from ${packet.sourceName}",
                    )
                    MonitorRuntime.requestUiRefresh()
                }
            }

            LanAlertPacketCodec.KIND_OVERHEAT -> {
                val shown = RemoteAlertTracker.showOverheat(
                    context = appContext,
                    sourceId = packet.sourceId,
                    sourceName = packet.sourceName,
                    level = packet.batteryLevel,
                    temperatureC = packet.temperatureC,
                    sessionId = packet.sessionId,
                    revision = packet.observedAt,
                    eventId = packet.eventId,
                )
                if (shown) {
                    MonitorRuntime.recordEvent(
                        "LAN_RX",
                        DiagnosticLevel.WARN,
                        "Overheat from ${packet.sourceName}",
                    )
                    MonitorRuntime.requestUiRefresh()
                }
            }

            LanAlertPacketCodec.KIND_STOPPED -> {
                val cancelled = RemoteAlertTracker.stopped(
                    context = appContext,
                    sourceId = packet.sourceId,
                    sessionId = packet.sessionId,
                    revision = packet.observedAt,
                )
                if (cancelled) {
                    MonitorRuntime.recordEvent("LAN_RX", DiagnosticLevel.INFO, "Unplugged ${packet.sourceName}")
                    MonitorRuntime.requestUiRefresh()
                }
            }
        }
    }

    private suspend fun sendDatagramBurst(localNetwork: Network, payload: ByteArray, repeats: Int): Int {
        val targets = collectTargetAddresses()
        if (targets.isEmpty()) return 0
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket().apply { broadcast = true }
            runCatching { localNetwork.bindSocket(socket) }
            repeat(repeats.coerceIn(1, 3)) { idx ->
                if (idx > 0) delay(if (idx == 1) 160L else 200L)
                for (addr in targets) {
                    runCatching {
                        socket.send(DatagramPacket(payload, payload.size, addr, PORT))
                    }
                }
            }
            targets.size
        } catch (_: Throwable) {
            0
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun sendUnicast(localNetwork: Network, addr: InetAddress, payload: ByteArray) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            runCatching { localNetwork.bindSocket(socket) }
            socket.send(DatagramPacket(payload, payload.size, addr, PORT))
        } catch (_: Throwable) {
            // Ignore transient Wi-Fi drop.
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun collectTargetAddresses(): List<InetAddress> {
        pruneStalePeers()
        val unique = LinkedHashMap<String, InetAddress>()
        // 1. Direct unicast to every discovered paired peer (penetrates Android screen-off broadcast filters).
        for (peer in peerEndpoints.values) {
            val host = peer.address.hostAddress ?: continue
            unique[host] = peer.address
        }
        // 2. Subnet-directed broadcasts for all active IPv4 LAN interfaces (e.g. 192.168.x.255).
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isPointToPoint) continue
                for (ifaceAddr in iface.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    val bcast = ifaceAddr.broadcast
                    if (addr is Inet4Address && bcast != null && !bcast.isLoopbackAddress) {
                        val key = bcast.hostAddress ?: continue
                        unique[key] = bcast
                    }
                }
            }
        }
        // 3. Fallback global LAN broadcast.
        runCatching {
            val global = InetAddress.getByName("255.255.255.255")
            unique["255.255.255.255"] = global
        }
        return unique.values.toList()
    }

    private fun pruneStalePeers() {
        val now = SystemClock.elapsedRealtime()
        peerEndpoints.entries.removeIf { (_, ep) -> now - ep.lastSeenElapsedMs > PEER_TTL_MS }
    }
}
