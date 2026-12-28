package my.fgestudio.chargelink.monitor

import android.content.Context
import android.content.Intent
import android.os.Build
import my.fgestudio.chargelink.data.AppPreferences

object MonitorController {
    fun start(context: Context, refreshConfig: Boolean = false) {
        val preferences = AppPreferences(context)
        if (!preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) return
        ChargeLinkRecoveryWorker.ensureScheduled(context)
        val intent = Intent(context.applicationContext, BatteryMonitorService::class.java).apply {
            if (refreshConfig) action = BatteryMonitorService.ACTION_REFRESH_CONFIG
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.applicationContext.startForegroundService(intent)
        } else {
            context.applicationContext.startService(intent)
        }
    }

    fun stopGracefully(context: Context) {
        val appContext = context.applicationContext
        ChargeLinkRecoveryWorker.cancelAll(appContext)
        if (MonitorRuntime.running) {
            val intent = Intent(appContext, BatteryMonitorService::class.java).apply {
                action = BatteryMonitorService.ACTION_STOP_MONITOR
            }
            val delivered = runCatching { appContext.startService(intent) != null }.getOrDefault(false)
            if (delivered) return
        }
        stop(appContext)
    }

    fun stop(context: Context) {
        val appContext = context.applicationContext
        WatchdogAlarmReceiver.cancel(appContext)
        ChargeLinkRecoveryWorker.cancelAll(appContext)
        appContext.stopService(
            Intent(appContext, BatteryMonitorService::class.java),
        )
    }
}
