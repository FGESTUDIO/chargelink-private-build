package my.fgestudio.chargelink.monitor

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.notifications.ChargeAlertNotifier
import my.fgestudio.chargelink.notifications.NotificationChannels
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class BatteryMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val alertInFlight = AtomicBoolean(false)
    private lateinit var preferences: AppPreferences
    private val backend = BackendClient()
    @Volatile
    private var lastReportedSnapshot: BatterySnapshot? = null
    @Volatile
    private var lastSuccessfulReportAt = 0L
    @Volatile
    private var lastReportAttemptAt = 0L
    private var statusJob: Job? = null
    private var reminderJob: Job? = null
    private var monitorLoopJob: Job? = null
    private var remoteAlertJob: Job? = null
    private val activeCloudAlertIds = mutableSetOf<Int>()

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                handleBattery(BatteryReader.read(context, intent))
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        startInForeground(BatteryReader.read(this))
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(batteryReceiver, filter)
        }
        ensureMonitorLoop()
        ensureRemoteAlertLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!preferences.monitorEnabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        handleBattery(BatteryReader.read(this))
        ensureMonitorLoop()
        ensureRemoteAlertLoop()
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(batteryReceiver) }
        preferences.monitorHeartbeatAt = 0L
        monitorLoopJob?.cancel()
        remoteAlertJob?.cancel()
        reminderJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @Synchronized
    private fun handleBattery(snapshot: BatterySnapshot) {
        val now = System.currentTimeMillis()
        preferences.monitorHeartbeatAt = now
        updateForegroundNotification(snapshot)

        if (snapshot.charging) {
            if (preferences.chargeSessionId == null) {
                preferences.chargeSessionId = UUID.randomUUID().toString()
                preferences.alertSentForSession = false
            }
        } else {
            preferences.chargeSessionId = null
            preferences.alertSentForSession = false
            alertInFlight.set(false)
            reminderJob?.cancel()
            reminderJob = null
        }

        val reportDue = lastReportedSnapshot != snapshot ||
            now - lastSuccessfulReportAt >= STATUS_HEARTBEAT_INTERVAL_MS
        val retryReady = now - lastReportAttemptAt >= STATUS_RETRY_INTERVAL_MS
        if (preferences.isPaired && reportDue && retryReady && statusJob?.isActive != true) {
            lastReportAttemptAt = now
            statusJob = scope.launch {
                when (backend.updateDevice(preferences, battery = snapshot)) {
                    is ApiResult.Success -> {
                        lastReportedSnapshot = snapshot
                        lastSuccessfulReportAt = System.currentTimeMillis()
                    }
                    is ApiResult.Error -> Unit
                }
            }
        }

        updateReminderLoop(snapshot)
    }

    private fun ensureMonitorLoop() {
        if (monitorLoopJob?.isActive == true) return
        monitorLoopJob = scope.launch {
            while (isActive) {
                handleBattery(BatteryReader.read(this@BatteryMonitorService))
                delay(MONITOR_POLL_INTERVAL_MS)
            }
        }
    }

    private fun ensureRemoteAlertLoop() {
        if (remoteAlertJob?.isActive == true) return
        remoteAlertJob = scope.launch {
            while (isActive) {
                pollRemoteThresholds()
                delay(REMOTE_ALERT_POLL_INTERVAL_MS)
            }
        }
    }

    private suspend fun pollRemoteThresholds() {
        if (!preferences.isPaired) {
            clearCloudAlerts()
            return
        }

        when (val result = backend.roomStatus(preferences)) {
            is ApiResult.Error -> Unit
            is ApiResult.Success -> {
                val now = System.currentTimeMillis()
                val alertsNow = mutableSetOf<Int>()
                result.value.devices
                    .asSequence()
                    .filter { it.id != preferences.deviceId }
                    .filter { now - it.lastSeen <= REMOTE_STATUS_MAX_AGE_MS }
                    .filter { it.charging && it.batteryLevel >= it.threshold }
                    .forEach { device ->
                        val notificationId = ChargeAlertNotifier.cloudFallbackId(device.id)
                        alertsNow += notificationId
                        ChargeAlertNotifier.show(
                            context = this,
                            title = "${device.name} 已充到 ${device.batteryLevel}%",
                            body = "已达到 ${device.threshold}% 提醒阈值，请记得拔掉充电器。",
                            notificationId = notificationId,
                        )
                    }

                (activeCloudAlertIds - alertsNow).forEach { notificationId ->
                    ChargeAlertNotifier.cancel(this, notificationId)
                }
                activeCloudAlertIds.clear()
                activeCloudAlertIds += alertsNow
            }
        }
    }

    private fun clearCloudAlerts() {
        activeCloudAlertIds.forEach { notificationId ->
            ChargeAlertNotifier.cancel(this, notificationId)
        }
        activeCloudAlertIds.clear()
    }

    private fun updateReminderLoop(snapshot: BatterySnapshot) {
        val shouldRemind = snapshot.charging &&
            snapshot.level >= preferences.threshold &&
            preferences.isPaired

        if (!shouldRemind) {
            reminderJob?.cancel()
            reminderJob = null
            return
        }
        if (reminderJob?.isActive == true) return

        val session = preferences.chargeSessionId ?: UUID.randomUUID().toString().also {
            preferences.chargeSessionId = it
        }
        reminderJob = scope.launch {
            while (isActive) {
                val current = BatteryReader.read(this@BatteryMonitorService)
                if (
                    !current.charging ||
                    current.level < preferences.threshold ||
                    !preferences.isPaired
                ) {
                    break
                }

                if (alertInFlight.compareAndSet(false, true)) {
                    try {
                        val eventId = "$session:${System.currentTimeMillis()}"
                        backend.sendThresholdAlert(preferences, current, eventId)
                    } finally {
                        alertInFlight.set(false)
                    }
                }
                delay(REMINDER_INTERVAL_MS)
            }
        }
    }

    private fun startInForeground(snapshot: BatterySnapshot) {
        val notification = monitorNotification(snapshot)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                MONITOR_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(MONITOR_NOTIFICATION_ID, notification)
        }
    }

    private fun updateForegroundNotification(snapshot: BatterySnapshot) {
        val manager = getSystemService(android.app.NotificationManager::class.java)
        manager.notify(MONITOR_NOTIFICATION_ID, monitorNotification(snapshot))
    }

    private fun monitorNotification(snapshot: BatterySnapshot): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val state = if (snapshot.charging) "正在充电" else "等待充电"
        return NotificationCompat.Builder(this, NotificationChannels.MONITOR)
            .setSmallIcon(R.drawable.ic_charge_notification)
            .setContentTitle("充电互联正在监测")
            .setContentText("$state · ${snapshot.level}% · ${preferences.threshold}% 时提醒其他设备")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        private const val MONITOR_NOTIFICATION_ID = 101
        private const val MONITOR_POLL_INTERVAL_MS = 20_000L
        private const val STATUS_RETRY_INTERVAL_MS = 60_000L
        private const val STATUS_HEARTBEAT_INTERVAL_MS = 10 * 60_000L
        private const val REMINDER_INTERVAL_MS = 60_000L
        private const val REMOTE_ALERT_POLL_INTERVAL_MS = 60_000L
        private const val REMOTE_STATUS_MAX_AGE_MS = 15 * 60_000L
    }
}
