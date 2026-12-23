package my.fgestudio.chargelink.monitor

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.notifications.NotificationChannels
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import java.util.UUID

class BatteryMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val updates = Channel<Boolean>(Channel.CONFLATED)
    private val statusLock = Mutex()
    private val alertLock = Mutex()
    private lateinit var preferences: AppPreferences
    @Volatile private var lastSnapshot: BatterySnapshot? = null
    private var lastReportedLevel: Int? = null
    private var lastReportedCharging: Boolean? = null
    private var lastReportAt = 0L
    private var lastNotificationKey = ""
    private var reminderJob: Job? = null
    private var plugDebounceSyncJob: Job? = null
    private var reminderIntervalSnapshotMin = 1
    private var fastFallback = false
    private var modernBackend = false
    private var initialized = false
    private var connectivity: ConnectivityManager? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (preferences.pendingStoppedSessions.isNotEmpty() || lastSnapshot?.charging == true) {
                updates.trySend(true)
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val action = intent.action
            if (action == Intent.ACTION_POWER_CONNECTED) {
                MonitorRuntime.disconnectedGuardUntilMs = 0L
            }
            val stopping = action == Intent.ACTION_POWER_DISCONNECTED || action == Intent.ACTION_SHUTDOWN
            if (stopping) {
                // Guard against stale sticky ACTION_BATTERY_CHANGED broadcasts still carrying plugged!=0
                // right after a wall switch or charger is turned off.
                MonitorRuntime.disconnectedGuardUntilMs = nowElapsed + DISCONNECT_GUARD_MS
            }
            val current = BatteryReader.read(context, intent.takeIf { action == Intent.ACTION_BATTERY_CHANGED })
            val effective = if (stopping || MonitorRuntime.isInDisconnectGuard()) {
                current.copy(charging = false)
            } else {
                current
            }
            handleBattery(effective, forceSync = stopping || action == Intent.ACTION_POWER_CONNECTED)
        }
    }

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        if (!preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) {
            stopSelf()
            return
        }
        val startedForeground = runCatching {
            startInForeground(BatteryReader.read(this))
        }.isSuccess
        if (!startedForeground) {
            // Android 12-16 may block background FGS restart after process death; fail cleanly without crashing.
            stopSelf()
            return
        }
        initialized = true
        MonitorRuntime.running = true
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(batteryReceiver, filter)
        }
        connectivity = getSystemService(ConnectivityManager::class.java)
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        scope.launch { reportUpdates() }
        scope.launch {
            while (isActive) {
                val raw = BatteryReader.read(this@BatteryMonitorService)
                val guarded = if (MonitorRuntime.isInDisconnectGuard()) raw.copy(charging = false) else raw
                handleBattery(guarded)
                pollRemoteThresholds()
                delay(
                    when {
                        !BuildConfig.FIREBASE_CONFIGURED -> DIRECT_POLL_INTERVAL_MS
                        fastFallback -> FALLBACK_POLL_INTERVAL_MS
                        modernBackend -> IDLE_POLL_INTERVAL_MS
                        else -> LEGACY_IDLE_POLL_INTERVAL_MS
                    },
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!initialized || !preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) {
            stopSelf()
            return START_NOT_STICKY
        }
        val forceSync = intent?.action == ACTION_REFRESH_CONFIG || intent == null
        val raw = BatteryReader.read(this)
        val guarded = if (MonitorRuntime.isInDisconnectGuard()) raw.copy(charging = false) else raw
        handleBattery(guarded, forceSync = forceSync)
        return START_STICKY
    }

    override fun onDestroy() {
        MonitorRuntime.running = false
        if (initialized) {
            runCatching { unregisterReceiver(batteryReceiver) }
            runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        }
        plugDebounceSyncJob?.cancel()
        reminderJob?.cancel()
        updates.close()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleBattery(snapshot: BatterySnapshot, forceSync: Boolean = false) {
        val wasCharging = lastSnapshot?.charging == true
        val newlyConnected = !wasCharging && snapshot.charging
        lastSnapshot = snapshot
        if (snapshot.charging) {
            if (preferences.chargeSessionId == null) {
                preferences.chargeSessionId = UUID.randomUUID().toString()
            }
        } else {
            plugDebounceSyncJob?.cancel()
            plugDebounceSyncJob = null
            reminderJob?.cancel()
            reminderJob = null
            if (preferences.chargeSessionId != null) {
                preferences.endChargingSession()
            }
        }

        val notificationKey = "${snapshot.level}:${snapshot.charging}:${preferences.threshold}"
        if (notificationKey != lastNotificationKey) {
            lastNotificationKey = notificationKey
            getSystemService(NotificationManager::class.java)
                .notify(MONITOR_NOTIFICATION_ID, monitorNotification(snapshot))
        }

        // If newly connected while already >= threshold, debounce cloud KV status write by 4s
        // so wall-switch / GaN charger capacitor flickers never publish a transient charging=true state.
        if (newlyConnected && snapshot.level >= preferences.threshold) {
            plugDebounceSyncJob?.cancel()
            plugDebounceSyncJob = scope.launch {
                delay(PLUG_IN_DEBOUNCE_MS)
                val stable = BatteryReader.read(this@BatteryMonitorService)
                if (stable.charging && lastSnapshot?.charging == true && !MonitorRuntime.isInDisconnectGuard()) {
                    updates.trySend(true)
                }
            }
        } else {
            val shouldSync = BatteryReportPolicy.shouldReport(
                currentLevel = snapshot.level,
                currentCharging = snapshot.charging,
                threshold = preferences.threshold,
                lastReportedLevel = lastReportedLevel,
                lastReportedCharging = lastReportedCharging,
                lastReportAtMs = lastReportAt,
                nowMs = System.currentTimeMillis(),
                hasPendingStops = preferences.pendingStoppedSessions.isNotEmpty(),
                forceSync = forceSync || (wasCharging && !snapshot.charging),
            )
            if (shouldSync) {
                updates.trySend(forceSync)
            }
        }
        updateReminderLoop(snapshot, newlyConnected = newlyConnected)
    }

    private suspend fun reportUpdates() {
        for (ignored in updates) {
            if (!preferences.isPaired || !preferences.isBackendConfigured) continue
            for (attempt in 0..2) {
                val (result, sentSnapshot) = statusLock.withLock {
                    val snapshot = lastSnapshot ?: BatteryReader.read(this@BatteryMonitorService)
                    val stopped = preferences.pendingStoppedSessions
                    val response = withBoundedWakeLock(
                        active = stopped.isNotEmpty() || snapshot.charging,
                        tag = "ChargeLink:StatusSync",
                    ) {
                        BackendClient.from(preferences).updateDevice(
                            preferences = preferences,
                            battery = snapshot,
                            stoppedSessions = stopped,
                        )
                    }
                    Pair(response, snapshot)
                }
                if (result is ApiResult.Success) {
                    lastReportAt = System.currentTimeMillis()
                    lastReportedLevel = sentSnapshot.level
                    lastReportedCharging = sentSnapshot.charging
                    if (lastSnapshot != sentSnapshot || preferences.pendingStoppedSessions.isNotEmpty()) {
                        updates.trySend(true)
                    }
                    break
                }
                if (attempt < 2) {
                    // Break backoff early if a new urgent unplug arrived while retrying.
                    val backoffMs = if (attempt == 0) 3_000L else 8_000L
                    val startedWait = SystemClock.elapsedRealtime()
                    while (SystemClock.elapsedRealtime() - startedWait < backoffMs) {
                        if (preferences.pendingStoppedSessions.isNotEmpty() && sentSnapshot.charging) break
                        delay(500L)
                    }
                }
            }
        }
    }

    private fun updateReminderLoop(snapshot: BatterySnapshot, newlyConnected: Boolean) {
        if (!snapshot.charging || snapshot.level < preferences.threshold || !preferences.isPaired || !preferences.isBackendConfigured) {
            reminderJob?.cancel()
            reminderJob = null
            return
        }
        val desiredInterval = preferences.reminderIntervalMinutes
        if (reminderJob?.isActive == true && reminderIntervalSnapshotMin == desiredInterval) return

        reminderJob?.cancel()
        reminderIntervalSnapshotMin = desiredInterval
        val session = preferences.chargeSessionId ?: return
        reminderJob = scope.launch {
            if (newlyConnected) {
                delay(PLUG_IN_DEBOUNCE_MS)
            }
            while (isActive) {
                val intervalMs = preferences.reminderIntervalMinutes * 60_000L
                val startedAt = SystemClock.elapsedRealtime()
                var keepGoing = true
                alertLock.withLock {
                    val current = BatteryReader.read(this@BatteryMonitorService)
                    val isStillStableCharging = current.charging &&
                        lastSnapshot?.charging == true &&
                        !MonitorRuntime.isInDisconnectGuard()
                    if (
                        !isStillStableCharging ||
                        current.level < preferences.threshold ||
                        !preferences.isPaired ||
                        !preferences.isBackendConfigured ||
                        preferences.chargeSessionId != session
                    ) {
                        keepGoing = false
                        return@withLock
                    }
                    withBoundedWakeLock(active = true, tag = "ChargeLink:ThresholdAlert") {
                        val eventId = "$session:${System.currentTimeMillis()}"
                        val res = BackendClient.from(preferences).sendThresholdAlert(preferences, current, eventId)
                        if (res is ApiResult.Success) {
                            lastReportAt = System.currentTimeMillis()
                            lastReportedLevel = current.level
                            lastReportedCharging = current.charging
                        }
                    }
                }
                if (!keepGoing) break
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                val waitMs = (intervalMs - elapsed).coerceAtLeast(15_000L)
                delay(waitMs)
            }
        }
    }

    private suspend fun pollRemoteThresholds() {
        if (!preferences.isPaired || !preferences.isBackendConfigured) {
            RemoteAlertTracker.clear(this)
            fastFallback = false
            return
        }
        val result = BackendClient.from(preferences).roomStatus(preferences)
        if (result !is ApiResult.Success) return
        modernBackend = result.value.protocolVersion >= 2
        fastFallback = false

        // 1. Direct-poll alerts from Worker (works without Firebase / google-services.json, including test alerts!)
        val deliveredSourceIds = mutableSetOf<String>()
        result.value.activeAlerts.forEach { alert ->
            if (alert.sourceDeviceId == preferences.deviceId) return@forEach
            deliveredSourceIds += alert.sourceDeviceId
            RemoteAlertTracker.show(
                context = this,
                sourceId = alert.sourceDeviceId,
                sourceName = alert.sourceDeviceName,
                level = alert.batteryLevel,
                threshold = alert.threshold,
                sessionId = alert.sessionId,
                revision = alert.observedAt,
                eventId = alert.eventId,
                sentAt = alert.createdAt,
                test = alert.testAlert,
            )
        }

        // 2. Reconcile charging state & clear notifications immediately upon unplug
        result.value.devices.filter { it.id != preferences.deviceId }.forEach { device ->
            if (!device.charging) {
                RemoteAlertTracker.stopped(this, device.id, device.sessionId, device.observedAt)
            } else if (device.batteryLevel >= device.threshold) {
                if (device.id in deliveredSourceIds || RemoteAlertTracker.hasRecentThresholdPush(device.id)) return@forEach
                val age = result.value.serverNow - device.lastSeen
                if (age in 0..REMOTE_STATUS_MAX_AGE_MS) {
                    fastFallback = true
                    RemoteAlertTracker.show(
                        context = this,
                        sourceId = device.id,
                        sourceName = device.name,
                        level = device.batteryLevel,
                        threshold = device.threshold,
                        sessionId = device.sessionId,
                        revision = device.observedAt,
                        eventId = "fallback:${device.observedAt}",
                        sentAt = System.currentTimeMillis(),
                        isFallback = true,
                    )
                }
            }
        }
    }

    private suspend fun <T> withBoundedWakeLock(active: Boolean, tag: String, block: suspend () -> T): T {
        if (!active) return block()
        val pm = getSystemService(PowerManager::class.java)
        val wakeLock = runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)?.apply {
                setReferenceCounted(false)
                acquire(WAKELOCK_TIMEOUT_MS)
            }
        }.getOrNull()
        return try {
            block()
        } finally {
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
        }
    }

    private fun startInForeground(snapshot: BatterySnapshot) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                MONITOR_NOTIFICATION_ID,
                monitorNotification(snapshot),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(MONITOR_NOTIFICATION_ID, monitorNotification(snapshot))
        }
    }

    private fun monitorNotification(snapshot: BatterySnapshot): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stateText = if (snapshot.charging) {
            getString(R.string.monitor_notif_state_charging)
        } else {
            getString(R.string.monitor_notif_state_standby)
        }
        return NotificationCompat.Builder(this, NotificationChannels.MONITOR)
            .setSmallIcon(R.drawable.ic_charge_notification)
            .setContentTitle(getString(R.string.monitor_notif_title, stateText))
            .setContentText(getString(R.string.monitor_notif_body, snapshot.level, preferences.threshold))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val ACTION_REFRESH_CONFIG = "my.fgestudio.chargelink.ACTION_REFRESH_CONFIG"
        private const val MONITOR_NOTIFICATION_ID = 101
        private const val DISCONNECT_GUARD_MS = 2_500L
        private const val PLUG_IN_DEBOUNCE_MS = 4_000L
        private const val DIRECT_POLL_INTERVAL_MS = 20_000L
        private const val FALLBACK_POLL_INTERVAL_MS = 60_000L
        private const val IDLE_POLL_INTERVAL_MS = 15 * 60_000L
        private const val LEGACY_IDLE_POLL_INTERVAL_MS = 5 * 60_000L
        private const val REMOTE_STATUS_MAX_AGE_MS = 180_000L
        private const val WAKELOCK_TIMEOUT_MS = 20_000L
    }
}
