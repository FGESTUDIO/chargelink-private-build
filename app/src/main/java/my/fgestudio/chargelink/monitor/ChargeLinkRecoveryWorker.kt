package my.fgestudio.chargelink.monitor

import android.content.Context
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import my.fgestudio.chargelink.data.AppPreferences
import java.util.concurrent.TimeUnit

/**
 * OEM-resilient WorkManager safety net (15-min periodic + charging-triggered recovery).
 * Even if Honor MagicOS / MIUI kills BatteryMonitorService AND purges AlarmManager alarms,
 * WorkManager wakes the process, re-arms WatchdogAlarmReceiver, syncs status/alerts, and
 * revives the foreground service when permitted.
 */
class ChargeLinkRecoveryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        MonitorRuntime.init(ctx)
        val prefs = AppPreferences(ctx)
        if (!prefs.monitorEnabled || !prefs.isPaired || !prefs.isBackendConfigured) {
            cancelAll(ctx)
            return Result.success()
        }

        // Always re-arm AlarmManager watchdog & charging-trigger work first.
        WatchdogAlarmReceiver.schedule(ctx, BatteryMonitorService.DIRECT_WATCHDOG_MS)
        scheduleChargingTrigger(ctx)
        MonitorRuntime.recordEvent("WORK", DiagnosticLevel.INFO, "Recovery worker wake (svc=${MonitorRuntime.running})")

        // If FGS is dead, run the unified cold-wake status/overheat/alert + poll pass right now.
        if (!MonitorRuntime.running) {
            val outcome = BackgroundWakeRunner.runColdWake(
                appContext = ctx,
                preferences = prefs,
                requestTimeoutMs = 6_000,
                wifiSettleDelayMs = 1_500L,
            )
            if (!outcome.unauthorized && prefs.monitorEnabled && prefs.isPaired && prefs.isBackendConfigured) {
                WatchdogAlarmReceiver.schedule(ctx, outcome.recommendedWatchdogMs())
                val pm = ctx.getSystemService(PowerManager::class.java)
                val ignoringOpt = runCatching { pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true }.getOrDefault(false)
                if (ignoringOpt || prefs.aggressiveWakeEnabled) {
                    runCatching { MonitorController.start(ctx) }
                }
            }
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "chargelink_periodic_recovery"
        private const val CHARGING_WORK_NAME = "chargelink_charging_recovery"

        fun ensureScheduled(context: Context) {
            val ctx = context.applicationContext
            val prefs = AppPreferences(ctx)
            if (!prefs.monitorEnabled || !prefs.isPaired || !prefs.isBackendConfigured) {
                cancelAll(ctx)
                return
            }
            val wm = runCatching { WorkManager.getInstance(ctx) }.getOrNull() ?: return
            val periodic = PeriodicWorkRequestBuilder<ChargeLinkRecoveryWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic,
            )
            scheduleChargingTrigger(ctx)
        }

        fun scheduleChargingTrigger(context: Context) {
            val ctx = context.applicationContext
            val wm = runCatching { WorkManager.getInstance(ctx) }.getOrNull() ?: return
            val chargingTrigger = OneTimeWorkRequestBuilder<ChargeLinkRecoveryWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresCharging(true)
                        .build(),
                )
                .setInitialDelay(15, TimeUnit.SECONDS)
                .build()
            wm.enqueueUniqueWork(
                CHARGING_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                chargingTrigger,
            )
        }

        fun cancelAll(context: Context) {
            val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            wm.cancelUniqueWork(CHARGING_WORK_NAME)
        }
    }
}
