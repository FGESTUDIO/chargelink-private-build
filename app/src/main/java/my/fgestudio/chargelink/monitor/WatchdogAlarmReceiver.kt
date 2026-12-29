package my.fgestudio.chargelink.monitor

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.data.AppPreferences

/**
 * Doze-safe AlarmManager target that wakes polling and threshold checks without ever calling
 * PendingIntent.getForegroundService() from the background (avoiding Android 12-16
 * ForegroundServiceStartNotAllowedException and ForegroundServiceDidNotStartInTimeException).
 *
 * - If [BatteryMonitorService] is running, dispatches ACTION_WAKE_POLL via normal startService().
 * - If the OEM killed the service process, delegates to [BackgroundWakeRunner.runColdWake] under a
 *   short WakeLock + WifiLock and reschedules an adaptive next alarm so alerts stay alive.
 */
class WatchdogAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        MonitorRuntime.init(appContext)
        val preferences = AppPreferences(appContext)
        if (!preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) {
            cancel(appContext)
            ChargeLinkRecoveryWorker.cancelAll(appContext)
            return
        }

        // Schedule a defensive next watchdog FIRST so an exception, Doze timeout, or process kill
        // can NEVER break the single-shot AlarmManager chain.
        schedule(appContext, BatteryMonitorService.DIRECT_WATCHDOG_MS)

        if (MonitorRuntime.running) {
            MonitorRuntime.acquireHandoffWakeLock(appContext, "ChargeLink:WatchdogHandoff", 10_000L)
            val wakeIntent = Intent(appContext, BatteryMonitorService::class.java).apply {
                action = BatteryMonitorService.ACTION_WAKE_POLL
            }
            val delivered = runCatching { appContext.startService(wakeIntent) != null }.getOrDefault(false)
            if (delivered) return
            MonitorRuntime.releaseHandoffWakeLock()
        }

        val pendingResult = goAsync()
        receiverScope.launch {
            val pm = appContext.getSystemService(PowerManager::class.java)
            val wakeLock = runCatching {
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChargeLink:WatchdogRx")?.apply {
                    setReferenceCounted(false)
                    acquire(14_000L)
                }
            }.getOrNull()
            var outcome = BackgroundWakeRunner.WakeOutcome(
                selfPushReady = preferences.lastKnownSelfPushReady,
                pollFailed = true,
            )
            try {
                MonitorRuntime.recordEvent("WATCHDOG", DiagnosticLevel.INFO, "Cold wake (service stopped)")
                // Stay safely within Android's ~10s BroadcastReceiver goAsync() budget.
                kotlinx.coroutines.withTimeoutOrNull(8_500L) {
                    outcome = BackgroundWakeRunner.runColdWake(
                        appContext = appContext,
                        preferences = preferences,
                        requestTimeoutMs = 3_500,
                        wifiSettleDelayMs = 1_000L,
                    )
                }
            } catch (err: Exception) {
                MonitorRuntime.recordEvent("WATCHDOG", DiagnosticLevel.ERROR, err.message ?: "Wake error")
            } finally {
                if (!outcome.unauthorized && preferences.monitorEnabled && preferences.isPaired && preferences.isBackendConfigured) {
                    schedule(appContext, outcome.recommendedWatchdogMs())

                    // Revive BatteryMonitorService when battery-opt exemption OR AlarmClock FGS exemption applies.
                    val ignoringOpt = runCatching {
                        pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true
                    }.getOrDefault(false)
                    if (!MonitorRuntime.running && (ignoringOpt || preferences.aggressiveWakeEnabled)) {
                        runCatching { MonitorController.start(appContext) }
                    }
                }
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val REQUEST_CODE = 203
        private const val SHOW_APP_REQUEST_CODE = 204
        private const val ACTION_WATCHDOG = "my.fgestudio.chargelink.ACTION_WATCHDOG_ALARM"
        private val receiverScope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, err ->
                MonitorRuntime.recordEvent("WATCHDOG", DiagnosticLevel.ERROR, err.message ?: "Uncaught wake error")
            },
        )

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
