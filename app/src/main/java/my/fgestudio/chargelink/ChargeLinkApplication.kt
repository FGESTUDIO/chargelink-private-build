package my.fgestudio.chargelink

import android.app.Application
import com.google.firebase.FirebaseApp
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.notifications.NotificationChannels

class ChargeLinkApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationChannels.create(this)
        AppPreferences(this).prepareForVersion(BuildConfig.VERSION_CODE)

        if (BuildConfig.FIREBASE_CONFIGURED) {
            FirebaseApp.initializeApp(this)
            PushTokenRegistrar.refresh(this)
        }

    }
}
