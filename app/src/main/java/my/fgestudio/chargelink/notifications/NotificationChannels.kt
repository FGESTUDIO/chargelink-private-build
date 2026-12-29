package my.fgestudio.chargelink.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import my.fgestudio.chargelink.R

object NotificationChannels {
    const val MONITOR = "charge_monitor"
    const val ALERTS = "charge_alerts_v2"
    const val ALERTS_QUIET = "charge_alerts_quiet_v1"
    private const val LEGACY_ALERTS = "charge_alerts"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // Delete immutable legacy v1 channel so upgraded installs receive fresh IMPORTANCE_HIGH banners, sound & vibration.
        runCatching { manager.deleteNotificationChannel(LEGACY_ALERTS) }

        val alertSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alertAudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    MONITOR,
                    context.getString(R.string.monitor_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.monitor_channel_desc)
                    setShowBadge(false)
                },
                NotificationChannel(
                    ALERTS,
                    context.getString(R.string.alert_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.alert_channel_desc)
                    setSound(alertSound, alertAudioAttributes)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 400L, 180L, 400L, 180L, 600L)
                    enableLights(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setBypassDnd(true)
                },
                NotificationChannel(
                    ALERTS_QUIET,
                    context.getString(R.string.alert_quiet_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.alert_quiet_channel_desc)
                    setSound(null, null)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 180L)
                    enableLights(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setBypassDnd(false)
                },
            ),
        )
    }
}
