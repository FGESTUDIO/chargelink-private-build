package my.fgestudio.chargelink.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import my.fgestudio.chargelink.R

object NotificationChannels {
    const val MONITOR = "charge_monitor"
    const val ALERTS = "charge_alerts"

    fun create(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    MONITOR,
                    context.getString(R.string.monitor_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "在后台监测本机充电电量"
                    setShowBadge(false)
                },
                NotificationChannel(
                    ALERTS,
                    context.getString(R.string.alert_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "其他已配对设备达到充电阈值时提醒"
                    enableVibration(true)
                },
            ),
        )
    }
}
