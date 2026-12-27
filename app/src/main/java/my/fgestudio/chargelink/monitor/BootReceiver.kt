package my.fgestudio.chargelink.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import my.fgestudio.chargelink.data.AppPreferences

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val prefs = AppPreferences(context)
        if (prefs.monitorEnabled && prefs.isPaired && prefs.isBackendConfigured) {
            // Always arm the Doze-safe watchdog first so OEMs or Android 12-16 FGS limits
            // after MY_PACKAGE_REPLACED / BOOT_COMPLETED never leave monitoring dead.
            WatchdogAlarmReceiver.schedule(context, BatteryMonitorService.DIRECT_WATCHDOG_MS)
            runCatching { MonitorController.start(context) }
        }
    }
}
