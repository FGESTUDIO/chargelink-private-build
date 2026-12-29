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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.data.AppPreferences

/**
 * Doze-safe AlarmManager target that wakes polling and threshold checks without ever calling
 * PendingIntent.getForegroundService() from the background (avoiding Android 12-16
 * ForegroundServiceStartNotAllowedException and ForegroundServiceDidNotStartInTimeException).
 *
 * - Revives [BatteryMonitorService] immediately inside the AlarmClock FGS-exemption window
 *   when [MonitorRuntime.running] is false and permitted.
 * - If [BatteryMonitorService] is running, dispatches ACTION_WAKE_POLL via normal startService().
 * - If the OEM killed the service process and FGS revival isn't active yet, delegates to
 *   [BackgroundWakeRunner.runColdWake] concurrently and keeps the receiver alive long enough
 *   for any triggered alarm chime & vibration to play out before Android freezes the cgroup.
 */
class WatchdogAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val rxStartElapsed = SystemClock.elapsedRealtime()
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
        schedule(appContext, BatteryMonitorService.DIRECT_WATCHDOG_MS, useAlarmClock = true)

        val pm = appContext.getSystemService(PowerManager::class.java)
        val fromAlarmClock = intent.getBooleanExtra(EXTRA_FROM_ALARM_CLOCK, false)
        val ignoringOpt = runCatching {
            pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true
        }.getOrDefault(false)

        if (MonitorRuntime.running) {
            MonitorRuntime.acquireHandoffWakeLock(appContext, "ChargeLink:WatchdogHandoff", 10_000L)
            val wakeIntent = Intent(appContext, BatteryMonitorService::class.java).apply {
                action = BatteryMonitorService.ACTION_WAKE_POLL
            }
            val delivered = runCatching { appContext.startService(wakeIntent) != null }.getOrDefault(false)
            if (delivered) return
            MonitorRuntime.releaseHandoffWakeLock()
        } else if (ignoringOpt || fromAlarmClock) {
            // Attempt FGS revival IMMEDIATELY while still inside Android's AlarmClock / battery-opt FGS exemption window
            // (never after burning 6-8s on network I/O).
            runCatching { MonitorController.start(appContext, refreshConfig = false) }
        }

        val pendingResult = goAsync()
        receiverScope.launch {
            val wakeLock = runCatching {
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChargeLink:WatchdogRx")?.apply {
                    setReferenceCounted(false)
                    acquire(10_000L)
                }
            }.getOrNull()
            var outcome = BackgroundWakeRunner.WakeOutcome(
                selfPushReady = preferences.lastKnownSelfPushReady,
                pollFailed = true,
            )
            try {
                MonitorRuntime.recordEvent(
                    "WATCHDOG",
                    DiagnosticLevel.INFO,
                    "Cold wake (svc=${MonitorRuntime.running}, clk=$fromAlarmClock)",
                )
                // Compute strict remaining foreground broadcast budget (<10s hard Android ANR limit)
                // so startup + cold-wake I/O + audio hold can NEVER exceed ~8.2s total.
                val elapsedBeforeIo = SystemClock.elapsedRealtime() - rxStartElapsed
                val wakeBudgetMs = (5_000L - elapsedBeforeIo).coerceIn(1_800L, 4_500L)
                kotlinx.coroutines.withTimeoutOrNull(wakeBudgetMs) {
                    outcome = BackgroundWakeRunner.runColdWake(
                        appContext = appContext,
                        preferences = preferences,
                        requestTimeoutMs = 3_200,
                        wifiSettleDelayMs = 800L,
                    )
                }
                if (outcome.shownAlert && !MonitorRuntime.running) {
                    // Hold process awake within remaining ANR budget so Android 14-16 / MagicOS does not
                    // freeze the cached process 1ms after Ringtone/ToneGenerator/Vibrator begins playback.
                    val elapsedAfterIo = SystemClock.elapsedRealtime() - rxStartElapsed
                    val holdMs = (8_200L - elapsedAfterIo).coerceIn(0L, 3_200L)
                    if (holdMs > 0L) {
                        delay(holdMs)
                    }
                }
            } catch (err: Exception) {
                MonitorRuntime.recordEvent("WATCHDOG", DiagnosticLevel.ERROR, err.message ?: "Wake error")
            } finally {
                if (!outcome.unauthorized && preferences.monitorEnabled && preferences.isPaired && preferences.isBackendConfigured) {
                    schedule(
                        context = appContext,
                        intervalMs = outcome.recommendedWatchdogMs(),
                        useAlarmClock = outcome.shouldUseAlarmClock(),
                    )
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
        private const val EXTRA_FROM_ALARM_CLOCK = "extra_from_alarm_clock"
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

        fun schedule(
            context: Context,
            intervalMs: Long,
            useAlarmClock: Boolean = true,
        ) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
            val clampedInterval = intervalMs.coerceAtLeast(15_000L)
            val triggerElapsed = SystemClock.elapsedRealtime() + clampedInterval
            val preferences = AppPreferences(appContext)
            val exactPermitted = canUseExactAlarm(appContext)

            // Use setAlarmClock() when charging/peer-charging/recovering so Honor MagicOS / Huawei EMUI /
            // Xiaomi HyperOS grant Doze + network exemption, while avoiding 24/7 idle alarm spam.
            if (useAlarmClock && preferences.aggressiveWakeEnabled && exactPermitted) {
                val piClock = pendingIntent(appContext, fromAlarmClock = true)
                val triggerWallMs = System.currentTimeMillis() + clampedInterval
                val info = AlarmManager.AlarmClockInfo(triggerWallMs, showAppPendingIntent(appContext))
                val scheduledClock = runCatching { alarmManager.setAlarmClock(info, piClock) }.isSuccess
                if (scheduledClock) {
                    MonitorRuntime.recordWakeEngine("ALARM_CLOCK")
                    return
                }
            }

            val piStandard = pendingIntent(appContext, fromAlarmClock = false)
            if (exactPermitted) {
                val scheduledExact = runCatching {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerElapsed,
                        piStandard,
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
                    piStandard,
                )
            }
            MonitorRuntime.recordWakeEngine("STANDARD")
        }

        fun cancel(context: Context) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
            runCatching { alarmManager.cancel(pendingIntent(appContext, fromAlarmClock = false)) }
        }

        private fun pendingIntent(context: Context, fromAlarmClock: Boolean): PendingIntent {
            val intent = Intent(context, WatchdogAlarmReceiver::class.java).apply {
                action = ACTION_WATCHDOG
                putExtra(EXTRA_FROM_ALARM_CLOCK, fromAlarmClock)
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
