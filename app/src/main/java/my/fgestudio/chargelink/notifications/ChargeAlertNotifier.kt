package my.fgestudio.chargelink.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R

object ChargeAlertNotifier {
    fun show(
        context: Context,
        title: String,
        body: String,
        notificationId: Int,
        sourceId: String? = null,
        sessionId: String? = null,
        includeSilenceActions: Boolean = false,
    ) {
        val openApp = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, NotificationChannels.ALERTS)
            .setSmallIcon(R.drawable.ic_charge_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(longArrayOf(0L, 350L, 180L, 350L, 180L, 500L))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setTimeoutAfter(15 * 60_000L)

        if (includeSilenceActions && !sourceId.isNullOrBlank()) {
            val snoozeIntent = Intent(context, AlertActionReceiver::class.java).apply {
                action = AlertActionReceiver.ACTION_SNOOZE_10M
                putExtra(AlertActionReceiver.EXTRA_SOURCE_ID, sourceId)
                putExtra(AlertActionReceiver.EXTRA_SESSION_ID, sessionId)
            }
            val snoozePending = PendingIntent.getBroadcast(
                context,
                ("snooze:$sourceId").hashCode(),
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                0,
                context.getString(R.string.alert_action_snooze_10m),
                snoozePending,
            )

            val muteIntent = Intent(context, AlertActionReceiver::class.java).apply {
                action = AlertActionReceiver.ACTION_MUTE_SESSION
                putExtra(AlertActionReceiver.EXTRA_SOURCE_ID, sourceId)
                putExtra(AlertActionReceiver.EXTRA_SESSION_ID, sessionId)
            }
            val mutePending = PendingIntent.getBroadcast(
                context,
                ("mute:$sourceId").hashCode(),
                muteIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                0,
                context.getString(R.string.alert_action_mute_cycle),
                mutePending,
            )
        }

        val manager = context.getSystemService(NotificationManager::class.java)
        // Cancel active prior reminder first so Android 12-16 / OEM cooldowns re-trigger heads-up & sound.
        manager.cancel(notificationId)
        manager.notify(notificationId, builder.build())
    }

    fun cancel(context: Context, notificationId: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(notificationId)
    }

    fun cloudFallbackId(deviceId: String): Int = "cloud-charge:$deviceId".hashCode()
}
