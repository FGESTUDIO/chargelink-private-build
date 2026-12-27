package my.fgestudio.chargelink.monitor

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import my.fgestudio.chargelink.notifications.RoomAlertReconciler
import java.util.UUID

/**
 * Doze-safe AlarmManager target that wakes polling and threshold checks without ever calling
 * PendingIntent.getForegroundService() from the background (avoiding Android 12-16
 * ForegroundServiceStartNotAllowedException and ForegroundServiceDidNotStartInTimeException).
 *
 * - If [BatteryMonitorService] is running, dispatches ACTION_WAKE_POLL via normal startService().
 * - If the OEM killed the service process, runs a bounded goAsync() poll & due-reminder check
 *   directly under a short WakeLock + WifiLock and reschedules the next alarm so alerts stay alive.
 */
class WatchdogAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val preferences = AppPreferences(appContext)
        if (!preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) {
            cancel(appContext)
            return
        }

        if (MonitorRuntime.running) {
            val pm = appContext.getSystemService(PowerManager::class.java)
            runCatching {
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChargeLink:WatchdogHandoff")?.apply {
                    setReferenceCounted(false)
                    acquire(4_000L)
                }
            }
            val wakeIntent = Intent(appContext, BatteryMonitorService::class.java).apply {
                action = BatteryMonitorService.ACTION_WAKE_POLL
            }
            val delivered = runCatching { appContext.startService(wakeIntent) != null }.getOrDefault(false)
            if (delivered) return
        }

        val pendingResult = goAsync()
        receiverScope.launch {
            val pm = appContext.getSystemService(PowerManager::class.java)
            val wakeLock = runCatching {
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChargeLink:WatchdogRx")?.apply {
                    setReferenceCounted(false)
                    acquire(18_000L)
                }
            }.getOrNull()
            val wifiManager = appContext.getSystemService(WifiManager::class.java)
            val wifiLock = runCatching {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiManager?.createWifiLock(mode, "ChargeLink:WatchdogWifi")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
            try {
                val raw = BatteryReader.read(appContext)
                val battery = if (MonitorRuntime.isInDisconnectGuard()) raw.copy(charging = false) else raw
                if (battery.charging && preferences.chargeSessionId == null) {
                    preferences.chargeSessionId = UUID.randomUUID().toString()
                } else if (!battery.charging && preferences.chargeSessionId != null) {
                    preferences.endChargingSession()
                }

                val client = BackendClient.from(preferences, requestTimeoutMs = 7_000)
                if (battery.charging && battery.level >= preferences.threshold) {
                    val session = preferences.chargeSessionId ?: UUID.randomUUID().also {
                        preferences.chargeSessionId = it.toString()
                    }.toString()
                    when (val res = client.sendThresholdAlert(preferences, battery, "$session:${System.currentTimeMillis()}")) {
                        is ApiResult.Success -> MonitorRuntime.recordUploadSuccess(battery.level, battery.charging)
                        is ApiResult.Error -> MonitorRuntime.recordUploadError(res.code ?: res.message)
                    }
                } else if (preferences.pendingStoppedSessions.isNotEmpty() || battery.charging) {
                    when (val res = client.updateDevice(preferences, battery = battery)) {
                        is ApiResult.Success -> MonitorRuntime.recordUploadSuccess(battery.level, battery.charging)
                        is ApiResult.Error -> MonitorRuntime.recordUploadError(res.code ?: res.message)
                    }
                }

                var fastFallback = false
                when (val status = client.roomStatus(preferences)) {
                    is ApiResult.Success -> {
                        preferences.roomCode?.let { MonitorRuntime.publishRoomStatus(it, status.value) }
                        val reconciled = RoomAlertReconciler.reconcile(appContext, preferences, status.value)
                        fastFallback = reconciled.hasActiveThresholdPeer
                    }
                    is ApiResult.Error -> {
                        MonitorRuntime.recordPollError(status.code ?: status.message)
                        if (status.httpStatus == 401 && status.code == "UNAUTHORIZED") {
                            preferences.leaveRoom()
                            MonitorRuntime.clearRoomStatus()
                            RemoteAlertTracker.clear(appContext)
                            cancel(appContext)
                            return@launch
                        }
                    }
                }

                val nextIntervalMs = when {
                    !BuildConfig.FIREBASE_CONFIGURED -> BatteryMonitorService.DIRECT_WATCHDOG_MS
                    battery.charging || fastFallback -> BatteryMonitorService.CHARGING_WATCHDOG_MS
                    else -> BatteryMonitorService.IDLE_WATCHDOG_MS
                }
                schedule(appContext, nextIntervalMs)

                // If the OEM killed BatteryMonitorService while we hold battery-optimization exemption,
                // Android 12+ permits reviving the foreground service from the background.
                val ignoringOpt = runCatching {
                    pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true
                }.getOrDefault(false)
                if (!MonitorRuntime.running && ignoringOpt) {
                    runCatching { MonitorController.start(appContext) }
                }
            } finally {
                runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val REQUEST_CODE = 203
        private const val SHOW_APP_REQUEST_CODE = 204
        private const val ACTION_WATCHDOG = "my.fgestudio.chargelink.ACTION_WATCHDOG_ALARM"
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun canUseExactAlarm(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
            val alarmManager = context.applicationContext.getSystemService(AlarmManager::class.java) ?: return false
            return runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        }

        fun schedule(context: Context, intervalMs: Long) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
            val clampedInterval = intervalMs.coerceAtLeast(15_000L)
            val triggerElapsed = SystemClock.elapsedRealtime() + clampedInterval
            val pi = pendingIntent(appContext)
            val preferences = AppPreferences(appContext)
            val exactPermitted = canUseExactAlarm(appContext)

            // On Honor MagicOS / Huawei EMUI / Xiaomi HyperOS, PowerGenie defers setExactAndAllowWhileIdle
            // during screen-off, whereas setAlarmClock() holds a system-level Doze & network exemption.
            if (preferences.aggressiveWakeEnabled && exactPermitted) {
                val triggerWallMs = System.currentTimeMillis() + clampedInterval
                val info = AlarmManager.AlarmClockInfo(triggerWallMs, showAppPendingIntent(appContext))
                val scheduledClock = runCatching { alarmManager.setAlarmClock(info, pi) }.isSuccess
                if (scheduledClock) {
                    MonitorRuntime.recordWakeEngine("ALARM_CLOCK")
                    return
                }
            }

            if (exactPermitted) {
                val scheduledExact = runCatching {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerElapsed,
                        pi,
                    )
                }.isSuccess
                if (scheduledExact) {
                    MonitorRuntime.recordWakeEngine("EXACT")
                    return
                }
            }

            runCatching {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerElapsed,
                    pi,
                )
            }
            MonitorRuntime.recordWakeEngine("STANDARD")
        }

        fun cancel(context: Context) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
            runCatching { alarmManager.cancel(pendingIntent(appContext)) }
        }

        private fun pendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, WatchdogAlarmReceiver::class.java).apply {
                action = ACTION_WATCHDOG
            }
            return PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun showAppPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                SHOW_APP_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
