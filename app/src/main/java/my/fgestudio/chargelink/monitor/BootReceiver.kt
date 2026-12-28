package my.fgestudio.chargelink.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import my.fgestudio.chargelink.data.AppPreferences

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != "com.htc.intent.action.QUICKBOOT_POWERON"
        ) return

        val prefs = AppPreferences(context)
        if (prefs.monitorEnabled && prefs.isPaired && prefs.isBackendConfigured) {
            // Always arm Watchdog + WorkManager first so OEMs or Android 12-16 FGS limits
            // after MY_PACKAGE_REPLACED / BOOT_COMPLETED never leave monitoring dead.
            WatchdogAlarmReceiver.schedule(context, BatteryMonitorService.DIRECT_WATCHDOG_MS)
            ChargeLinkRecoveryWorker.ensureScheduled(context)
            runCatching { MonitorController.start(context) }
        }
    }
}
