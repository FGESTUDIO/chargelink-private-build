package my.fgestudio.chargelink.monitor

import android.app.Notification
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
    private val updates = Channel<Unit>(Channel.CONFLATED)
    private val requests = Mutex()
    private lateinit var preferences: AppPreferences
    private val backend = BackendClient()
    private var lastSnapshot: BatterySnapshot? = null
    private var lastReportAt = 0L
    private var lastNotificationKey = ""
    private var reminderJob: Job? = null
    private var fastFallback = false
    private var modernBackend = false
    private var connectivity: ConnectivityManager? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updates.trySend(Unit)
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val current = BatteryReader.read(context, intent.takeIf { it.action == Intent.ACTION_BATTERY_CHANGED })
            val stopping = intent.action == Intent.ACTION_POWER_DISCONNECTED || intent.action == Intent.ACTION_SHUTDOWN
            handleBattery(if (stopping) current.copy(charging = false) else current)
        }
    }

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        startInForeground(BatteryReader.read(this))
        MonitorRuntime.running = true
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION") registerReceiver(batteryReceiver, filter)
        }
        connectivity = getSystemService(ConnectivityManager::class.java)
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        scope.launch { reportUpdates() }
        scope.launch {
            while (isActive) {
                // Broadcasts drive local changes; this is only a slow recovery/fallback check.
                handleBattery(BatteryReader.read(this@BatteryMonitorService))
                pollRemoteThresholds()
                delay(if (fastFallback) REMINDER_INTERVAL_MS else if (modernBackend) IDLE_INTERVAL_MS else LEGACY_IDLE_INTERVAL_MS)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!preferences.monitorEnabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        handleBattery(BatteryReader.read(this))
        updates.trySend(Unit)
        return START_STICKY
    }

    override fun onDestroy() {
        MonitorRuntime.running = false
        runCatching { unregisterReceiver(batteryReceiver) }
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        reminderJob?.cancel()
        updates.close()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleBattery(snapshot: BatterySnapshot) {
        val changed = lastSnapshot != snapshot
        lastSnapshot = snapshot
        if (snapshot.charging) {
            if (preferences.chargeSessionId == null) preferences.chargeSessionId = UUID.randomUUID().toString()
        } else if (preferences.chargeSessionId != null) {
            preferences.endChargingSession()
        }
        val notificationKey = "${snapshot.level}:${snapshot.charging}:${preferences.threshold}"
        if (notificationKey != lastNotificationKey) {
            lastNotificationKey = notificationKey
            getSystemService(android.app.NotificationManager::class.java).notify(MONITOR_NOTIFICATION_ID, monitorNotification(snapshot))
        }
        if (changed || System.currentTimeMillis() - lastReportAt >= IDLE_INTERVAL_MS || preferences.pendingStoppedSessions.isNotEmpty()) {
            updates.trySend(Unit)
        }
        updateReminderLoop(snapshot)
    }

    private suspend fun reportUpdates() {
        for (ignored in updates) {
            if (!preferences.isPaired) continue
            // Never discard unplugging behind a rate limit or an old in-flight report.
            for (attempt in 0..2) {
                val snapshot = lastSnapshot ?: BatteryReader.read(this)
                val stopped = preferences.pendingStoppedSessions
                val result = requests.withLock {
                    backend.updateDevice(preferences, battery = lastSnapshot ?: snapshot)
                }
                if (result is ApiResult.Success) {
                    lastReportAt = System.currentTimeMillis()
                    preferences.acknowledgeStops(stopped)
                    if (lastSnapshot != snapshot) updates.trySend(Unit)
                    break
                }
                if (attempt < 2) delay(if (attempt == 0) 5_000L else 15_000L)
            }
        }
    }

    private fun updateReminderLoop(snapshot: BatterySnapshot) {
        if (!snapshot.charging || snapshot.level < preferences.threshold || !preferences.isPaired) {
            reminderJob?.cancel()
            reminderJob = null
            return
        }
        if (reminderJob?.isActive == true) return
        val session = preferences.chargeSessionId ?: return
        reminderJob = scope.launch {
            while (isActive) {
                requests.withLock {
                    val current = BatteryReader.read(this@BatteryMonitorService)
                    if (!current.charging || current.level < preferences.threshold || !preferences.isPaired || preferences.chargeSessionId != session) return@launch
                    backend.sendThresholdAlert(preferences, current, "$session:${System.currentTimeMillis()}")
                }
                delay(REMINDER_INTERVAL_MS)
            }
        }
    }

    private suspend fun pollRemoteThresholds() {
        if (!preferences.isPaired) {
            RemoteAlertTracker.clear(this)
            fastFallback = false
            return
        }
        if (RemoteAlertTracker.hasRecentThresholdPush()) return
        val result = backend.roomStatus(preferences)
        if (result !is ApiResult.Success) return
        modernBackend = result.value.protocolVersion >= 2
        fastFallback = false
        result.value.devices.filter { it.id != preferences.deviceId }.forEach { device ->
            if (!device.charging) {
                RemoteAlertTracker.stopped(this, device.id, device.sessionId, device.observedAt)
            } else if (device.batteryLevel >= device.threshold) {
                val age = result.value.serverNow - device.lastSeen
                if (age in 0..REMOTE_STATUS_MAX_AGE_MS) {
                    fastFallback = true
                    RemoteAlertTracker.show(
                        this, device.id, device.name, device.batteryLevel, device.threshold,
                        device.sessionId, device.observedAt, "fallback:${device.observedAt}", System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    private fun startInForeground(snapshot: BatterySnapshot) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(MONITOR_NOTIFICATION_ID, monitorNotification(snapshot), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(MONITOR_NOTIFICATION_ID, monitorNotification(snapshot))
        }
    }

    private fun monitorNotification(snapshot: BatterySnapshot): Notification {
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val state = if (snapshot.charging) "正在充电" else "省电待机"
        return NotificationCompat.Builder(this, NotificationChannels.MONITOR)
            .setSmallIcon(R.drawable.ic_charge_notification)
            .setContentTitle("充电互联 · $state")
            .setContentText("${snapshot.level}% · ${preferences.threshold}% 时提醒另一台设备")
            .setContentIntent(openApp).setOngoing(true).setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        private const val MONITOR_NOTIFICATION_ID = 101
        private const val REMINDER_INTERVAL_MS = 60_000L
        private const val IDLE_INTERVAL_MS = 15 * 60_000L
        private const val LEGACY_IDLE_INTERVAL_MS = 5 * 60_000L
        private const val REMOTE_STATUS_MAX_AGE_MS = 90_000L
    }
}

