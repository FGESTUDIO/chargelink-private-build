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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun refresh(
        context: Context,
        onResult: (ApiResult<Unit>) -> Unit = {},
    ) {
        if (!BuildConfig.FIREBASE_CONFIGURED || FirebaseApp.getApps(context).isEmpty()) {
            onResult(ApiResult.Error("Firebase 推送尚未初始化"))
            return
        }
        val appContext = context.applicationContext
        val preferences = AppPreferences(appContext)
        if (!preferences.isPaired) {
            onResult(ApiResult.Error("设备尚未配对"))
            return
        }

        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token -> register(appContext, token, onResult) }
            .addOnFailureListener { error ->
                onResult(ApiResult.Error("无法取得 Firebase 推送凭证：${error.message ?: "未知错误"}"))
            }
    }

    fun register(
        context: Context,
        token: String,
        onResult: (ApiResult<Unit>) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        val preferences = AppPreferences(appContext)
        if (!preferences.isPaired) {
            onResult(ApiResult.Error("设备尚未配对"))
            return
        }
        scope.launch {
            onResult(BackendClient().registerPushToken(preferences, token))
        }
    }
}
