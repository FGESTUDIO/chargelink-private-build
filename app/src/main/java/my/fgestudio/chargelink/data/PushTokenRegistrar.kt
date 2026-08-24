package my.fgestudio.chargelink.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean

object PushTokenRegistrar {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val registrationInFlight = AtomicBoolean(false)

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
        if (!registrationInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                repeat(3) { attempt ->
                    when (BackendClient().updateDevice(preferences, fcmToken = token)) {
                        is ApiResult.Success -> return@launch
                        is ApiResult.Error -> delay((attempt + 1) * 2_000L)
                    }
                }
            } finally {
                registrationInFlight.set(false)
            }
        }
    }
}
