package my.fgestudio.chargelink.monitor

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.notifications.ChargeAlertNotifier
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import my.fgestudio.chargelink.notifications.RoomAlertReconciler
import java.util.Locale
import java.util.UUID

/**
 * Shared cold-wake execution engine used by both [WatchdogAlarmReceiver] and
 * [ChargeLinkRecoveryWorker] when [BatteryMonitorService] has been killed by the OEM.
 *
 * Ensures consistent WifiLock protection, Wi-Fi re-association grace wait, overheat detection,
 * threshold reminder delivery with proper session-rotation retry verification, 401 cleanup,
 * and runtime-adaptive receiver watchdog cadence.
 */
object BackgroundWakeRunner {
    private const val OVERHEAT_COOLDOWN_MS = 5 * 60_000L

    data class WakeOutcome(
        val unauthorized: Boolean = false,
        val batteryCharging: Boolean = false,
        val hasActiveThresholdPeer: Boolean = false,
        val hasNearThresholdPeer: Boolean = false,
        val hasChargingPeer: Boolean = false,
        val selfPushReady: Boolean = false,
        val pollFailed: Boolean = false,
    ) {
        fun recommendedWatchdogMs(): Long {
            val effectiveFcmReady = BuildConfig.FIREBASE_CONFIGURED && selfPushReady
            return when {
                !effectiveFcmReady -> BatteryMonitorService.DIRECT_WATCHDOG_MS
                batteryCharging || hasActiveThresholdPeer -> BatteryMonitorService.CHARGING_WATCHDOG_MS
                pollFailed -> BatteryMonitorService.ERROR_RETRY_WATCHDOG_MS
                hasNearThresholdPeer -> BatteryMonitorService.NEAR_THRESHOLD_WATCHDOG_MS
                hasChargingPeer -> BatteryMonitorService.PEER_CHARGING_WATCHDOG_MS
                else -> BatteryMonitorService.IDLE_WATCHDOG_MS
            }
        }
    }

