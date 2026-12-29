package my.fgestudio.chargelink

import android.app.Application
import com.google.firebase.FirebaseApp
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.monitor.BatteryMonitorService
import my.fgestudio.chargelink.monitor.ChargeLinkRecoveryWorker
import my.fgestudio.chargelink.monitor.MonitorRuntime
import my.fgestudio.chargelink.monitor.WatchdogAlarmReceiver
import my.fgestudio.chargelink.notifications.NotificationChannels
import my.fgestudio.chargelink.notifications.RemoteAlertTracker

class ChargeLinkApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        MonitorRuntime.init(this)
        NotificationChannels.create(this)
        val prefs = AppPreferences(this)
        val previousVersion = prefs.prepareForVersion(BuildConfig.VERSION_CODE)
        if (previousVersion in 1 until 19) {
            // Reset any historical revision/stoppedRevision/mute state carried over from older builds or pre-v4 Workers.
            RemoteAlertTracker.clear(this)
        }
        if (prefs.monitorEnabled && prefs.isPaired && prefs.isBackendConfigured) {
            ChargeLinkRecoveryWorker.ensureScheduled(this)
            if (!MonitorRuntime.running) {
                WatchdogAlarmReceiver.schedule(this, BatteryMonitorService.DIRECT_WATCHDOG_MS)
            }
        }

        if (BuildConfig.FIREBASE_CONFIGURED) {
            FirebaseApp.initializeApp(this)
            PushTokenRegistrar.refresh(this)
        }
    }
}
