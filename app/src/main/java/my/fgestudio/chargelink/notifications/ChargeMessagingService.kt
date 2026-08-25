package my.fgestudio.chargelink.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.monitor.MonitorController

class ChargeMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushTokenRegistrar.register(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val preferences = AppPreferences(this)
        if (data["sourceDeviceId"] == preferences.deviceId) return

        when (data["type"]) {
            "charge_threshold" -> showChargeAlert(message, preferences)
            "status_request" -> reportCurrentStatus(preferences)
        }

        if (preferences.monitorEnabled) {
            runCatching { MonitorController.start(this) }
        }
    }

    private fun reportCurrentStatus(preferences: AppPreferences) {
        if (!preferences.isPaired) return
        runBlocking(Dispatchers.IO) {
            BackendClient().updateDevice(
                preferences = preferences,
                battery = BatteryReader.read(this@ChargeMessagingService),
            )
        }
    }

    private fun showChargeAlert(message: RemoteMessage, preferences: AppPreferences) {
        val data = message.data

        val sourceName = data["sourceDeviceName"] ?: "另一台设备"
        val level = data["batteryLevel"] ?: "--"
        val title = message.notification?.title ?: "$sourceName 已充到 $level%"
        val body = message.notification?.body ?: "已达到设定电量，请记得拔掉充电器。"

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, NotificationChannels.ALERTS)
            .setSmallIcon(R.drawable.ic_charge_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        getSystemService(NotificationManager::class.java)
            .notify((data["eventId"] ?: System.currentTimeMillis().toString()).hashCode(), notification)
    }
}