    suspend fun runColdWake(
        appContext: Context,
        preferences: AppPreferences,
        requestTimeoutMs: Int,
        wifiSettleDelayMs: Long = 1_200L,
    ): WakeOutcome {
        val wifiLock = acquireWifiLock(appContext)
        try {
            val raw = BatteryReader.read(appContext)
            val battery = if (MonitorRuntime.isInDisconnectGuard()) raw.copy(charging = false, powerWatts = null) else raw
            MonitorRuntime.onBatteryObservation(battery, preferences.threshold)

            if (battery.charging && preferences.chargeSessionId == null) {
                preferences.chargeSessionId = UUID.randomUUID().toString()
            } else if (!battery.charging && preferences.chargeSessionId != null) {
                preferences.endChargingSession()
                ChargeAlertNotifier.cancel(appContext, ChargeAlertNotifier.overheatAlertId(preferences.deviceId))
            }

            // Wait briefly for sleeping Wi-Fi radio to re-associate on screen-off wakeups.
            val cm = appContext.getSystemService(ConnectivityManager::class.java)
            if (cm?.activeNetwork == null && wifiSettleDelayMs > 0L) {
                delay(wifiSettleDelayMs)
            }

            val client = BackendClient.from(preferences, requestTimeoutMs = requestTimeoutMs)
            val nowWall = System.currentTimeMillis()
            val intervalMs = preferences.reminderIntervalMinutes * 60_000L
            val reminderDue = nowWall - preferences.lastReminderSentWallMs >= intervalMs - 5_000L
            var unauthorized = false

            // 1. Check thermal overheat protection even while FGS was dead.
            val tempC = battery.temperatureC
            if (tempC != null &&
                preferences.overheatAlertEnabled &&
                battery.charging &&
                tempC >= preferences.overheatThresholdC &&
                !MonitorRuntime.isInDisconnectGuard() &&
                (preferences.lastOverheatWallMs == 0L || nowWall - preferences.lastOverheatWallMs >= OVERHEAT_COOLDOWN_MS)
            ) {
                val tempLabel = String.format(Locale.US, "%.1f°C", tempC)
                preferences.lastOverheatWallMs = nowWall
                ChargeAlertNotifier.showOverheatAlert(
                    context = appContext,
                    title = appContext.getString(R.string.alert_overheat_title, preferences.deviceName, tempLabel),
                    body = appContext.getString(R.string.alert_overheat_body, battery.level),
                    sourceId = preferences.deviceId,
                    sessionId = preferences.chargeSessionId,
                )
                MonitorRuntime.syncMutex.withLock {
                    val session = preferences.chargeSessionId ?: UUID.randomUUID().toString().also {
                        preferences.chargeSessionId = it
                    }
                    when (val res = client.sendOverheatAlert(preferences, battery, "overheat:$session:$nowWall")) {
                        is ApiResult.Success -> {
                            MonitorRuntime.recordEvent("THERMAL", DiagnosticLevel.OK, "Cold-wake overheat sent ($tempLabel)")
                        }
                        is ApiResult.Error -> {
                            MonitorRuntime.recordUploadError(res.code ?: res.message, fromBackground = true)
                            if (handleUnauthorizedIfNeeded(appContext, preferences, res)) {
                                unauthorized = true
                            }
                        }
                    }
                }
                if (unauthorized) return WakeOutcome(unauthorized = true, batteryCharging = battery.charging)
            }

            // 2. Upload threshold reminder or charging/stop status under syncMutex.
            MonitorRuntime.syncMutex.withLock {
                if (battery.charging && battery.level >= preferences.threshold && reminderDue) {
                    val session = preferences.chargeSessionId ?: UUID.randomUUID().toString().also {
                        preferences.chargeSessionId = it
                    }
                    when (val res = client.sendThresholdAlert(preferences, battery, "$session:$nowWall")) {
                        is ApiResult.Success -> {
                            val rejected = res.value.reason == "charging_cycle_stopped" ||
                                res.value.reason == "not_charging_at_threshold"
                            if (rejected) {
                                val freshSession = UUID.randomUUID().toString()
                                preferences.chargeSessionId = freshSession
                                val retry = client.sendThresholdAlert(
                                    preferences,
                                    battery,
                                    "$freshSession:${System.currentTimeMillis()}",
                                )
                                if (retry is ApiResult.Success &&
                                    retry.value.reason != "charging_cycle_stopped" &&
                                    retry.value.reason != "not_charging_at_threshold"
                                ) {
                                    preferences.lastReminderSentWallMs = nowWall
                                    MonitorRuntime.recordUploadSuccess(battery.level, battery.charging, fromBackground = true)
                                } else if (retry is ApiResult.Error) {
                                    MonitorRuntime.recordUploadError(retry.code ?: retry.message, fromBackground = true)
                                    if (handleUnauthorizedIfNeeded(appContext, preferences, retry)) {
                                        unauthorized = true
                                    }
                                }
                            } else {
                                preferences.lastReminderSentWallMs = nowWall
                                MonitorRuntime.recordUploadSuccess(battery.level, battery.charging, fromBackground = true)
                            }
                        }
                        is ApiResult.Error -> {
                            MonitorRuntime.recordUploadError(res.code ?: res.message, fromBackground = true)
                            if (handleUnauthorizedIfNeeded(appContext, preferences, res)) {
                                unauthorized = true
                            }
                        }
                    }
                } else if (preferences.pendingStoppedSessions.isNotEmpty() || battery.charging) {
                    when (val res = client.updateDevice(preferences, battery = battery, etaMinutes = MonitorRuntime.localEtaMinutes.value)) {
                        is ApiResult.Success -> MonitorRuntime.recordUploadSuccess(battery.level, battery.charging, fromBackground = true)
                        is ApiResult.Error -> {
                            MonitorRuntime.recordUploadError(res.code ?: res.message, fromBackground = true)
                            if (handleUnauthorizedIfNeeded(appContext, preferences, res)) {
                                unauthorized = true
                            }
                        }
                    }
                }
            }
            if (unauthorized) return WakeOutcome(unauthorized = true, batteryCharging = battery.charging)

            // 3. Poll room status & reconcile alerts.
            return when (val status = client.roomStatus(preferences)) {
                is ApiResult.Success -> {
                    preferences.roomCode?.let { MonitorRuntime.publishRoomStatus(it, status.value, fromBackground = true) }
                    val reconciled = RoomAlertReconciler.reconcile(appContext, preferences, status.value)
                    preferences.lastKnownSelfPushReady = reconciled.selfPushReady
                    WakeOutcome(
                        unauthorized = false,
                        batteryCharging = battery.charging,
                        hasActiveThresholdPeer = reconciled.hasActiveThresholdPeer,
                        hasNearThresholdPeer = reconciled.hasNearThresholdPeer,
                        hasChargingPeer = reconciled.hasChargingPeer,
                        selfPushReady = reconciled.selfPushReady,
                        pollFailed = false,
                    )
                }
                is ApiResult.Error -> {
                    MonitorRuntime.recordPollError(status.code ?: status.message, fromBackground = true)
                    val isUnauth = handleUnauthorizedIfNeeded(appContext, preferences, status)
                    WakeOutcome(
                        unauthorized = isUnauth,
                        batteryCharging = battery.charging,
                        selfPushReady = preferences.lastKnownSelfPushReady,
                        pollFailed = true,
                    )
                }
            }
        } finally {
            runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
        }
    }

    private fun handleUnauthorizedIfNeeded(
        appContext: Context,
        preferences: AppPreferences,
        err: ApiResult.Error,
    ): Boolean {
        if (err.httpStatus == 401 && err.code == "UNAUTHORIZED") {
            preferences.leaveRoom()
            MonitorRuntime.clearRoomStatus()
            RemoteAlertTracker.clear(appContext)
            WatchdogAlarmReceiver.cancel(appContext)
            ChargeLinkRecoveryWorker.cancelAll(appContext)
            return true
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun acquireWifiLock(appContext: Context): WifiManager.WifiLock? {
        return runCatching {
            val wm = appContext.getSystemService(WifiManager::class.java) ?: return null
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wm.createWifiLock(mode, "ChargeLink:ColdWakeWifi").apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    }
}
