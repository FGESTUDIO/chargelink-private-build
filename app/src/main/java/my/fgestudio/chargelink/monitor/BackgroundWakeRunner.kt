package my.fgestudio.chargelink.monitor

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
 * [ChargeLinkRecoveryWorker] when [BatteryMonitorService] has been killed or frozen by the OEM.
 *
 * - Runs outbound upload/alert and inbound room poll CONCURRENTLY so upload latency never starves alerts.
 * - Enforces [BatteryReportPolicy] using persisted last-reported state to prevent Cloudflare KV daily
 *   write-quota exhaustion (1,000 writes/day on Free Tier) while preserving 30-min idle heartbeats.
 * - Fires authenticated same-LAN UDP alert bursts alongside Cloudflare Worker requests for <100ms delivery.
 */
object BackgroundWakeRunner {
    private const val OVERHEAT_COOLDOWN_MS = 5 * 60_000L
    private const val DIRECT_CLOUD_ALERT_HEARTBEAT_MIN = 5

    data class WakeOutcome(
        val unauthorized: Boolean = false,
        val batteryCharging: Boolean = false,
        val hasActiveThresholdPeer: Boolean = false,
        val hasNearThresholdPeer: Boolean = false,
        val hasChargingPeer: Boolean = false,
        val selfPushReady: Boolean = false,
        val pollFailed: Boolean = false,
        val shownAlert: Boolean = false,
    ) {
        fun shouldUseAlarmClock(): Boolean =
            batteryCharging || hasActiveThresholdPeer || hasNearThresholdPeer || hasChargingPeer || pollFailed

        fun recommendedWatchdogMs(): Long {
            val effectiveFcmReady = BuildConfig.FIREBASE_CONFIGURED && selfPushReady
            return if (!effectiveFcmReady) {
                when {
                    batteryCharging || hasActiveThresholdPeer || hasNearThresholdPeer -> BatteryMonitorService.DIRECT_WATCHDOG_MS
                    pollFailed -> BatteryMonitorService.ERROR_RETRY_WATCHDOG_MS
                    hasChargingPeer -> BatteryMonitorService.DIRECT_PEER_CHARGING_WATCHDOG_MS
                    else -> BatteryMonitorService.DIRECT_IDLE_WATCHDOG_MS
                }
            } else {
                when {
                    batteryCharging || hasActiveThresholdPeer -> BatteryMonitorService.CHARGING_WATCHDOG_MS
                    pollFailed -> BatteryMonitorService.ERROR_RETRY_WATCHDOG_MS
                    hasNearThresholdPeer -> BatteryMonitorService.NEAR_THRESHOLD_WATCHDOG_MS
                    hasChargingPeer -> BatteryMonitorService.PEER_CHARGING_WATCHDOG_MS
                    else -> BatteryMonitorService.IDLE_WATCHDOG_MS
                }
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

            val lanJobs = mutableListOf<kotlinx.coroutines.Job>()
            if (battery.charging && preferences.chargeSessionId == null) {
                preferences.chargeSessionId = UUID.randomUUID().toString()
            } else if (!battery.charging && preferences.chargeSessionId != null) {
                val endedSession = preferences.chargeSessionId
                preferences.endChargingSession()
                ChargeAlertNotifier.cancel(appContext, ChargeAlertNotifier.overheatAlertId(preferences.deviceId))
                LanAlertRelay.sendStopped(appContext, preferences, endedSession, battery.level)?.let { lanJobs += it }
            }

            // Wait briefly for sleeping Wi-Fi radio to re-associate on screen-off wakeups.
            val cm = appContext.getSystemService(ConnectivityManager::class.java)
            if (cm?.activeNetwork == null && wifiSettleDelayMs > 0L) {
                val deadline = System.currentTimeMillis() + wifiSettleDelayMs
                while (cm?.activeNetwork == null && System.currentTimeMillis() < deadline) {
                    delay(200L)
                }
            }

            val client = BackendClient.from(preferences, requestTimeoutMs = requestTimeoutMs)
            val nowWall = System.currentTimeMillis()
            val intervalMs = preferences.reminderIntervalMinutes * 60_000L
            // Only space cloud /v1/alerts repeats when NO paired peer relies on cloud FCM/APNs push
            // (so an Android sender paired with an iPhone or FCM peer ALWAYS honors the exact 1-4 min interval).
            val peersNeedCloudPush = preferences.lastKnownPeerPushReady
            val levelChanged = preferences.lastReportedLevel != battery.level
            val lastCloudWall = preferences.lastCloudReminderSentWallMs
            val cloudAlertGapMs = if (!peersNeedCloudPush && !levelChanged && lastCloudWall > 0L) {
                maxOf(intervalMs, DIRECT_CLOUD_ALERT_HEARTBEAT_MIN * 60_000L)
            } else {
                intervalMs
            }
            val lanReminderDue = nowWall - preferences.lastReminderSentWallMs >= intervalMs - 5_000L
            val cloudReminderDue = lastCloudWall == 0L ||
                nowWall - lastCloudWall >= cloudAlertGapMs - 5_000L

            var shownLocalOverheat = false
            val tempC = battery.temperatureC
            val overheatDue = tempC != null &&
                preferences.overheatAlertEnabled &&
                battery.charging &&
                tempC >= preferences.overheatThresholdC &&
                !MonitorRuntime.isInDisconnectGuard() &&
                (preferences.lastOverheatWallMs == 0L || nowWall - preferences.lastOverheatWallMs >= OVERHEAT_COOLDOWN_MS)

            if (overheatDue) {
                val tempLabel = String.format(Locale.US, "%.1f°C", tempC)
                preferences.lastOverheatWallMs = nowWall
                shownLocalOverheat = true
                ChargeAlertNotifier.showOverheatAlert(
                    context = appContext,
                    title = appContext.getString(R.string.alert_overheat_title, preferences.deviceName, tempLabel),
                    body = appContext.getString(R.string.alert_overheat_body, battery.level),
                    sourceId = preferences.deviceId,
                    sessionId = preferences.chargeSessionId,
                )
                val session = preferences.chargeSessionId ?: UUID.randomUUID().toString().also {
                    preferences.chargeSessionId = it
                }
                LanAlertRelay.sendOverheatAlert(appContext, preferences, battery, "overheat:$session:$nowWall")
                    ?.let { lanJobs += it }
            }

            // Run outbound upload/alert and inbound room poll CONCURRENTLY so upload latency never starves alerts.
            return coroutineScope {
                val outboundJob = async {
                    var unauth = false
                    MonitorRuntime.syncMutex.withLock {
                        if (overheatDue) {
                            val session = preferences.chargeSessionId ?: UUID.randomUUID().toString().also {
                                preferences.chargeSessionId = it
                            }
                            when (val res = client.sendOverheatAlert(preferences, battery, "overheat:$session:$nowWall")) {
                                is ApiResult.Success -> {
                                    MonitorRuntime.recordUploadSuccess(battery.level, battery.charging, fromBackground = true)
                                    MonitorRuntime.recordEvent(
                                        "THERMAL",
                                        DiagnosticLevel.OK,
                                        "Cold-wake overheat sent (${String.format(Locale.US, "%.1f°C", tempC)})",
                                    )
                                }
                                is ApiResult.Error -> {
                                    MonitorRuntime.recordUploadError(res.code ?: res.message, fromBackground = true)
                                    if (handleUnauthorizedIfNeeded(appContext, preferences, res)) unauth = true
                                }
                            }
                            if (unauth) return@withLock
                        }

                        if (battery.charging && battery.level >= preferences.threshold) {
                            val session = preferences.chargeSessionId ?: UUID.randomUUID().toString().also {
                                preferences.chargeSessionId = it
                            }
                            val eventId = "$session:$nowWall"
                            if (lanReminderDue) {
                                LanAlertRelay.sendThresholdAlert(appContext, preferences, battery, eventId, isTest = false)
                                    ?.let { lanJobs += it }
                            }
                            if (cloudReminderDue) {
                                var alertSucceeded = false
                                when (val res = client.sendThresholdAlert(preferences, battery, eventId)) {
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
                                                alertSucceeded = true
                                            } else if (retry is ApiResult.Error) {
                                                MonitorRuntime.recordUploadError(retry.code ?: retry.message, fromBackground = true)
                                                if (handleUnauthorizedIfNeeded(appContext, preferences, retry)) unauth = true
                                            }
                                        } else {
                                            alertSucceeded = true
                                        }
                                    }
                                    is ApiResult.Error -> {
                                        MonitorRuntime.recordUploadError(res.code ?: res.message, fromBackground = true)
                                        if (handleUnauthorizedIfNeeded(appContext, preferences, res)) unauth = true
                                    }
                                }
                                if (alertSucceeded) {
                                    preferences.lastReminderSentWallMs = nowWall
                                    preferences.lastCloudReminderSentWallMs = nowWall
                                    preferences.recordReportedState(battery.level, battery.charging, nowWall)
                                    MonitorRuntime.recordUploadSuccess(battery.level, battery.charging, fromBackground = true)
                                } else if (!unauth && preferences.lastReportedLevel != battery.level) {
                                    // Fallback to updateDevice() so Receiver Step-2 fallback STILL sees level >= threshold!
                                    when (val fb = client.updateDevice(preferences, battery = battery, etaMinutes = MonitorRuntime.localEtaMinutes.value)) {
                                        is ApiResult.Success -> {
                                            preferences.recordReportedState(battery.level, battery.charging, nowWall)
                                            MonitorRuntime.recordUploadSuccess(battery.level, battery.charging, fromBackground = true)
                                        }
                                        is ApiResult.Error -> {
                                            MonitorRuntime.recordUploadError(fb.code ?: fb.message, fromBackground = true)
                                            if (handleUnauthorizedIfNeeded(appContext, preferences, fb)) unauth = true
                                        }
                                    }
                                }
                            } else if (lanReminderDue) {
                                // Only advance LAN cadence — NEVER touch lastCloudReminderSentWallMs here!
                                preferences.lastReminderSentWallMs = nowWall
                            }
                        } else {
                            // Respect BatteryReportPolicy during cold-wake to prevent KV daily write exhaustion
                            // while STILL uploading 30-min idle heartbeats and unplug stops promptly.
                            val shouldSync = BatteryReportPolicy.shouldReport(
                                currentLevel = battery.level,
                                currentCharging = battery.charging,
                                threshold = preferences.threshold,
                                lastReportedLevel = preferences.lastReportedLevel,
                                lastReportedCharging = preferences.lastReportedCharging,
                                lastReportAtMs = preferences.lastReportAtMs,
                                nowMs = nowWall,
                                hasPendingStops = preferences.pendingStoppedSessions.isNotEmpty(),
                                forceSync = false,
                            )
                            if (shouldSync) {
                                when (val res = client.updateDevice(preferences, battery = battery, etaMinutes = MonitorRuntime.localEtaMinutes.value)) {
                                    is ApiResult.Success -> {
                                        preferences.recordReportedState(battery.level, battery.charging, nowWall)
                                        MonitorRuntime.recordUploadSuccess(battery.level, battery.charging, fromBackground = true)
                                    }
                                    is ApiResult.Error -> {
                                        MonitorRuntime.recordUploadError(res.code ?: res.message, fromBackground = true)
                                        if (handleUnauthorizedIfNeeded(appContext, preferences, res)) unauth = true
                                    }
                                }
                            }
                        }
                    }
                    unauth
                }

                val inboundJob = async {
                    client.roomStatus(preferences)
                }

                val outboundUnauth = outboundJob.await()
                val statusResult = inboundJob.await()
                // Ensure any local LAN UDP burst finishes transmitting before goAsync() freezes the process.
                if (lanJobs.isNotEmpty()) {
                    kotlinx.coroutines.withTimeoutOrNull(600L) {
                        lanJobs.forEach { it.join() }
                    }
                }
                if (outboundUnauth) {
                    return@coroutineScope WakeOutcome(unauthorized = true, batteryCharging = battery.charging)
                }

                when (statusResult) {
                    is ApiResult.Success -> {
                        val status = statusResult.value
                        LanAlertRelay.onRoomStatusSynced(
                            context = appContext,
                            preferences = preferences,
                            status = status,
                            allowStartListener = MonitorRuntime.running,
                        )
                        preferences.lastKnownPeerPushReady = status.devices.any {
                            it.id != preferences.deviceId && it.pushReady
                        }
                        preferences.roomCode?.let { MonitorRuntime.publishRoomStatus(it, status, fromBackground = true) }
                        val reconciled = RoomAlertReconciler.reconcile(appContext, preferences, status)
                        preferences.lastKnownSelfPushReady = reconciled.selfPushReady
                        WakeOutcome(
                            unauthorized = false,
                            batteryCharging = battery.charging,
                            hasActiveThresholdPeer = reconciled.hasActiveThresholdPeer,
                            hasNearThresholdPeer = reconciled.hasNearThresholdPeer,
                            hasChargingPeer = reconciled.hasChargingPeer,
                            selfPushReady = reconciled.selfPushReady,
                            pollFailed = false,
                            shownAlert = shownLocalOverheat || reconciled.shownCount > 0,
                        )
                    }
                    is ApiResult.Error -> {
                        MonitorRuntime.recordPollError(statusResult.code ?: statusResult.message, fromBackground = true)
                        val isUnauth = handleUnauthorizedIfNeeded(appContext, preferences, statusResult)
                        WakeOutcome(
                            unauthorized = isUnauth,
                            batteryCharging = battery.charging,
                            selfPushReady = preferences.lastKnownSelfPushReady,
                            pollFailed = true,
                            shownAlert = shownLocalOverheat,
                        )
                    }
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
            LanAlertRelay.stop()
            LanAlertRelay.clearPeers()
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
