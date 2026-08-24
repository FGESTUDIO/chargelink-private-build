package my.fgestudio.chargelink.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.BuildConfig

object PushTokenRegistrar {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refresh(context: Context) {
        if (!BuildConfig.FIREBASE_CONFIGURED || FirebaseApp.getApps(context).isEmpty()) return
        val appContext = context.applicationContext
        val preferences = AppPreferences(appContext)
        if (!preferences.isPaired) return

        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            register(appContext, token)
        }
    }

    fun register(context: Context, token: String) {
        val appContext = context.applicationContext
        val preferences = AppPreferences(appContext)
        if (!preferences.isPaired) return
        scope.launch {
            BackendClient().updateDevice(preferences, fcmToken = token)
        }
    }
}
