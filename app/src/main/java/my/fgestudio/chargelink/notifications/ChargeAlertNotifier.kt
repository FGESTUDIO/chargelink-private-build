package my.fgestudio.chargelink.notifications

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.monitor.DiagnosticLevel
import my.fgestudio.chargelink.monitor.MonitorRuntime
import my.fgestudio.chargelink.monitor.QuietHoursPolicy

object ChargeAlertNotifier {
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var activeRingtone: Ringtone? = null
    @Volatile private var activeToneGenerator: ToneGenerator? = null
    @Volatile private var activeToneThread: Thread? = null
    @Volatile private var activeFocusRequest: AudioFocusRequest? = null
    @Volatile private var activeAudioManager: AudioManager? = null
    @Volatile private var alarmCueWakeLock: PowerManager.WakeLock? = null
    @Volatile private var screenWakeLock: PowerManager.WakeLock? = null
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
        isOverheat: Boolean = false,
    ) {
        NotificationChannels.create(context)
        val prefs = AppPreferences(context)
        val inQuietHours = !forceUrgent && QuietHoursPolicy.isQuietNow(
            enabled = prefs.quietHoursEnabled,
            startHour = prefs.quietStartHour,
            endHour = prefs.quietEndHour,
        )
        val channelId = if (inQuietHours) NotificationChannels.ALERTS_QUIET else NotificationChannels.ALERTS
        val openApp = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_charge_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .setCategory(if (inQuietHours) NotificationCompat.CATEGORY_STATUS else NotificationCompat.CATEGORY_ALARM)
            .setTimeoutAfter(15 * 60_000L)

        // Attach a Full-Screen Lockscreen Alert ONLY when the screen is off/locked and not in Quiet Hours,
        // so Silent-Mode phones and vibrationless tablets wake visually without interrupting active screen use.
        val pm = context.applicationContext.getSystemService(PowerManager::class.java)
        val km = context.applicationContext.getSystemService(KeyguardManager::class.java)
        val screenLockedOrOff = pm?.isInteractive == false || km?.isKeyguardLocked == true
        if (!inQuietHours && prefs.lockscreenAlertEnabled && screenLockedOrOff) {
            val fullScreenIntent = Intent(context, ChargeAlertActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
                putExtra(ChargeAlertActivity.EXTRA_TITLE, title)
                putExtra(ChargeAlertActivity.EXTRA_BODY, body)
                putExtra(ChargeAlertActivity.EXTRA_SOURCE_ID, sourceId)
                putExtra(ChargeAlertActivity.EXTRA_SESSION_ID, sessionId)
                putExtra(ChargeAlertActivity.EXTRA_NOTIFICATION_ID, notificationId)
                putExtra(ChargeAlertActivity.EXTRA_IS_OVERHEAT, isOverheat)
                putExtra(ChargeAlertActivity.EXTRA_INCLUDE_ACTIONS, includeSilenceActions)
            }
            val fullScreenPending = PendingIntent.getActivity(
                context,
                ("fullscreen:$notificationId").hashCode(),
                fullScreenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setFullScreenIntent(fullScreenPending, true)
        }

        if (inQuietHours) {
            builder.setSilent(true)
            builder.setVibrate(GENTLE_QUIET_VIBRATION)
        } else {
            builder.setDefaults(NotificationCompat.DEFAULT_ALL)
            builder.setVibrate(VIBRATION_PATTERN)
        }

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
     * Posts a charging threshold alert on a persisted alternating notification ID slot so Android 12-16 / OEM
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
        val nextSlot = RemoteAlertTracker.nextAlertSlot(context, sourceId)
        val prevSlot = 1 - nextSlot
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
            isOverheat = false,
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
            isOverheat = true,
        )
    }

    fun cancel(context: Context, notificationId: Int) {
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(notificationId) }
    }

    fun cancelAllForSource(context: Context, sourceId: String) {
        stopAlarmCue()
        MonitorRuntime.notifyAlertDismissed(sourceId)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(cloudFallbackId(sourceId, 0)) }
        runCatching { manager.cancel(cloudFallbackId(sourceId, 1)) }
        runCatching { manager.cancel(overheatAlertId(sourceId)) }
    }

    private val alarmCueLock = Any()

    fun triggerAlarmCueIfEnabled(context: Context, forceUrgent: Boolean = false) {
        synchronized(alarmCueLock) {
            val prefs = AppPreferences(context)
            if (!prefs.alarmOverrideEnabled) return
            val inQuietHours = !forceUrgent && QuietHoursPolicy.isQuietNow(
                enabled = prefs.quietHoursEnabled,
                startHour = prefs.quietStartHour,
                endHour = prefs.quietEndHour,
            )
            val appContext = context.applicationContext
            stopAlarmCue()

            // Hold a short CPU WakeLock so Doze cannot suspend mid-vibration or mid-chime after receiver returns.
            val pm = appContext.getSystemService(PowerManager::class.java)
            runCatching {
                alarmCueWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChargeLink:AlarmCue")?.apply {
                    setReferenceCounted(false)
                    acquire(4_500L)
                }
            }

            // Briefly light up the lockscreen (3s) when a non-quiet alert arrives while the screen is dark.
            if (!inQuietHours && pm != null && !pm.isInteractive) {
                runCatching {
                    @Suppress("DEPRECATION")
                    val flags = PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP
                    screenWakeLock = pm.newWakeLock(flags, "ChargeLink:AlertScreenWake")?.apply {
                        setReferenceCounted(false)
                        acquire(3_000L)
                    }
                }
            }

            // 1. Tactile vibration (gentle single pulse during Quiet Hours, strong alarm pattern otherwise).
            val alarmAudioAttrs = AudioAttributes.Builder()
                .setUsage(if (inQuietHours) AudioAttributes.USAGE_NOTIFICATION else AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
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
                        vibrator.vibrate(effect, alarmAudioAttrs)
                    }
                }
            }

            // During Quiet Hours, skip the loud 3.5s alarm-stream chime so sleeping users aren't startled.
            if (inQuietHours) {
                mainHandler.postDelayed(stopRingtoneRunnable, 1_200L)
                return
            }

            val audioManager = appContext.getSystemService(AudioManager::class.java)
            val audioMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
            if (
                audioMode == AudioManager.MODE_IN_CALL ||
                audioMode == AudioManager.MODE_IN_COMMUNICATION ||
                audioMode == AudioManager.MODE_RINGTONE
            ) {
                // Do not blast an alarm chime into the user's ear during an active phone or VoIP call.
                mainHandler.postDelayed(stopRingtoneRunnable, 1_500L)
                return
            }

            val notifManager = appContext.getSystemService(NotificationManager::class.java)
            val ringerNonNormal = audioManager?.ringerMode != AudioManager.RINGER_MODE_NORMAL
            val notifVolZero = (audioManager?.getStreamVolume(AudioManager.STREAM_NOTIFICATION) ?: 1) == 0
            val dndActive = (notifManager?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL) !=
                NotificationManager.INTERRUPTION_FILTER_ALL
            val channelSoundSilent = notifManager?.getNotificationChannel(NotificationChannels.ALERTS)?.sound == null
            val shouldPlayAlarmChime = forceUrgent || ringerNonNormal || notifVolZero || dndActive || channelSoundSilent
            if (!shouldPlayAlarmChime) {
                mainHandler.postDelayed(stopRingtoneRunnable, 3_000L)
                return
            }

            if (audioManager != null && audioManager.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
                MonitorRuntime.recordEvent("AUDIO", DiagnosticLevel.WARN, "Alarm stream volume is 0")
            }

            // 2. Unmistakable 3.5-second alarm-stream chime (preferring TYPE_ALARM with looping + synthesized
            // ToneGenerator fallback so Silent-Mode / silent-ringtone OEM devices NEVER fail silently).
            var played = false
            try {
                if (audioManager != null) {
                    val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(alarmAudioAttrs)
                        .build()
                    runCatching { audioManager.requestAudioFocus(focusRequest) }
                    activeAudioManager = audioManager
                    activeFocusRequest = focusRequest
                }
                val candidateUris = listOfNotNull(
                    runCatching { RingtoneManager.getActualDefaultRingtoneUri(appContext, RingtoneManager.TYPE_ALARM) }.getOrNull(),
                    runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) }.getOrNull(),
                    runCatching { RingtoneManager.getActualDefaultRingtoneUri(appContext, RingtoneManager.TYPE_NOTIFICATION) }.getOrNull(),
                    runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) }.getOrNull(),
                ).distinct()
                for (uri in candidateUris) {
                    val ringtone = runCatching { RingtoneManager.getRingtone(appContext, uri) }.getOrNull() ?: continue
                    ringtone.audioAttributes = alarmAudioAttrs
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        ringtone.isLooping = true
                    }
                    runCatching { ringtone.play() }
                    if (ringtone.isPlaying) {
                        activeRingtone = ringtone
                        played = true
                        break
                    } else {
                        runCatching { ringtone.stop() }
                    }
                }
                if (!played) {
                    played = startSynthesizedAlarmFallback()
                }
            } catch (_: Throwable) {
                if (!played) {
                    played = startSynthesizedAlarmFallback()
                }
            } finally {
                mainHandler.removeCallbacks(stopRingtoneRunnable)
                if (played) {
                    mainHandler.postDelayed(stopRingtoneRunnable, 3_500L)
                } else {
                    MonitorRuntime.recordEvent("AUDIO", DiagnosticLevel.WARN, "Alarm audio playback unavailable")
                    val focusReq = activeFocusRequest
                    val audioMgr = activeAudioManager
                    activeFocusRequest = null
                    activeAudioManager = null
                    if (focusReq != null && audioMgr != null) {
                        runCatching { audioMgr.abandonAudioFocusRequest(focusReq) }
                    }
                    mainHandler.postDelayed(stopRingtoneRunnable, 1_500L)
                }
            }
        }
    }

    /** Synthesizes a 3-pulse alarm-stream chime when OEM ringtone URIs are missing, silent, or blocked. */
    private fun startSynthesizedAlarmFallback(): Boolean {
        val generator = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 95) }.getOrNull() ?: return false
        activeToneGenerator = generator
        val thread = Thread({
            try {
                for (pulse in 0..2) {
                    if (Thread.currentThread().isInterrupted) break
                    val started = synchronized(alarmCueLock) {
                        if (activeToneGenerator !== generator) {
                            false
                        } else {
                            runCatching { generator.startTone(ToneGenerator.TONE_PROP_BEEP2, 550) }.getOrDefault(false)
                        }
                    }
                    if (!started) break
                    Thread.sleep(950L)
                }
            } catch (_: InterruptedException) {
                // Stopped cleanly by stopAlarmCue().
            } catch (_: Throwable) {
                // Ignore audio HAL errors.
            }
        }, "ChargeLink-ToneFallback").apply { isDaemon = true }
        activeToneThread = thread
        thread.start()
        return true
    }

    fun stopAlarmCue() {
        synchronized(alarmCueLock) {
            mainHandler.removeCallbacks(stopRingtoneRunnable)
            val current = activeRingtone
            activeRingtone = null
            runCatching { current?.stop() }
            val toneThread = activeToneThread
            activeToneThread = null
            runCatching { toneThread?.interrupt() }
            val toneGen = activeToneGenerator
            activeToneGenerator = null
            runCatching {
                toneGen?.stopTone()
                toneGen?.release()
            }
            val focusReq = activeFocusRequest
            val audioMgr = activeAudioManager
            activeFocusRequest = null
            activeAudioManager = null
            if (focusReq != null && audioMgr != null) {
                runCatching { audioMgr.abandonAudioFocusRequest(focusReq) }
            }
            val swl = screenWakeLock
            screenWakeLock = null
            runCatching { if (swl?.isHeld == true) swl.release() }
            val wl = alarmCueWakeLock
            alarmCueWakeLock = null
            runCatching { if (wl?.isHeld == true) wl.release() }
        }
    }

    fun cloudFallbackId(deviceId: String, slot: Int = 0): Int =
        if (slot == 0) "cloud-charge:$deviceId".hashCode() else "cloud-charge-b:$deviceId".hashCode()

    fun overheatAlertId(deviceId: String): Int = "cloud-overheat:$deviceId".hashCode()

    fun testAlertId(deviceId: String): Int = "cloud-test:$deviceId".hashCode()
}
