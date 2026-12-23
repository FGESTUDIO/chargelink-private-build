package my.fgestudio.chargelink.monitor

import android.content.Context
import android.content.Intent
import android.os.Build
import my.fgestudio.chargelink.data.AppPreferences

object MonitorController {
    fun start(context: Context, refreshConfig: Boolean = false) {
        val preferences = AppPreferences(context)
        if (!preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) return
        val intent = Intent(context.applicationContext, BatteryMonitorService::class.java).apply {
            if (refreshConfig) action = BatteryMonitorService.ACTION_REFRESH_CONFIG
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.applicationContext.startForegroundService(intent)
        } else {
            context.applicationContext.startService(intent)
        }
    }

    fun stop(context: Context) {
        context.applicationContext.stopService(
            Intent(context.applicationContext, BatteryMonitorService::class.java),
        )
    }
}
