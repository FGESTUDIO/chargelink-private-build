package my.fgestudio.chargelink.monitor

import android.content.Context
import android.content.Intent
import android.os.Build

object MonitorController {
    fun start(context: Context) {
        val intent = Intent(context.applicationContext, BatteryMonitorService::class.java)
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
