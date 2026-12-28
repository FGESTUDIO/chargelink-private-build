package my.fgestudio.chargelink.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.monitor.QuietHoursPolicy
import java.util.concurrent.ConcurrentHashMap

object ChargeAlertNotifier {
    private val activeSlotBySource = ConcurrentHashMap<String, Int>()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var activeRingtone: Ringtone? = null
    private val stopRingtoneRunnable = Runnable { stopAlarmCue() }
    private val VIBRATION_PATTERN = longArrayOf(0L, 400L, 180L, 400L, 180L, 600L)
    private val GENTLE_QUIET_VIBRATION = longArrayOf(0L, 180L)

    fun show(
        context: Context,
        title: String,
        body: String,
        notificationId: Int,
        sourceId: String? = null,
        sessionId: String? = null,
        includeSilenceActions: Boolean = false,
        playAlarmCue: Boolean = true,
        forceUrgent: Boolean = false,
    ) {
        NotificationChannels.create(context)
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
            .setVibrate(VIBRATION_PATTERN)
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
        manager?.notify(notificationId, builder.build())
        if (playAlarmCue) {
            triggerAlarmCueIfEnabled(context, forceUrgent = forceUrgent)
        }
    }

    /**
     * Posts a charging threshold alert on an alternating notification ID slot so Android 12-16 / OEM
     * SystemUI never drops a fresh heads-up banner due to same-millisecond cancel+notify cooldown,
     * then cleans up the previous slot immediately after posting.
     */
    fun showChargingAlert(
        context: Context,
        title: String,
        body: String,
        sourceId: String,
        sessionId: String?,
    ) {
        val nextSlot = if ((activeSlotBySource[sourceId] ?: 0) == 0) 1 else 0
        val prevSlot = 1 - nextSlot
        activeSlotBySource[sourceId] = nextSlot
        val nextId = cloudFallbackId(sourceId, nextSlot)
        val prevId = cloudFallbackId(sourceId, prevSlot)
        show(
            context = context,
            title = title,
            body = body,
            notificationId = nextId,
            sourceId = sourceId,
            sessionId = sessionId,
            includeSilenceActions = true,
            playAlarmCue = true,
            forceUrgent = false,
        )
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(prevId) }
    }

    /**
     * Posts a high-priority thermal safety warning (always bypasses Quiet Hours because battery overheating is safety-critical).
     */
    fun showOverheatAlert(
        context: Context,
        title: String,
        body: String,
        sourceId: String,
        sessionId: String?,
    ) {
        show(
            context = context,
            title = title,
            body = body,
            notificationId = overheatAlertId(sourceId),
            sourceId = sourceId,
            sessionId = sessionId,
            includeSilenceActions = false,
            playAlarmCue = true,
            forceUrgent = true,
        )
    }

    fun cancel(context: Context, notificationId: Int) {
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(notificationId) }
    }

    fun cancelAllForSource(context: Context, sourceId: String) {
        stopAlarmCue()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(cloudFallbackId(sourceId, 0)) }
        runCatching { manager.cancel(cloudFallbackId(sourceId, 1)) }
        runCatching { manager.cancel(overheatAlertId(sourceId)) }
    }

    fun triggerAlarmCueIfEnabled(context: Context, forceUrgent: Boolean = false) {
        val prefs = AppPreferences(context)
        if (!prefs.alarmOverrideEnabled) return
        val inQuietHours = !forceUrgent && QuietHoursPolicy.isQuietNow(
            enabled = prefs.quietHoursEnabled,
            startHour = prefs.quietStartHour,
            endHour = prefs.quietEndHour,
        )
        val appContext = context.applicationContext
        // 1. Tactile vibration (gentle single pulse during Quiet Hours, strong pattern otherwise).
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Vibrator::class.java)
            }
            if (vibrator?.hasVibrator() == true) {
                val pattern = if (inQuietHours) GENTLE_QUIET_VIBRATION else VIBRATION_PATTERN
                val effect = VibrationEffect.createWaveform(pattern, -1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val usage = if (inQuietHours) {
                        android.os.VibrationAttributes.USAGE_NOTIFICATION
                    } else {
                        android.os.VibrationAttributes.USAGE_ALARM
                    }
                    val attrs = android.os.VibrationAttributes.Builder()
                        .setUsage(usage)
                        .build()
                    vibrator.vibrate(effect, attrs)
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(effect)
                }
            }
        }
        // During Quiet Hours, skip the loud 3.5s alarm-stream chime so sleeping users aren't startled.
        if (inQuietHours) return
        // 2. Brief 3.5-second alarm-stream chime so even muted Honor devices clearly alert to unplug.
        runCatching {
            stopAlarmCue()
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: return
            val ringtone = RingtoneManager.getRingtone(appContext, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.isLooping = false
            }
            activeRingtone = ringtone
            ringtone.play()
            mainHandler.removeCallbacks(stopRingtoneRunnable)
            mainHandler.postDelayed(stopRingtoneRunnable, 3_500L)
        }
    }

    fun stopAlarmCue() {
        mainHandler.removeCallbacks(stopRingtoneRunnable)
        val current = activeRingtone
        activeRingtone = null
        runCatching {
            if (current?.isPlaying == true) current.stop()
        }
    }

    fun cloudFallbackId(deviceId: String, slot: Int = 0): Int =
        if (slot == 0) "cloud-charge:$deviceId".hashCode() else "cloud-charge-b:$deviceId".hashCode()

    fun overheatAlertId(deviceId: String): Int = "cloud-overheat:$deviceId".hashCode()

    fun testAlertId(deviceId: String): Int = "cloud-test:$deviceId".hashCode()
}
