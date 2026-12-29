package my.fgestudio.chargelink.ui

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.monitor.WatchdogAlarmReceiver
import my.fgestudio.chargelink.notifications.NotificationChannels

fun isBatteryOptimizationDisabled(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java)
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

fun canScheduleExactAlarms(context: Context): Boolean =
    WatchdogAlarmReceiver.canUseExactAlarm(context)

fun areChargeNotificationsReady(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    val importance = chargeChannelImportance(context)
    return importance == null || importance >= NotificationManager.IMPORTANCE_HIGH
}

fun chargeChannelImportance(context: Context): Int? {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return null
    return manager.getNotificationChannel(NotificationChannels.ALERTS)?.importance
}

fun isSilentMode(context: Context): Boolean {
    val audioManager = context.getSystemService(AudioManager::class.java)
    return audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL
}

fun isAlarmVolumeZero(context: Context): Boolean = alarmStreamVolume(context) == 0

fun alarmStreamVolume(context: Context): Int {
    val audioManager = context.getSystemService(AudioManager::class.java) ?: return -1
    return audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
}

fun notificationStreamVolume(context: Context): Int {
    val audioManager = context.getSystemService(AudioManager::class.java) ?: return -1
    return audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
}

fun isDndSilencingAlarms(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    return when (manager.currentInterruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_NONE -> true
        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> {
            if (!manager.isNotificationPolicyAccessGranted) return false
            val policy = runCatching { manager.notificationPolicy }.getOrNull() ?: return false
            (policy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS) == 0
        }
        else -> false
    }
}

fun canUseFullScreenIntent(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    return runCatching { manager.canUseFullScreenIntent() }.getOrDefault(false)
}

fun openFullScreenIntentSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri))
        }
        add(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        })
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
    }
    startFirstAvailable(context, intents)
}

fun isHonorOrHuaweiOem(): Boolean {
    val maker = Build.MANUFACTURER.lowercase()
    return maker.contains("honor") || maker.contains("huawei")
}

fun isRestrictiveOem(): Boolean {
    val maker = Build.MANUFACTURER.lowercase()
    return maker.contains("honor") ||
        maker.contains("huawei") ||
        maker.contains("xiaomi") ||
        maker.contains("redmi") ||
        maker.contains("oppo") ||
        maker.contains("vivo") ||
        maker.contains("realme") ||
        maker.contains("oneplus")
}

fun openChargeNotificationSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val appNotification = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    val channelNotification = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        putExtra(Settings.EXTRA_CHANNEL_ID, NotificationChannels.ALERTS)
    }
    val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
    val ordered = if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
        listOf(channelNotification, appNotification, appDetails)
    } else {
        listOf(appNotification, channelNotification, appDetails)
    }
    startFirstAvailable(context, ordered)
}

fun openAppNotificationSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        },
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
    )
    startFirstAvailable(context, intents)
}

fun openExactAlarmSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri))
            add(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
        }
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
    }
    startFirstAvailable(context, intents)
}

fun openAppDetailsSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    startFirstAvailable(context, listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)))
}

fun openBatteryOptimizationSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
    )
    startFirstAvailable(context, intents)
}

fun openStartupManager(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent().setComponent(
            ComponentName(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.oplus.safecenter",
                "com.oplus.safecenter.permission.startup.StartupAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            ),
        ),
        Intent("huawei.intent.action.HSM_PROTECTED_APPS"),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
    )
    startFirstAvailable(context, intents)
}

fun openSoundSettings(context: Context) {
    startFirstAvailable(context, listOf(Intent(Settings.ACTION_SOUND_SETTINGS)))
}

fun startFirstAvailable(context: Context, intents: List<Intent>) {
    for (intent in intents) {
        try {
            context.startActivity(intent)
            return
        } catch (_: Exception) {
            // Try the next system settings screen.
        }
    }
}

fun localizeSyncError(context: Context, rawCodeOrMessage: String): String =
    localizeApiError(context, ApiResult.Error(message = rawCodeOrMessage, code = rawCodeOrMessage))

fun localizeApiError(context: Context, error: ApiResult.Error): String = when (error.code) {
    "NOT_CONFIGURED" -> context.getString(R.string.err_server_not_configured)
    "NOT_PAIRED" -> context.getString(R.string.err_not_paired)
    "ACCESS_KEY_REQUIRED" -> context.getString(R.string.err_access_key_required)
    "INVALID_ACCESS_KEY" -> context.getString(R.string.err_invalid_access_key)
    "ROOM_NOT_FOUND" -> context.getString(R.string.err_room_not_found)
    "PAIRING_LOCKED" -> context.getString(R.string.err_pairing_locked)
    "PAIRING_EXPIRED" -> context.getString(R.string.err_pairing_expired)
    "ROOM_FULL" -> context.getString(R.string.err_room_full)
    "RATE_LIMITED" -> context.getString(R.string.err_rate_limited)
    "UNAUTHORIZED" -> context.getString(R.string.err_unauthorized)
    "FIREBASE_NOT_CONFIGURED" -> context.getString(R.string.err_worker_firebase_missing)
    "FIREBASE_NOT_INITIALIZED" -> context.getString(R.string.err_app_firebase_missing)
    "FCM_DELIVERY_FAILED" -> context.getString(R.string.err_fcm_delivery_failed)
    "KEYSTORE_UNAVAILABLE" -> context.getString(R.string.err_keystore_unavailable)
    "KV_QUOTA_EXCEEDED" -> context.getString(R.string.err_kv_quota_exceeded)
    "WEBHOOK_NOT_CONFIGURED" -> context.getString(R.string.err_webhook_not_configured)
    "NETWORK_ERROR" -> context.getString(R.string.err_network)
    else -> error.message
}
