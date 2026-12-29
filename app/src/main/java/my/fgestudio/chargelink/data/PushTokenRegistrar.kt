package my.fgestudio.chargelink.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import my.fgestudio.chargelink.BuildConfig
import java.security.MessageDigest

object PushTokenRegistrar {
    private val registration = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun invalidateCache(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun refresh(
        context: Context,
        onResult: (ApiResult<Unit>) -> Unit = {},
    ) {
        if (!BuildConfig.FIREBASE_CONFIGURED || FirebaseApp.getApps(context).isEmpty()) {
            onResult(ApiResult.Error("Firebase push is not initialized", code = "FIREBASE_NOT_INITIALIZED"))
            return
        }
        val appContext = context.applicationContext
        val preferences = AppPreferences(appContext)
        if (!preferences.isBackendConfigured) {
            onResult(ApiResult.Error("Server URL is not configured", code = "NOT_CONFIGURED"))
            return
        }
        if (!preferences.isPaired) {
            onResult(ApiResult.Error("Device is not paired", code = "NOT_PAIRED"))
            return
        }

        // Keep legacy getToken() instead of FCM 25.1.2 register(): register() throws IllegalStateException
        // unless firebase_messaging_installation_id_enabled=true is set, which breaks token compatibility
        // on older GMS / Honor devices.
        @Suppress("DEPRECATION")
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token -> register(appContext, token, onResult) }
            .addOnFailureListener { error ->
                onResult(
                    ApiResult.Error(
                        message = error.message ?: "Unable to obtain Firebase token",
                        code = "FCM_TOKEN_ERROR",
                    ),
                )
            }
    }

    fun register(
        context: Context,
        token: String,
        onResult: (ApiResult<Unit>) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        scope.launch {
            val result = registerSuspend(appContext, token)
            onResult(result)
        }
    }

    suspend fun registerSuspend(
        context: Context,
        token: String,
    ): ApiResult<Unit> = registration.withLock {
        val appContext = context.applicationContext
        val preferences = AppPreferences(appContext)
        if (!preferences.isBackendConfigured) {
            return@withLock ApiResult.Error("Server URL is not configured", code = "NOT_CONFIGURED")
        }
        if (!preferences.isPaired) {
            return@withLock ApiResult.Error("Device is not paired", code = "NOT_PAIRED")
        }
        val values = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val identity = "${preferences.backendUrl}:${preferences.roomCode}:${preferences.authToken}:$token"
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val now = System.currentTimeMillis()
        if (
            values.getString("fingerprint", null) == fingerprint &&
            now - values.getLong("registered_at", 0L) in 0 until 6 * 60 * 60_000L
        ) {
            return@withLock ApiResult.Success(Unit)
        }
        val result = BackendClient.from(preferences).registerPushToken(preferences, token)
        if (result is ApiResult.Success) {
            values.edit()
                .putString("fingerprint", fingerprint)
                .putLong("registered_at", now)
                .apply()
        }
        result
    }

    private const val PREFS_NAME = "push_registration"
}
