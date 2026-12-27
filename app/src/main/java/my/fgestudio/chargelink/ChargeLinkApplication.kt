package my.fgestudio.chargelink

import android.app.Application
import com.google.firebase.FirebaseApp
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.notifications.NotificationChannels
import my.fgestudio.chargelink.notifications.RemoteAlertTracker

class ChargeLinkApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationChannels.create(this)
        val previousVersion = AppPreferences(this).prepareForVersion(BuildConfig.VERSION_CODE)
        if (previousVersion in 1 until 16) {
            // Reset any historical revision/mute state carried over from older builds or pre-v3 Workers.
            RemoteAlertTracker.clear(this)
        }

        if (BuildConfig.FIREBASE_CONFIGURED) {
            FirebaseApp.initializeApp(this)
            PushTokenRegistrar.refresh(this)
        }

    }
}
