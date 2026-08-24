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
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.notifications.NotificationChannels
import java.util.UUID

class BatteryMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var preferences: AppPreferences
    private val backend = BackendClient()
    private var lastSnapshot: BatterySnapshot? = null
    private var statusJob: Job? = null
    private var alertRetryJob: Job? = null
    private var tokenRefreshJob: Job? = null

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
        tokenRefreshJob = scope.launch {
            while (isActive) {
                PushTokenRegistrar.refresh(this@BatteryMonitorService)
                delay(TOKEN_REFRESH_INTERVAL_MS)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!preferences.monitorEnabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        handleBattery(BatteryReader.read(this))
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(batteryReceiver) }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleBattery(snapshot: BatterySnapshot) {
        updateForegroundNotification(snapshot)

        if (snapshot.charging) {
            if (preferences.chargeSessionId == null) {
                preferences.chargeSessionId = UUID.randomUUID().toString()
                preferences.alertSentForSession = false
            }
        } else {
            preferences.chargeSessionId = null
            preferences.alertSentForSession = false
            alertRetryJob?.cancel()
            alertRetryJob = null
        }

        val shouldReport = lastSnapshot != snapshot
        lastSnapshot = snapshot
        if (preferences.isPaired && shouldReport) {
            statusJob?.cancel()
            statusJob = scope.launch {
                backend.updateDevice(preferences, battery = snapshot)
            }
        }

        if (
            snapshot.charging &&
            snapshot.level >= preferences.threshold &&
            preferences.isPaired &&
            !preferences.alertSentForSession
        ) startAlertRetryLoop()
    }

    private fun startAlertRetryLoop() {
        if (alertRetryJob?.isActive == true) return
        alertRetryJob = scope.launch {
            try {
                while (isActive && preferences.monitorEnabled && preferences.isPaired) {
                    val current = BatteryReader.read(this@BatteryMonitorService)
                    if (!current.charging || current.level < preferences.threshold) break
                    if (preferences.alertSentForSession) break

                    val session = preferences.chargeSessionId ?: UUID.randomUUID().toString().also {
                        preferences.chargeSessionId = it
                    }
                    val attemptId = "$session-${UUID.randomUUID()}"
                    when (backend.sendThresholdAlert(preferences, current, attemptId)) {
                        is ApiResult.Success -> {
                            preferences.alertSentForSession = true
                            break
                        }
                        is ApiResult.Error -> delay(ALERT_RETRY_INTERVAL_MS)
                    }
                }
            } finally {
                alertRetryJob = null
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
        private const val ALERT_RETRY_INTERVAL_MS = 60_000L
        private const val TOKEN_REFRESH_INTERVAL_MS = 15 * 60_000L
    }
}
