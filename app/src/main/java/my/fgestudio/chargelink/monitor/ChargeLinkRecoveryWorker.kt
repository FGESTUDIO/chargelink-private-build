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
import androidx.work.workDataOf
import my.fgestudio.chargelink.data.AppPreferences
import java.util.concurrent.TimeUnit

/**
 * OEM-resilient WorkManager safety net (15-min periodic + charging-triggered recovery).
 * Even if Honor MagicOS / MIUI kills OR cgroup-freezes BatteryMonitorService AND purges
 * AlarmManager alarms, WorkManager wakes the process, runs an active upload/poll recovery pass,
 * re-arms WatchdogAlarmReceiver, and revives the foreground service when permitted.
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

        val source = inputData.getString(KEY_TRIGGER_SOURCE) ?: SOURCE_PERIODIC
        val nowMs = System.currentTimeMillis()
        val lastBgSyncMs = MonitorRuntime.diagnostics.value.lastBgSyncAtMs
        // Detect both process death (!running) AND MagicOS cgroup-frozen FGS (running==true but stale >90s).
        val serviceAppearsFrozen = !MonitorRuntime.running || (lastBgSyncMs > 0L && nowMs - lastBgSyncMs > FROZEN_SYNC_THRESHOLD_MS)

        if (source != SOURCE_CHARGING) {
            // Never call KEEP on CHARGING_WORK_NAME while it is itself RUNNING (WorkManager treats KEEP as no-op).
            scheduleChargingTrigger(ctx)
        }
        MonitorRuntime.recordEvent(
            "WORK",
            DiagnosticLevel.INFO,
            "Recovery wake ($source, svc=${MonitorRuntime.running}, frozen=$serviceAppearsFrozen)",
        )

        if (serviceAppearsFrozen) {
            WatchdogAlarmReceiver.schedule(ctx, BatteryMonitorService.DIRECT_WATCHDOG_MS, useAlarmClock = true)
            val outcome = BackgroundWakeRunner.runColdWake(
                appContext = ctx,
                preferences = prefs,
                requestTimeoutMs = 6_000,
                wifiSettleDelayMs = 1_500L,
            )
            if (!outcome.unauthorized && prefs.monitorEnabled && prefs.isPaired && prefs.isBackendConfigured) {
                WatchdogAlarmReceiver.schedule(
                    context = ctx,
                    intervalMs = outcome.recommendedWatchdogMs(),
                    useAlarmClock = outcome.shouldUseAlarmClock(),
                )
                val pm = ctx.getSystemService(PowerManager::class.java)
                val ignoringOpt = runCatching { pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true }.getOrDefault(false)
                // WorkManager does not carry an AlarmClock FGS exemption; only startForegroundService when battery-opt is disabled.
                if (!MonitorRuntime.running && ignoringOpt) {
                    runCatching { MonitorController.start(ctx) }
                }
            }
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "chargelink_periodic_recovery"
        private const val CHARGING_WORK_NAME = "chargelink_charging_recovery"
        private const val KEY_TRIGGER_SOURCE = "trigger_source"
        private const val SOURCE_PERIODIC = "periodic"
        private const val SOURCE_CHARGING = "charging"
        private const val FROZEN_SYNC_THRESHOLD_MS = 90_000L

        fun ensureScheduled(context: Context) {
            val ctx = context.applicationContext
            val prefs = AppPreferences(ctx)
            if (!prefs.monitorEnabled || !prefs.isPaired || !prefs.isBackendConfigured) {
                cancelAll(ctx)
                return
            }
            val wm = runCatching { WorkManager.getInstance(ctx) }.getOrNull() ?: return
            val periodic = PeriodicWorkRequestBuilder<ChargeLinkRecoveryWorker>(15, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_TRIGGER_SOURCE to SOURCE_PERIODIC))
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
                .setInputData(workDataOf(KEY_TRIGGER_SOURCE to SOURCE_CHARGING))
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
