package my.fgestudio.chargelink.monitor

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.notifications.ChargeAlertNotifier
import my.fgestudio.chargelink.notifications.NotificationChannels
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import my.fgestudio.chargelink.notifications.RoomAlertReconciler
import java.util.Locale
import java.util.UUID

class BatteryMonitorService : Service() {
    private enum class AlertSendOutcome { SENT, RETRY_SOON, STOPPED }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        MonitorRuntime.recordEvent(
            "SVC",
            DiagnosticLevel.WARN,
            "Unhandled coroutine error: ${throwable.javaClass.simpleName}",
        )
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)
    private val updates = Channel<Boolean>(Channel.CONFLATED)
    private val alertLock = Mutex()
    private val pollLock = Mutex()
    private lateinit var preferences: AppPreferences
    @Volatile private var lastSnapshot: BatterySnapshot? = null
    private var lastReportedLevel: Int? = null
    private var lastReportedCharging: Boolean? = null
    private var lastReportAt = 0L
    private var lastNotificationKey = ""
    @Volatile private var lastNetPollElapsedMs = 0L
    @Volatile private var lastScreenPollElapsedMs = 0L
    @Volatile private var lastReminderSentElapsedMs = 0L
    @Volatile private var lastCloudReminderSentElapsedMs = 0L
    @Volatile private var lastOverheatAlertElapsedMs = 0L
    @Volatile private var lastOverheatCloudAttemptElapsedMs = 0L
    @Volatile private var lastOverheatCloudSentElapsedMs = 0L
    @Volatile private var reachedPeerName: String? = null
    @Volatile private var reachedPeerLevel: Int? = null
    private var plugDebounceUntilElapsedMs = 0L
    private var reminderJob: Job? = null
    private var plugDebounceSyncJob: Job? = null
    private var stopFlushJob: Job? = null
    private var reminderIntervalSnapshotMin = 2
    private var lastSeenThreshold = -1
    private var consecutiveAlertFailures = 0
    private var fastFallback = false
    private var hasNearThresholdPeer = false
    private var hasChargingPeer = false
    private var selfPushReady = false
    private var lastPollFailed = false
    private var modernBackend = false
    private var initialized = false
    private var connectivity: ConnectivityManager? = null
    private var chargingWakeLock: PowerManager.WakeLock? = null
    private var chargingWifiLock: WifiManager.WifiLock? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            LanAlertRelay.start(this@BatteryMonitorService)
            LanAlertRelay.announceHello(this@BatteryMonitorService)
            if (preferences.pendingStoppedSessions.isNotEmpty() || lastSnapshot?.charging == true) {
                acquireShortHandoffWakeLock()
                updates.trySend(true)
            }
            val nowElapsed = SystemClock.elapsedRealtime()
            if (nowElapsed - lastNetPollElapsedMs >= 10_000L) {
                lastNetPollElapsedMs = nowElapsed
                scope.launch {
                    withBoundedWakeLock(active = true, tag = "ChargeLink:NetPoll", holdWifi = true) {
                        maybeDispatchDueReminderOnWake()
                        pollRemoteThresholds()
                        scheduleNextWatchdog()
                    }
                }
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val action = intent.action
            if (
                action == Intent.ACTION_SCREEN_ON ||
                action == Intent.ACTION_USER_PRESENT ||
                action == PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED
            ) {
                if (action == PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED) {
                    val pm = context.getSystemService(PowerManager::class.java)
                    if (pm?.isDeviceIdleMode == true) return
                }
                val raw = BatteryReader.read(context)
                val effective = if (MonitorRuntime.isInDisconnectGuard()) raw.copy(charging = false) else raw
                handleBattery(effective)
                if (nowElapsed - lastScreenPollElapsedMs >= SCREEN_WAKE_POLL_DEBOUNCE_MS) {
                    lastScreenPollElapsedMs = nowElapsed
                    scope.launch {
                        withBoundedWakeLock(
                            active = action == PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED || effective.charging,
                            tag = "ChargeLink:ScreenWakePoll",
                            timeoutMs = 15_000L,
                            holdWifi = true,
                        ) {
                            maybeDispatchDueReminderOnWake()
                            pollRemoteThresholds()
                            scheduleNextWatchdog()
                        }
                    }
                }
                return
            }
            if (action == Intent.ACTION_POWER_CONNECTED) {
                MonitorRuntime.disconnectedGuardUntilMs = 0L
            }
            val stopping = action == Intent.ACTION_POWER_DISCONNECTED || action == Intent.ACTION_SHUTDOWN
            if (stopping) {
                // Guard against stale sticky ACTION_BATTERY_CHANGED broadcasts still carrying plugged!=0
                // right after a wall switch or charger is turned off.
                MonitorRuntime.disconnectedGuardUntilMs = nowElapsed + DISCONNECT_GUARD_MS
            }
            val current = BatteryReader.read(context, intent.takeIf { action == Intent.ACTION_BATTERY_CHANGED })
            val effective = if (stopping || MonitorRuntime.isInDisconnectGuard()) {
                current.copy(charging = false)
            } else {
                current
            }
            if (stopping || action == Intent.ACTION_POWER_CONNECTED) {
                acquireShortHandoffWakeLock()
                MonitorRuntime.recordEvent(
                    "POWER",
                    DiagnosticLevel.INFO,
                    "${if (stopping) "Unplugged" else "Plugged"} at ${effective.level}% (p=${current.plugged}, s=${current.status})",
                )
            }
            handleBattery(effective, forceSync = stopping || action == Intent.ACTION_POWER_CONNECTED)
        }
    }

    override fun onCreate() {
        super.onCreate()
        MonitorRuntime.init(this)
        preferences = AppPreferences(this)
        selfPushReady = preferences.lastKnownSelfPushReady
        lastSeenThreshold = preferences.threshold
        lastReportedLevel = preferences.lastReportedLevel
        lastReportedCharging = preferences.lastReportedCharging
        lastReportAt = preferences.lastReportAtMs
        val initialSnapshot = BatteryReader.read(this)
        val startResult = runCatching {
            startInForeground(initialSnapshot)
        }
        val startedForeground = startResult.isSuccess
        if (!preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) {
            if (startedForeground) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
            WatchdogAlarmReceiver.cancel(this)
            ChargeLinkRecoveryWorker.cancelAll(this)
            stopSelf()
            return
        }
        if (!startedForeground) {
            // Android 12-16 may block background FGS restart after process death; keep watchdog & WorkManager alive!
            MonitorRuntime.recordEvent(
                "SVC",
                DiagnosticLevel.WARN,
                "FGS start blocked: ${startResult.exceptionOrNull()?.javaClass?.simpleName ?: "unknown"}",
            )
            WatchdogAlarmReceiver.schedule(this, DIRECT_WATCHDOG_MS, useAlarmClock = true)
            ChargeLinkRecoveryWorker.ensureScheduled(this)
            stopSelf()
            return
        }
        initialized = true
        MonitorRuntime.running = true
        MonitorRuntime.recordEvent("SVC", DiagnosticLevel.OK, "Monitor started (${initialSnapshot.level}%)")
        ChargeLinkRecoveryWorker.ensureScheduled(this)
        LanAlertRelay.start(this)
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SHUTDOWN)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(batteryReceiver, filter)
        }
        connectivity = getSystemService(ConnectivityManager::class.java)
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        scope.launch { reportUpdates() }
        scope.launch {
            while (isActive) {
                val raw = BatteryReader.read(this@BatteryMonitorService)
                val guarded = if (MonitorRuntime.isInDisconnectGuard()) raw.copy(charging = false) else raw
                handleBattery(guarded)
                val effectiveFcmReady = BuildConfig.FIREBASE_CONFIGURED && selfPushReady
                withBoundedWakeLock(
                    active = !effectiveFcmReady || guarded.charging || fastFallback || hasNearThresholdPeer,
                    tag = "ChargeLink:LoopPoll",
                    holdWifi = true,
                ) {
                    pollRemoteThresholds()
                    scheduleNextWatchdog()
                }
                delay(computeLoopPollDelayMs())
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP_MONITOR) {
            flushStopAndShutdown()
            return START_NOT_STICKY
        }
        stopFlushJob?.cancel()
        stopFlushJob = null
        if (!preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) {
            releaseChargingKeepAlive()
            LanAlertRelay.stop()
            WatchdogAlarmReceiver.cancel(this)
            ChargeLinkRecoveryWorker.cancelAll(this)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!initialized) {
            // Never cancel watchdog if monitoring IS enabled but FGS start failed in onCreate().
            releaseChargingKeepAlive()
            WatchdogAlarmReceiver.schedule(this, DIRECT_WATCHDOG_MS, useAlarmClock = true)
            stopSelf()
            return START_NOT_STICKY
        }
        val forceSync = action == ACTION_REFRESH_CONFIG || intent == null
        if (forceSync) {
            LanAlertRelay.start(this)
        }
        val raw = BatteryReader.read(this)
        val guarded = if (MonitorRuntime.isInDisconnectGuard()) raw.copy(charging = false) else raw

        if (action == ACTION_WAKE_POLL) {
            // Arm safety-floor next watchdog IMMEDIATELY before any network work so the chain can never die.
            scheduleNextWatchdog()
            handleBattery(guarded, forceSync = false, enqueueSync = false)
            LanAlertRelay.announceHello(this)
            scope.launch {
                withBoundedWakeLock(
                    active = true,
                    tag = "ChargeLink:WakePoll",
                    timeoutMs = WAKELOCK_TIMEOUT_MS,
                    holdWifi = true,
                ) {
                    MonitorRuntime.releaseHandoffWakeLock()
                    try {
                        coroutineScope {
                            val outboundJob = async {
                                val nowElapsed = SystemClock.elapsedRealtime()
                                val inPlugDebounce = guarded.charging && nowElapsed < plugDebounceUntilElapsedMs
                                val intervalMs = preferences.reminderIntervalMinutes * 60_000L
                                val reminderDueNow = guarded.charging &&
                                    guarded.level >= preferences.threshold &&
                                    !inPlugDebounce &&
                                    (lastReminderSentElapsedMs == 0L || nowElapsed - lastReminderSentElapsedMs >= intervalMs - 2_000L)

                                if (reminderDueNow) {
                                    maybeDispatchDueReminderOnWake()
                                } else {
                                    val needsStatusSync = !inPlugDebounce && BatteryReportPolicy.shouldReport(
                                        currentLevel = guarded.level,
                                        currentCharging = guarded.charging,
                                        threshold = preferences.threshold,
                                        lastReportedLevel = lastReportedLevel,
                                        lastReportedCharging = lastReportedCharging,
                                        lastReportAtMs = lastReportAt,
                                        nowMs = System.currentTimeMillis(),
                                        hasPendingStops = preferences.pendingStoppedSessions.isNotEmpty(),
                                        forceSync = guarded.charging && guarded.level != lastReportedLevel,
                                    )
                                    if (needsStatusSync) {
                                        uploadLatestStatusNow()
                                    }
                                    maybeDispatchDueReminderOnWake()
                                }
                            }
                            val inboundJob = async {
                                pollRemoteThresholds()
                            }
                            outboundJob.await()
                            inboundJob.await()
                        }
                    } finally {
                        // Refine watchdog interval WHILE WakeLock is still held!
                        scheduleNextWatchdog()
                    }
                }
            }
        } else {
            handleBattery(guarded, forceSync = forceSync)
            scheduleNextWatchdog()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (preferences.monitorEnabled && preferences.isPaired && preferences.isBackendConfigured) {
            MonitorRuntime.recordEvent("SVC", DiagnosticLevel.WARN, "Task swiped from Recents — re-arming watchdog")
            WatchdogAlarmReceiver.schedule(this, DIRECT_WATCHDOG_MS, useAlarmClock = true)
            ChargeLinkRecoveryWorker.ensureScheduled(this)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        MonitorRuntime.running = false
        releaseChargingKeepAlive()
        LanAlertRelay.stop()
        MonitorRuntime.releaseHandoffWakeLock()
        if (!preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) {
            WatchdogAlarmReceiver.cancel(this)
            ChargeLinkRecoveryWorker.cancelAll(this)
        } else {
            MonitorRuntime.recordEvent("SVC", DiagnosticLevel.WARN, "Service destroyed — watchdog & WorkManager armed")
            WatchdogAlarmReceiver.schedule(this, DIRECT_WATCHDOG_MS, useAlarmClock = true)
            ChargeLinkRecoveryWorker.ensureScheduled(this)
        }
        if (initialized) {
            runCatching { unregisterReceiver(batteryReceiver) }
            runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        }
        stopFlushJob?.cancel()
        plugDebounceSyncJob?.cancel()
        reminderJob?.cancel()
        updates.close()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun flushStopAndShutdown() {
        releaseChargingKeepAlive()
        LanAlertRelay.stop()
        WatchdogAlarmReceiver.cancel(this)
        ChargeLinkRecoveryWorker.cancelAll(this)
        plugDebounceSyncJob?.cancel()
        reminderJob?.cancel()
        stopFlushJob?.cancel()
        if (!initialized || !preferences.isPaired || !preferences.isBackendConfigured) {
            stopSelf()
            return
        }
        stopFlushJob = scope.launch {
            withBoundedWakeLock(active = true, tag = "ChargeLink:StopFlush", holdWifi = true) {
                if (preferences.monitorEnabled) return@withBoundedWakeLock
                val endedSession = preferences.chargeSessionId
                if (endedSession != null) {
                    preferences.endChargingSession()
                }
                val snapshot = BatteryReader.read(this@BatteryMonitorService).copy(charging = false, powerWatts = null)
                LanAlertRelay.sendStopped(this@BatteryMonitorService, preferences, endedSession, snapshot.level)
                val stopped = preferences.pendingStoppedSessions
                for (attempt in 0..1) {
                    if (preferences.monitorEnabled) return@withBoundedWakeLock
                    val res = MonitorRuntime.syncMutex.withLock {
                        if (preferences.monitorEnabled) return@withLock ApiResult.Success(Unit)
                        BackendClient.from(preferences, requestTimeoutMs = 6_000).updateDevice(
                            preferences = preferences,
                            battery = snapshot,
                            stoppedSessions = stopped,
                        )
                    }
                    if (res is ApiResult.Success) break
                    if (attempt == 0) delay(1_500L)
                }
            }
            if (!preferences.monitorEnabled) {
                stopSelf()
            }
        }
    }

    /**
     * Schedules an adaptive Doze-safe AlarmManager wake-up via [WatchdogAlarmReceiver]:
     * - Uses `setAlarmClock()` whenever this device or a paired peer is charging/near-threshold/recovering.
     * - Drops to `setExactAndAllowWhileIdle()` when ALL devices are idle so Honor PowerGenie never flags
     *   24/7 lock-screen alarm spam, while same-LAN instant UDP alerts still arrive in <100ms.
     */
    private fun scheduleNextWatchdog() {
        if (!initialized || !preferences.monitorEnabled || !preferences.isPaired || !preferences.isBackendConfigured) {
            WatchdogAlarmReceiver.cancel(this)
            return
        }
        val effectiveFcmReady = BuildConfig.FIREBASE_CONFIGURED && selfPushReady
        val selfCharging = lastSnapshot?.charging == true
        val useAlarmClock = selfCharging || fastFallback || hasNearThresholdPeer || hasChargingPeer || lastPollFailed
        val intervalMs = if (!effectiveFcmReady) {
            when {
                selfCharging || fastFallback || hasNearThresholdPeer -> DIRECT_WATCHDOG_MS
                lastPollFailed -> ERROR_RETRY_WATCHDOG_MS
                hasChargingPeer -> DIRECT_PEER_CHARGING_WATCHDOG_MS
                else -> DIRECT_IDLE_WATCHDOG_MS
            }
        } else {
            when {
                selfCharging || fastFallback -> CHARGING_WATCHDOG_MS
                lastPollFailed -> ERROR_RETRY_WATCHDOG_MS
                hasNearThresholdPeer -> NEAR_THRESHOLD_WATCHDOG_MS
                hasChargingPeer -> PEER_CHARGING_WATCHDOG_MS
                else -> IDLE_WATCHDOG_MS
            }
        }
        WatchdogAlarmReceiver.schedule(this, intervalMs, useAlarmClock = useAlarmClock)
    }

    private fun computeLoopPollDelayMs(): Long {
        val effectiveFcmReady = BuildConfig.FIREBASE_CONFIGURED && selfPushReady
        return when {
            !effectiveFcmReady -> DIRECT_POLL_INTERVAL_MS
            lastSnapshot?.charging == true -> CHARGING_POLL_INTERVAL_MS
            fastFallback -> FALLBACK_POLL_INTERVAL_MS
            lastPollFailed -> ERROR_RETRY_WATCHDOG_MS
            hasNearThresholdPeer -> NEAR_THRESHOLD_WATCHDOG_MS
            hasChargingPeer -> PEER_CHARGING_WATCHDOG_MS
            modernBackend -> IDLE_POLL_INTERVAL_MS
            else -> LEGACY_IDLE_POLL_INTERVAL_MS
        }
    }

    private fun handleBattery(
        snapshot: BatterySnapshot,
        forceSync: Boolean = false,
        enqueueSync: Boolean = true,
    ) {
        val wasCharging = lastSnapshot?.charging == true
        val chargingStateChanged = lastSnapshot != null && wasCharging != snapshot.charging
        val newlyConnected = !wasCharging && snapshot.charging
        val nowElapsed = SystemClock.elapsedRealtime()
        val currentThreshold = preferences.threshold
        if (lastSeenThreshold != -1 && currentThreshold > lastSeenThreshold && snapshot.level < currentThreshold) {
            // User raised the threshold above the current battery level while charging; reset reminder cooldown
            // so reaching the newly raised threshold fires immediately without waiting for the old interval.
            lastReminderSentElapsedMs = 0L
            lastCloudReminderSentElapsedMs = 0L
            preferences.lastReminderSentWallMs = 0L
        }
        lastSeenThreshold = currentThreshold
        lastSnapshot = snapshot
        MonitorRuntime.onBatteryObservation(snapshot, currentThreshold)
        syncChargingKeepAlive(snapshot.charging)
        if (snapshot.charging) {
            if (preferences.chargeSessionId == null) {
                preferences.chargeSessionId = UUID.randomUUID().toString()
            }
        } else {
            plugDebounceUntilElapsedMs = 0L
            lastReminderSentElapsedMs = 0L
            lastCloudReminderSentElapsedMs = 0L
            lastOverheatAlertElapsedMs = 0L
            lastOverheatCloudAttemptElapsedMs = 0L
            lastOverheatCloudSentElapsedMs = 0L
            consecutiveAlertFailures = 0
            ChargeAlertNotifier.cancel(this, ChargeAlertNotifier.overheatAlertId(preferences.deviceId))
            plugDebounceSyncJob?.cancel()
            plugDebounceSyncJob = null
            reminderJob?.cancel()
            reminderJob = null
            val endedSession = preferences.chargeSessionId
            if (endedSession != null) {
                preferences.endChargingSession()
                LanAlertRelay.sendStopped(this, preferences, endedSession, snapshot.level)
            } else if (wasCharging) {
                LanAlertRelay.sendStopped(this, preferences, null, snapshot.level)
            }
        }

        if (chargingStateChanged) {
            scheduleNextWatchdog()
        }

        refreshMonitorNotification(snapshot, currentThreshold)

        // Check battery thermal overheat protection while actively charging.
        val tempC = snapshot.temperatureC
        if (
            preferences.overheatAlertEnabled &&
            snapshot.charging &&
            tempC != null &&
            tempC >= preferences.overheatThresholdC &&
            !MonitorRuntime.isInDisconnectGuard()
        ) {
            val localDue = lastOverheatAlertElapsedMs == 0L || nowElapsed - lastOverheatAlertElapsedMs >= OVERHEAT_COOLDOWN_MS
            val cloudRetryDue = !localDue &&
                lastOverheatCloudSentElapsedMs == 0L &&
                nowElapsed - lastOverheatCloudAttemptElapsedMs >= OVERHEAT_CLOUD_RETRY_COOLDOWN_MS
            if (localDue) {
                lastOverheatAlertElapsedMs = nowElapsed
                lastOverheatCloudAttemptElapsedMs = nowElapsed
                lastOverheatCloudSentElapsedMs = 0L
                dispatchOverheatAlert(snapshot, tempC, showLocal = true)
            } else if (cloudRetryDue) {
                lastOverheatCloudAttemptElapsedMs = nowElapsed
                dispatchOverheatAlert(snapshot, tempC, showLocal = false)
            }
        }

        // If newly connected while already >= threshold, debounce cloud KV status write by 4s
        // so wall-switch / GaN charger capacitor flickers never publish a transient charging=true state.
        if (newlyConnected && snapshot.level >= currentThreshold) {
            plugDebounceUntilElapsedMs = nowElapsed + PLUG_IN_DEBOUNCE_MS
            plugDebounceSyncJob?.cancel()
            plugDebounceSyncJob = scope.launch {
                withBoundedWakeLock(active = true, tag = "ChargeLink:PlugDebounce", timeoutMs = 8_000L) {
                    delay(PLUG_IN_DEBOUNCE_MS)
                }
                plugDebounceUntilElapsedMs = 0L
                val stable = BatteryReader.read(this@BatteryMonitorService)
                if (
                    stable.charging &&
                    lastSnapshot?.charging == true &&
                    !MonitorRuntime.isInDisconnectGuard() &&
                    reminderJob?.isActive != true
                ) {
                    acquireShortHandoffWakeLock()
                    updates.trySend(true)
                }
            }
        } else if (snapshot.charging && nowElapsed < plugDebounceUntilElapsedMs && !forceSync) {
            // Suppress companion ACTION_BATTERY_CHANGED broadcasts arriving ~50ms after ACTION_POWER_CONNECTED
            // during the 4-second anti-flicker window.
        } else if (enqueueSync) {
            val crossingThresholdNow = snapshot.charging &&
                snapshot.level >= currentThreshold &&
                lastReminderSentElapsedMs == 0L &&
                !forceSync
            val shouldSync = !crossingThresholdNow && BatteryReportPolicy.shouldReport(
                currentLevel = snapshot.level,
                currentCharging = snapshot.charging,
                threshold = currentThreshold,
                lastReportedLevel = lastReportedLevel,
                lastReportedCharging = lastReportedCharging,
                lastReportAtMs = lastReportAt,
                nowMs = System.currentTimeMillis(),
                hasPendingStops = preferences.pendingStoppedSessions.isNotEmpty(),
                forceSync = forceSync || (wasCharging && !snapshot.charging),
            )
            if (shouldSync) {
                acquireShortHandoffWakeLock()
                updates.trySend(forceSync)
            }
        }
        updateReminderLoop(snapshot, newlyConnected = newlyConnected)
    }

    private fun dispatchOverheatAlert(snapshot: BatterySnapshot, tempC: Float, showLocal: Boolean = true) {
        val tempLabel = String.format(Locale.US, "%.1f°C", tempC)
        val sessionForLan = preferences.chargeSessionId ?: UUID.randomUUID().toString().also {
            preferences.chargeSessionId = it
        }
        val lanEventId = "overheat:$sessionForLan:${System.currentTimeMillis()}"
        if (showLocal) {
            MonitorRuntime.recordEvent("THERMAL", DiagnosticLevel.WARN, "Overheat $tempLabel at ${snapshot.level}%")
            ChargeAlertNotifier.showOverheatAlert(
                context = this,
                title = getString(R.string.alert_overheat_title, preferences.deviceName, tempLabel),
                body = getString(R.string.alert_overheat_body, snapshot.level),
                sourceId = preferences.deviceId,
                sessionId = sessionForLan,
            )
            LanAlertRelay.sendOverheatAlert(this, preferences, snapshot, lanEventId)
        }
        if (!preferences.isPaired || !preferences.isBackendConfigured) return
        scope.launch {
            withBoundedWakeLock(active = true, tag = "ChargeLink:OverheatAlert", timeoutMs = 18_000L, holdWifi = true) {
                awaitActiveNetwork(maxWaitMs = 2_000L)
                for (attempt in 0..1) {
                    val res = MonitorRuntime.syncMutex.withLock {
                        val latest = BatteryReader.read(this@BatteryMonitorService)
                        if (!latest.charging || lastSnapshot?.charging != true || MonitorRuntime.isInDisconnectGuard()) {
                            return@withLock null
                        }
                        val session = preferences.chargeSessionId ?: sessionForLan
                        val eventId = if (attempt == 0) lanEventId else "overheat:$session:${System.currentTimeMillis()}"
                        BackendClient.from(preferences, requestTimeoutMs = 6_000)
                            .sendOverheatAlert(preferences, latest, eventId)
                    } ?: return@withBoundedWakeLock
                    if (res is ApiResult.Success) {
                        lastOverheatCloudSentElapsedMs = SystemClock.elapsedRealtime()
                        preferences.lastOverheatWallMs = System.currentTimeMillis()
                        MonitorRuntime.recordUploadSuccess(
                            lastSnapshot?.level ?: BatteryReader.read(this@BatteryMonitorService).level,
                            true,
                            fromBackground = true,
                        )
                        MonitorRuntime.recordEvent(
                            "THERMAL",
                            DiagnosticLevel.OK,
                            "Overheat sent (fcm=${res.value.sent}, poll=${res.value.queuedForPoll})",
                        )
                        return@withBoundedWakeLock
                    }
                    if (res is ApiResult.Error) {
                        MonitorRuntime.recordUploadError(res.code ?: res.message, fromBackground = true)
                        if (handleUnauthorizedIfNeeded(res)) return@withBoundedWakeLock
                    }
                    if (attempt == 0) delay(2_000L)
                }
            }
        }
    }

    private suspend fun reportUpdates() {
        for (ignored in updates) {
            if (!preferences.isPaired || !preferences.isBackendConfigured) continue
            val urgentUnplug = preferences.pendingStoppedSessions.isNotEmpty() || lastSnapshot?.charging == false
            withBoundedWakeLock(
                active = urgentUnplug || lastSnapshot?.charging == true,
                tag = "ChargeLink:StatusSync",
                timeoutMs = WAKELOCK_TIMEOUT_MS,
                holdWifi = true,
            ) {
                MonitorRuntime.releaseHandoffWakeLock()
                uploadLatestStatusNow()
            }
        }
    }

    private suspend fun uploadLatestStatusNow() {
        if (!preferences.isPaired || !preferences.isBackendConfigured) return
        if (lastSnapshot?.charging == true) {
            syncChargingKeepAlive(true)
        }
        awaitActiveNetwork(maxWaitMs = 2_000L)
        for (attempt in 0..2) {
            val (result, sentSnapshot) = MonitorRuntime.syncMutex.withLock {
                val snapshot = lastSnapshot ?: BatteryReader.read(this@BatteryMonitorService)
                if (snapshot.charging && preferences.chargeSessionId == null) {
                    preferences.chargeSessionId = UUID.randomUUID().toString()
                }
                val stopped = preferences.pendingStoppedSessions
                val response = BackendClient.from(preferences, requestTimeoutMs = 6_000).updateDevice(
                    preferences = preferences,
                    battery = snapshot,
                    stoppedSessions = stopped,
                    etaMinutes = MonitorRuntime.localEtaMinutes.value,
                )
                Pair(response, snapshot)
            }
            if (result is ApiResult.Success) {
                val nowWall = System.currentTimeMillis()
                lastReportAt = nowWall
                lastReportedLevel = sentSnapshot.level
                lastReportedCharging = sentSnapshot.charging
                preferences.recordReportedState(sentSnapshot.level, sentSnapshot.charging, nowWall)
                MonitorRuntime.recordUploadSuccess(sentSnapshot.level, sentSnapshot.charging, fromBackground = true)
                val current = lastSnapshot
                val stateChanged = current != null && (
                    current.level != sentSnapshot.level || current.charging != sentSnapshot.charging
                )
                if (stateChanged || preferences.pendingStoppedSessions.isNotEmpty()) {
                    acquireShortHandoffWakeLock()
                    updates.trySend(true)
                }
                break
            }
            if (result is ApiResult.Error) {
                MonitorRuntime.recordUploadError(result.code ?: result.message, fromBackground = true)
                if (handleUnauthorizedIfNeeded(result)) {
                    break
                }
            }
            if (attempt < 2) {
                val backoffMs = if (attempt == 0) 2_500L else 5_000L
                val startedWait = SystemClock.elapsedRealtime()
                while (SystemClock.elapsedRealtime() - startedWait < backoffMs) {
                    if (preferences.pendingStoppedSessions.isNotEmpty() && sentSnapshot.charging) break
                    delay(500L)
                }
            }
        }
    }

    private suspend fun maybeDispatchDueReminderOnWake() {
        if (alertLock.isLocked) return
        val current = BatteryReader.read(this)
        val chargingStable = current.charging && lastSnapshot?.charging == true && !MonitorRuntime.isInDisconnectGuard()
        if (!chargingStable || current.level < preferences.threshold || !preferences.isPaired || !preferences.isBackendConfigured) {
            return
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed < plugDebounceUntilElapsedMs) return
        val intervalMs = preferences.reminderIntervalMinutes * 60_000L
        if (lastReminderSentElapsedMs > 0L && nowElapsed - lastReminderSentElapsedMs < intervalMs - 2_000L) {
            return
        }
        val session = preferences.chargeSessionId ?: return
        sendThresholdAlertWithRetry(session)
    }

    private fun updateReminderLoop(snapshot: BatterySnapshot, newlyConnected: Boolean) {
        if (!snapshot.charging || snapshot.level < preferences.threshold || !preferences.isPaired || !preferences.isBackendConfigured) {
            reminderJob?.cancel()
            reminderJob = null
            return
        }
        val desiredInterval = preferences.reminderIntervalMinutes
        if (reminderJob?.isActive == true && reminderIntervalSnapshotMin == desiredInterval) return

        reminderJob?.cancel()
        reminderIntervalSnapshotMin = desiredInterval
        reminderJob = scope.launch {
            if (newlyConnected) {
                withBoundedWakeLock(active = true, tag = "ChargeLink:AlertDebounce", timeoutMs = 8_000L) {
                    delay(PLUG_IN_DEBOUNCE_MS)
                }
            }
            while (isActive) {
                val currentSession = preferences.chargeSessionId ?: break
                val intervalMs = preferences.reminderIntervalMinutes * 60_000L
                val nowElapsed = SystemClock.elapsedRealtime()
                val alreadySentRecently = lastReminderSentElapsedMs > 0L &&
                    nowElapsed - lastReminderSentElapsedMs < intervalMs - 2_000L
                var retrySoon = false
                if (!alreadySentRecently) {
                    when (sendThresholdAlertWithRetry(currentSession)) {
                        AlertSendOutcome.STOPPED -> {
                            consecutiveAlertFailures = 0
                            break
                        }
                        AlertSendOutcome.RETRY_SOON -> {
                            retrySoon = true
                            consecutiveAlertFailures = (consecutiveAlertFailures + 1).coerceAtMost(6)
                        }
                        AlertSendOutcome.SENT -> {
                            consecutiveAlertFailures = 0
                        }
                    }
                }
                val waitMs = if (retrySoon) {
                    val backoffStep = when (consecutiveAlertFailures) {
                        1 -> 15_000L
                        2 -> 30_000L
                        3 -> 60_000L
                        else -> intervalMs.coerceAtLeast(60_000L)
                    }
                    backoffStep.coerceAtMost(intervalMs.coerceAtLeast(60_000L))
                } else {
                    val elapsedSinceSend = if (lastReminderSentElapsedMs > 0L) {
                        (SystemClock.elapsedRealtime() - lastReminderSentElapsedMs).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    (intervalMs - elapsedSinceSend).coerceAtLeast(15_000L)
                }
                delay(waitMs)
            }
        }
    }

    private suspend fun sendThresholdAlertWithRetry(initialSession: String): AlertSendOutcome = alertLock.withLock {
        val current = BatteryReader.read(this@BatteryMonitorService)
        val isStillStableCharging = current.charging &&
            lastSnapshot?.charging == true &&
            !MonitorRuntime.isInDisconnectGuard()
        if (
            !isStillStableCharging ||
            current.level < preferences.threshold ||
            !preferences.isPaired ||
            !preferences.isBackendConfigured
        ) {
            return@withLock AlertSendOutcome.STOPPED
        }
        syncChargingKeepAlive(true)
        var activeSession = preferences.chargeSessionId ?: initialSession
        val intervalMs = preferences.reminderIntervalMinutes * 60_000L
        val nowElapsedInsideLock = SystemClock.elapsedRealtime()
        if (lastReminderSentElapsedMs > 0L && nowElapsedInsideLock - lastReminderSentElapsedMs < intervalMs - 2_000L) {
            return@withLock AlertSendOutcome.SENT
        }

        withBoundedWakeLock(
            active = true,
            tag = "ChargeLink:ThresholdAlert",
            timeoutMs = WAKELOCK_TIMEOUT_MS,
            holdWifi = true,
        ) {
            var eventId = "$activeSession:${System.currentTimeMillis()}"
            // Always fire authenticated same-LAN instant UDP burst immediately (0 KV writes, <100ms delivery).
            LanAlertRelay.sendThresholdAlert(this@BatteryMonitorService, preferences, current, eventId, isTest = false)

            // Only space cloud /v1/alerts repeats when NO paired peer relies on cloud FCM/APNs push
            // (so an Android sender paired with an iPhone or FCM peer ALWAYS honors the exact 1-4 min interval).
            val peersNeedCloudPush = preferences.lastKnownPeerPushReady
            val cloudRepeatGapMs = maxOf(intervalMs, DIRECT_CLOUD_ALERT_HEARTBEAT_MIN * 60_000L)
            val skipRedundantCloudRepeat = !peersNeedCloudPush &&
                modernBackend &&
                lastCloudReminderSentElapsedMs > 0L &&
                lastReportedLevel == current.level &&
                lastReportedCharging == true &&
                nowElapsedInsideLock - lastCloudReminderSentElapsedMs < cloudRepeatGapMs - 2_000L
            if (skipRedundantCloudRepeat) {
                val nowWall = System.currentTimeMillis()
                lastReminderSentElapsedMs = SystemClock.elapsedRealtime()
                preferences.lastReminderSentWallMs = nowWall
                return@withBoundedWakeLock AlertSendOutcome.SENT
            }

            awaitActiveNetwork(maxWaitMs = 2_000L)
            for (attempt in 0..2) {
                val latest = BatteryReader.read(this@BatteryMonitorService)
                if (!latest.charging || lastSnapshot?.charging != true || MonitorRuntime.isInDisconnectGuard() ||
                    latest.level < preferences.threshold
                ) {
                    return@withBoundedWakeLock AlertSendOutcome.STOPPED
                }
                val res = MonitorRuntime.syncMutex.withLock {
                    BackendClient.from(preferences, requestTimeoutMs = 6_000)
                        .sendThresholdAlert(preferences, latest, eventId)
                }
                if (res is ApiResult.Success) {
                    val reason = res.value.reason
                    if (reason == "charging_cycle_stopped" || reason == "not_charging_at_threshold") {
                        MonitorRuntime.recordEvent(
                            "ALERT_TX",
                            DiagnosticLevel.WARN,
                            "Worker rejected ($reason) — rotating session & retrying",
                        )
                        activeSession = UUID.randomUUID().toString()
                        preferences.chargeSessionId = activeSession
                        eventId = "$activeSession:${System.currentTimeMillis()}"
                        if (attempt < 2) {
                            delay(1_200L)
                            continue
                        }
                        return@withBoundedWakeLock AlertSendOutcome.RETRY_SOON
                    }
                    val nowWall = System.currentTimeMillis()
                    val nowElapsedDone = SystemClock.elapsedRealtime()
                    lastReportAt = nowWall
                    lastReportedLevel = latest.level
                    lastReportedCharging = latest.charging
                    lastReminderSentElapsedMs = nowElapsedDone
                    lastCloudReminderSentElapsedMs = nowElapsedDone
                    preferences.lastReminderSentWallMs = nowWall
                    preferences.lastCloudReminderSentWallMs = nowWall
                    preferences.recordReportedState(latest.level, latest.charging, nowWall)
                    MonitorRuntime.recordUploadSuccess(latest.level, latest.charging, fromBackground = true)
                    MonitorRuntime.recordEvent(
                        "ALERT_TX",
                        DiagnosticLevel.OK,
                        "Sent ${latest.level}% (fcm=${res.value.sent}, poll=${res.value.queuedForPoll})",
                    )
                    return@withBoundedWakeLock AlertSendOutcome.SENT
                }
                if (res is ApiResult.Error) {
                    MonitorRuntime.recordUploadError(res.code ?: res.message, fromBackground = true)
                    if (handleUnauthorizedIfNeeded(res)) {
                        return@withBoundedWakeLock AlertSendOutcome.STOPPED
                    }
                }
                if (attempt < 2) {
                    delay(if (attempt == 0) 2_500L else 5_000L)
                }
            }
            // If POST /v1/alerts failed (e.g. broken FCM credentials returning 502) and level wasn't yet reported,
            // fall back to updateDevice() so Receiver Step-2 fallback STILL detects level >= threshold!
            val fallbackSnap = BatteryReader.read(this@BatteryMonitorService)
            if (fallbackSnap.charging && fallbackSnap.level != lastReportedLevel) {
                uploadLatestStatusNow()
            }
            AlertSendOutcome.RETRY_SOON
        }
    }

    private suspend fun pollRemoteThresholds() = pollLock.withLock {
        if (!preferences.isPaired || !preferences.isBackendConfigured) {
            RemoteAlertTracker.clear(this)
            fastFallback = false
            hasNearThresholdPeer = false
            hasChargingPeer = false
            lastPollFailed = false
            reachedPeerName = null
            reachedPeerLevel = null
            return@withLock
        }
        // On sleeping Honor/OEM devices waking from AlarmClock, Wi-Fi/DNS may take 1–2s to re-associate.
        awaitActiveNetwork(maxWaitMs = 2_000L)
        var result = BackendClient.from(preferences, requestTimeoutMs = 6_000).roomStatus(preferences)
        if (result is ApiResult.Error && result.code == "NETWORK_ERROR") {
            delay(1_800L)
            result = BackendClient.from(preferences, requestTimeoutMs = 6_000).roomStatus(preferences)
        }
        if (result is ApiResult.Error) {
            lastPollFailed = true
            MonitorRuntime.recordPollError(result.code ?: result.message, fromBackground = true)
            handleUnauthorizedIfNeeded(result)
            return@withLock
        }
        if (result !is ApiResult.Success) return@withLock
        lastPollFailed = false
        val status = result.value
        LanAlertRelay.onRoomStatusSynced(this, preferences, status, allowStartListener = true)
        preferences.lastKnownPeerPushReady = status.devices.any {
            it.id != preferences.deviceId && it.pushReady
        }
        preferences.roomCode?.let { MonitorRuntime.publishRoomStatus(it, status, fromBackground = true) }
        val reconciled = RoomAlertReconciler.reconcile(this, preferences, status)
        modernBackend = reconciled.modernBackend
        fastFallback = reconciled.hasActiveThresholdPeer
        hasNearThresholdPeer = reconciled.hasNearThresholdPeer
        hasChargingPeer = reconciled.hasChargingPeer
        selfPushReady = reconciled.selfPushReady
        preferences.lastKnownSelfPushReady = reconciled.selfPushReady
        val peerChanged = reachedPeerName != reconciled.reachedPeerName || reachedPeerLevel != reconciled.reachedPeerLevel
        reachedPeerName = reconciled.reachedPeerName
        reachedPeerLevel = reconciled.reachedPeerLevel
        if (peerChanged) {
            lastSnapshot?.let { refreshMonitorNotification(it, preferences.threshold) }
        }
    }

    private suspend fun awaitActiveNetwork(maxWaitMs: Long) {
        val cm = connectivity ?: return
        if (cm.activeNetwork != null || maxWaitMs <= 0L) return
        val deadline = SystemClock.elapsedRealtime() + maxWaitMs
        while (cm.activeNetwork == null && SystemClock.elapsedRealtime() < deadline) {
            delay(200L)
        }
    }

    private fun handleUnauthorizedIfNeeded(error: ApiResult.Error): Boolean {
        if (error.httpStatus == 401 && error.code == "UNAUTHORIZED") {
            preferences.leaveRoom()
            LanAlertRelay.stop()
            LanAlertRelay.clearPeers()
            MonitorRuntime.clearRoomStatus()
            RemoteAlertTracker.clear(this)
            WatchdogAlarmReceiver.cancel(this)
            ChargeLinkRecoveryWorker.cancelAll(this)
            stopSelf()
            return true
        }
        return false
    }

    private fun syncChargingKeepAlive(charging: Boolean) {
        val shouldHold = charging &&
            initialized &&
            preferences.monitorEnabled &&
            preferences.isPaired &&
            preferences.isBackendConfigured
        if (!shouldHold) {
            releaseChargingKeepAlive()
            return
        }
        val pm = getSystemService(PowerManager::class.java)
        runCatching {
            val wl = chargingWakeLock ?: pm?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "ChargeLink:ChargingKeepAlive",
            )?.apply {
                setReferenceCounted(false)
            }.also { chargingWakeLock = it }
            wl?.acquire(CHARGING_KEEPALIVE_LEASE_MS)
        }
        val wifiManager = applicationContext.getSystemService(WifiManager::class.java)
        runCatching {
            val wfl = chargingWifiLock ?: wifiManager?.createWifiLock(
                preferredWifiLockMode(),
                "ChargeLink:ChargingWifi",
            )?.apply {
                setReferenceCounted(false)
            }.also { chargingWifiLock = it }
            if (wfl?.isHeld == false) {
                wfl.acquire()
            }
        }
        MonitorRuntime.recordChargingKeepAlive(chargingWakeLock?.isHeld == true)
    }

    private fun releaseChargingKeepAlive() {
        runCatching { if (chargingWifiLock?.isHeld == true) chargingWifiLock?.release() }
        chargingWifiLock = null
        runCatching { if (chargingWakeLock?.isHeld == true) chargingWakeLock?.release() }
        chargingWakeLock = null
        MonitorRuntime.recordChargingKeepAlive(false)
    }

    private fun preferredWifiLockMode(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
    } else {
        @Suppress("DEPRECATION")
        WifiManager.WIFI_MODE_FULL_HIGH_PERF
    }

    private fun acquireShortHandoffWakeLock() {
        MonitorRuntime.acquireHandoffWakeLock(this, "ChargeLink:RxHandoff", 8_000L)
    }

    private suspend fun <T> withBoundedWakeLock(
        active: Boolean,
        tag: String,
        timeoutMs: Long = WAKELOCK_TIMEOUT_MS,
        holdWifi: Boolean = false,
        block: suspend () -> T,
    ): T {
        if (!active) return block()
        val pm = getSystemService(PowerManager::class.java)
        val wakeLock = runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)?.apply {
                setReferenceCounted(false)
                acquire(timeoutMs)
            }
        }.getOrNull()
        val wifiLock = if (holdWifi) {
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            runCatching {
                wm?.createWifiLock(preferredWifiLockMode(), "$tag:Wifi")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
        } else {
            null
        }
        return try {
            block()
        } finally {
            runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
        }
    }

    private fun startInForeground(snapshot: BatterySnapshot) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                MONITOR_NOTIFICATION_ID,
                monitorNotification(snapshot),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(MONITOR_NOTIFICATION_ID, monitorNotification(snapshot))
        }
    }

    private fun refreshMonitorNotification(snapshot: BatterySnapshot, currentThreshold: Int) {
        val peerKey = "${reachedPeerName.orEmpty()}:${reachedPeerLevel ?: -1}"
        val notificationKey = "${snapshot.level}:${snapshot.charging}:$currentThreshold:${MonitorRuntime.localEtaMinutes.value ?: -1}:$peerKey"
        if (notificationKey != lastNotificationKey) {
            lastNotificationKey = notificationKey
            getSystemService(NotificationManager::class.java)
                ?.notify(MONITOR_NOTIFICATION_ID, monitorNotification(snapshot))
        }
    }

    private fun monitorNotification(snapshot: BatterySnapshot): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val activePeerName = reachedPeerName
        val activePeerLevel = reachedPeerLevel
        val titleText = if (activePeerName != null && activePeerLevel != null) {
            getString(R.string.monitor_notif_peer_reached_title, activePeerName, activePeerLevel)
        } else {
            val stateText = if (snapshot.charging) {
                getString(R.string.monitor_notif_state_charging)
            } else {
                getString(R.string.monitor_notif_state_standby)
            }
            getString(R.string.monitor_notif_title, stateText)
        }
        val etaMin = if (snapshot.charging) MonitorRuntime.localEtaMinutes.value else null
        val bodyText = if (activePeerName != null && activePeerLevel != null) {
            getString(R.string.monitor_notif_peer_reached_body, snapshot.level)
        } else if (etaMin != null && etaMin > 0) {
            getString(R.string.monitor_notif_body_eta, snapshot.level, preferences.threshold, etaMin)
        } else {
            getString(R.string.monitor_notif_body, snapshot.level, preferences.threshold)
        }
        return NotificationCompat.Builder(this, NotificationChannels.MONITOR)
            .setSmallIcon(R.drawable.ic_charge_notification)
            .setContentTitle(titleText)
            .setContentText(bodyText)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val ACTION_REFRESH_CONFIG = "my.fgestudio.chargelink.ACTION_REFRESH_CONFIG"
        const val ACTION_WAKE_POLL = "my.fgestudio.chargelink.ACTION_WAKE_POLL"
        const val ACTION_STOP_MONITOR = "my.fgestudio.chargelink.ACTION_STOP_MONITOR"
        const val DIRECT_WATCHDOG_MS = 45_000L
        const val DIRECT_PEER_CHARGING_WATCHDOG_MS = 90_000L
        const val DIRECT_IDLE_WATCHDOG_MS = 3 * 60_000L
        const val CHARGING_WATCHDOG_MS = 45_000L
        const val ERROR_RETRY_WATCHDOG_MS = 60_000L
        const val NEAR_THRESHOLD_WATCHDOG_MS = 90_000L
        const val PEER_CHARGING_WATCHDOG_MS = 3 * 60_000L
        const val IDLE_WATCHDOG_MS = 15 * 60_000L
        private const val DIRECT_CLOUD_ALERT_HEARTBEAT_MIN = 5
        private const val MONITOR_NOTIFICATION_ID = 101
        private const val DISCONNECT_GUARD_MS = 2_500L
        private const val PLUG_IN_DEBOUNCE_MS = 4_000L
        private const val SCREEN_WAKE_POLL_DEBOUNCE_MS = 5_000L
        private const val OVERHEAT_COOLDOWN_MS = 5 * 60_000L
        private const val OVERHEAT_CLOUD_RETRY_COOLDOWN_MS = 30_000L
        private const val DIRECT_POLL_INTERVAL_MS = 20_000L
        private const val CHARGING_POLL_INTERVAL_MS = 30_000L
        private const val FALLBACK_POLL_INTERVAL_MS = 60_000L
        private const val IDLE_POLL_INTERVAL_MS = 15 * 60_000L
        private const val LEGACY_IDLE_POLL_INTERVAL_MS = 5 * 60_000L
        private const val WAKELOCK_TIMEOUT_MS = 45_000L
        private const val CHARGING_KEEPALIVE_LEASE_MS = 20 * 60_000L
    }
}
