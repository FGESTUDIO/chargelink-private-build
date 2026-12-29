package my.fgestudio.chargelink.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.journeyapps.barcodescanner.ScanContract
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.InviteCodeResult
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.data.RemoteDevice
import my.fgestudio.chargelink.data.RoomStatus
import my.fgestudio.chargelink.data.SecureSecretStore
import my.fgestudio.chargelink.data.SetupQrCodec
import my.fgestudio.chargelink.data.SetupQrDecodeResult
import my.fgestudio.chargelink.monitor.DiagnosticLevel
import my.fgestudio.chargelink.monitor.LanAlertRelay
import my.fgestudio.chargelink.monitor.MonitorController
import my.fgestudio.chargelink.monitor.MonitorRuntime
import my.fgestudio.chargelink.notifications.ChargeAlertNotifier
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import my.fgestudio.chargelink.notifications.RoomAlertReconciler
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftMotion
import my.fgestudio.chargelink.ui.components.LiquidGlassBackground
import my.fgestudio.chargelink.ui.components.LiquidGlassCard
import my.fgestudio.chargelink.ui.components.LiquidGlassConfirmDialog
import my.fgestudio.chargelink.ui.components.LiquidGlassDock
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.LiquidSonnerToast
import my.fgestudio.chargelink.ui.components.LocalContentHazeState
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.components.magicBorderBeam
import my.fgestudio.chargelink.ui.components.rememberReducedMotion
import my.fgestudio.chargelink.ui.qr.QrCodeUtils
import my.fgestudio.chargelink.ui.screens.DevicesScreen
import my.fgestudio.chargelink.ui.screens.HomeScreen
import my.fgestudio.chargelink.ui.screens.LicenseSheet
import my.fgestudio.chargelink.ui.screens.OneClickDeployDialog
import my.fgestudio.chargelink.ui.screens.QrShareDialog
import my.fgestudio.chargelink.ui.screens.SelfTestStep
import my.fgestudio.chargelink.ui.screens.SelfTestStepStatus
import my.fgestudio.chargelink.ui.screens.ServerSetupDialog
import my.fgestudio.chargelink.ui.screens.SettingsScreen
import my.fgestudio.chargelink.ui.screens.SetupGuideSheet
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun ChargeLinkApp(
    preferences: AppPreferences,
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    screenShieldEnabled: Boolean = false,
    onScreenShieldChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val glass = LocalGlassPalette.current
    val scope = rememberCoroutineScope()
    val battery = rememberBatterySnapshot()
    val keystoreActive = remember { SecureSecretStore.probeAvailability() }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showServerDialog by remember { mutableStateOf(false) }
    var showOneClickDeploy by remember { mutableStateOf(false) }
    var showGuideSheet by remember { mutableStateOf(false) }
    var showLicenseSheet by remember { mutableStateOf(false) }
    var showQrShareDialog by remember { mutableStateOf(false) }
    var pendingRemoveDevice by remember { mutableStateOf<RemoteDevice?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var forceUnpairOffer by remember { mutableStateOf<String?>(null) }
    var pendingQrPayload by remember { mutableStateOf<my.fgestudio.chargelink.data.SetupQrPayload?>(null) }

    var backendUrl by remember { mutableStateOf(preferences.backendUrl) }
    var serverAccessKey by remember { mutableStateOf(preferences.serverAccessKey) }
    var deviceNameDraft by remember { mutableStateOf(preferences.deviceName) }
    var deviceIcon by remember { mutableStateOf(preferences.deviceIcon) }
    var threshold by remember { mutableIntStateOf(preferences.threshold) }
    var reminderIntervalMinutes by remember { mutableIntStateOf(preferences.reminderIntervalMinutes) }
    var monitoring by remember { mutableStateOf(preferences.monitorEnabled) }
    var paired by remember { mutableStateOf(preferences.isPaired) }
    var roomCode by remember { mutableStateOf(preferences.roomCode.orEmpty()) }
    var pairingExpiresAt by remember { mutableLongStateOf(preferences.pairingExpiresAt) }
    var pairLocked by remember { mutableStateOf(false) }
    var maxDevices by remember { mutableIntStateOf(5) }
    var webhookConfigured by remember { mutableStateOf(false) }
    var webhookTesting by remember { mutableStateOf(false) }
    var activeInvite by remember { mutableStateOf<InviteCodeResult?>(null) }
    var joinCode by remember { mutableStateOf("") }
    var remoteDevices by remember { mutableStateOf<List<RemoteDevice>>(emptyList()) }

    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshJob by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var messageId by remember { mutableIntStateOf(0) }

    var monitorRunning by remember { mutableStateOf(MonitorRuntime.running) }
    val syncDiagnostics by MonitorRuntime.diagnostics.collectAsState()
    val diagnosticTimeline by MonitorRuntime.timeline.collectAsState()
    val localEtaMinutes by MonitorRuntime.localEtaMinutes.collectAsState()
    val chargeCurvePoints by MonitorRuntime.chargeCurvePoints.collectAsState()
    val chargeHistory by MonitorRuntime.chargeHistory.collectAsState()
    val chargeHistoryStats by MonitorRuntime.chargeHistoryStats.collectAsState()
    var batteryOptimizationDisabled by remember { mutableStateOf(isBatteryOptimizationDisabled(context)) }
    var exactAlarmAllowed by remember { mutableStateOf(canScheduleExactAlarms(context)) }
    var fullScreenIntentAllowed by remember { mutableStateOf(canUseFullScreenIntent(context)) }
    var aggressiveWakeEnabled by remember { mutableStateOf(preferences.aggressiveWakeEnabled) }
    var lanRelayEnabled by remember { mutableStateOf(preferences.lanRelayEnabled) }
    var alarmOverrideEnabled by remember { mutableStateOf(preferences.alarmOverrideEnabled) }
    var lockscreenAlertEnabled by remember { mutableStateOf(preferences.lockscreenAlertEnabled) }
    var overheatAlertEnabled by remember { mutableStateOf(preferences.overheatAlertEnabled) }
    var overheatThresholdC by remember { mutableIntStateOf(preferences.overheatThresholdC) }
    var quietHoursEnabled by remember { mutableStateOf(preferences.quietHoursEnabled) }
    var quietStartHour by remember { mutableIntStateOf(preferences.quietStartHour) }
    var quietEndHour by remember { mutableIntStateOf(preferences.quietEndHour) }
    var selfTestSteps by remember { mutableStateOf<List<SelfTestStep>>(emptyList()) }
    var selfTestBusy by remember { mutableStateOf(false) }
    val mutedBannerCycles = remember { mutableStateMapOf<String, Boolean>() }
    var chargeNotificationsReady by remember { mutableStateOf(areChargeNotificationsReady(context)) }
    var silentMode by remember { mutableStateOf(isSilentMode(context)) }
    var alarmVolumeZero by remember { mutableStateOf(isAlarmVolumeZero(context)) }
    var dndSilencingAlarms by remember { mutableStateOf(isDndSilencingAlarms(context)) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(battery, threshold) {
        MonitorRuntime.onBatteryObservation(battery, threshold)
    }

    val restrictiveOem = remember { isRestrictiveOem() }
    val serverConfigured = AppPreferences.isValidBackendUrl(backendUrl)
    val monitorHealthy = monitoring && monitorRunning

    fun backend(): BackendClient = BackendClient(backendUrl, serverAccessKey)

    fun liveSafeBattery(): BatterySnapshot {
        val fresh = BatteryReader.read(context)
        return if (!preferences.monitorEnabled || MonitorRuntime.isInDisconnectGuard()) {
            fresh.copy(charging = false)
        } else {
            fresh
        }
    }

    /** Serializes every UI upload with BatteryMonitorService so observedAt & sessionId never race. */
    suspend fun syncDeviceSerialized(snapshot: BatterySnapshot): ApiResult<Unit> =
        MonitorRuntime.syncMutex.withLock {
            if (snapshot.charging && preferences.chargeSessionId == null) {
                preferences.chargeSessionId = UUID.randomUUID().toString()
            } else if (!snapshot.charging && preferences.chargeSessionId != null) {
                preferences.endChargingSession()
            }
            val result = backend().updateDevice(
                preferences = preferences,
                battery = snapshot,
                etaMinutes = MonitorRuntime.localEtaMinutes.value,
            )
            if (result is ApiResult.Success) {
                preferences.recordReportedState(snapshot.level, snapshot.charging)
                MonitorRuntime.recordUploadSuccess(snapshot.level, snapshot.charging)
            }
            result
        }

    fun showMessage(text: String, error: Boolean = false) {
        message = text
        messageIsError = error
        messageId += 1
    }

    fun copyDiagnosticReport() {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val importance = chargeChannelImportance(context)
        val alarmVol = alarmStreamVolume(context)
        val notifVol = notificationStreamVolume(context)
        val header = buildString {
            appendLine("ChargeLink v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) Diagnostics")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Mode: ${if (BuildConfig.FIREBASE_CONFIGURED) "FCM" else "Direct-Poll"} · Worker proto=v${syncDiagnostics.lastProtocolVersion} (${syncDiagnostics.lastWorkerVersion.ifBlank { "legacy" }}) · Webhook=$webhookConfigured · ClockOffset=${MonitorRuntime.serverClockOffsetMs}ms")
            appendLine("Monitor: enabled=$monitoring running=$monitorRunning wake=${syncDiagnostics.wakeEngineMode} keepAlive=${syncDiagnostics.chargingKeepAliveActive} lanActive=${syncDiagnostics.lanRelayActive} lanPeers=${syncDiagnostics.lanPeerCount}")
            appendLine("Perms: notifReady=$chargeNotificationsReady chImp=$importance fullScreen=$fullScreenIntentAllowed lockPopup=$lockscreenAlertEnabled silent=$silentMode alarmVol=$alarmVol notifVol=$notifVol dndBlockAlarm=$dndSilencingAlarms alarmOverride=$alarmOverrideEnabled exactAlarm=$exactAlarmAllowed batteryOptOff=$batteryOptimizationDisabled")
            appendLine("LastUpload: ${syncDiagnostics.lastUploadLevel}% chg=${syncDiagnostics.lastUploadCharging} err=${syncDiagnostics.lastUploadError ?: "none"}")
            appendLine("LastPoll: alerts=${syncDiagnostics.lastActiveAlertCount} err=${syncDiagnostics.lastPollError ?: "none"} lastOutcome=${syncDiagnostics.lastAlertOutcome ?: "none"}")
            appendLine("--- Event Timeline (${diagnosticTimeline.size}) ---")
            diagnosticTimeline.forEach { ev ->
                appendLine("${fmt.format(Date(ev.timestampMs))} [${ev.level}] [${ev.category}] ${ev.summary}")
            }
        }
        copyPlainText(context, "ChargeLink Diagnostics", header)
        showMessage(context.getString(R.string.msg_diag_copied))
    }

    fun triggerWebhookTest() {
        if (webhookTesting || !paired || !serverConfigured) return
        webhookTesting = true
        scope.launch {
            try {
                when (val res = backend().testWebhook(preferences)) {
                    is ApiResult.Success -> {
                        val r = res.value
                        if (r.delivered) {
                            val code = r.httpStatus ?: 200
                            MonitorRuntime.recordEvent("WEBHOOK", DiagnosticLevel.OK, "Test HTTP $code (${r.latencyMs}ms)")
                            showMessage(context.getString(R.string.msg_webhook_test_ok, code, r.latencyMs))
                        } else {
                            val detail = r.error ?: r.httpStatus?.let { "HTTP $it" } ?: r.webhookStatus
                            MonitorRuntime.recordEvent("WEBHOOK", DiagnosticLevel.WARN, "Test failed: $detail")
                            showMessage(context.getString(R.string.msg_webhook_test_fail, detail), true)
                        }
                    }
                    is ApiResult.Error -> {
                        MonitorRuntime.recordEvent("WEBHOOK", DiagnosticLevel.ERROR, res.code ?: res.message)
                        showMessage(localizeApiError(context, res), true)
                    }
                }
            } finally {
                webhookTesting = false
            }
        }
    }

    fun runEndToEndSelfTest() {
        if (selfTestBusy || !paired || !serverConfigured) return
        selfTestBusy = true
        val t1 = context.getString(R.string.selftest_step_worker)
        val t2 = context.getString(R.string.selftest_step_upload)
        val t3 = context.getString(R.string.selftest_step_alert)
        val t4 = context.getString(R.string.selftest_step_channel)
        selfTestSteps = listOf(
            SelfTestStep(t1, "...", SelfTestStepStatus.RUNNING),
            SelfTestStep(t2, "", SelfTestStepStatus.RUNNING),
            SelfTestStep(t3, "", SelfTestStepStatus.RUNNING),
            SelfTestStep(t4, "", SelfTestStepStatus.RUNNING),
        )
        scope.launch {
            try {
                // Step 1: Worker Health & Protocol
                val start1 = System.currentTimeMillis()
                val health = backend().checkHealth()
                val ms1 = (System.currentTimeMillis() - start1).coerceAtLeast(1L)
                val step1 = when (health) {
                    is ApiResult.Success -> {
                        webhookConfigured = health.value.webhookConfigured
                        if (health.value.protocolVersion >= 4) {
                            SelfTestStep(t1, context.getString(R.string.selftest_pass_worker, health.value.protocolVersion, ms1), SelfTestStepStatus.PASS)
                        } else {
                            SelfTestStep(t1, context.getString(R.string.selftest_warn_worker_legacy, health.value.protocolVersion), SelfTestStepStatus.WARN)
                        }
                    }
                    is ApiResult.Error -> SelfTestStep(t1, localizeApiError(context, health), SelfTestStepStatus.FAIL)
                }
                selfTestSteps = listOf(step1, selfTestSteps[1], selfTestSteps[2], selfTestSteps[3])
                MonitorRuntime.recordEvent("SELFTEST", if (step1.status == SelfTestStepStatus.FAIL) DiagnosticLevel.ERROR else DiagnosticLevel.OK, "Worker: ${step1.detail}")

                // Step 2: Auth & KV Battery Upload
                val start2 = System.currentTimeMillis()
                val snap = liveSafeBattery()
                val up = syncDeviceSerialized(snap)
                val ms2 = (System.currentTimeMillis() - start2).coerceAtLeast(1L)
                val step2 = when (up) {
                    is ApiResult.Success -> {
                        MonitorRuntime.recordUploadSuccess(snap.level, snap.charging)
                        SelfTestStep(t2, context.getString(R.string.selftest_pass_upload, snap.level, ms2), SelfTestStepStatus.PASS)
                    }
                    is ApiResult.Error -> SelfTestStep(t2, localizeApiError(context, up), SelfTestStepStatus.FAIL)
                }
                selfTestSteps = listOf(step1, step2, selfTestSteps[2], selfTestSteps[3])

                // Step 3: Cloud + Same-LAN Alert Dispatch & Poll Round-Trip
                val selfTestEventId = "test-selftest-${UUID.randomUUID()}"
                LanAlertRelay.sendThresholdAlert(context, preferences, snap, selfTestEventId, isTest = true)
                val alertRes = MonitorRuntime.syncMutex.withLock {
                    backend().sendThresholdAlert(preferences, snap, selfTestEventId)
                }
                val pollRes = backend().roomStatus(preferences)
                val step3 = when {
                    alertRes is ApiResult.Error -> SelfTestStep(t3, localizeApiError(context, alertRes), SelfTestStepStatus.FAIL)
                    pollRes is ApiResult.Error -> SelfTestStep(t3, localizeApiError(context, pollRes), SelfTestStepStatus.FAIL)
                    alertRes is ApiResult.Success && pollRes is ApiResult.Success -> {
                        MonitorRuntime.recordPollSuccess(pollRes.value)
                        webhookConfigured = pollRes.value.webhookConfigured || webhookConfigured
                        when {
                            alertRes.value.sent > 0 -> SelfTestStep(
                                t3,
                                context.getString(R.string.selftest_pass_alert_fcm, alertRes.value.sent),
                                SelfTestStepStatus.PASS,
                            )
                            alertRes.value.queuedForPoll > 0 -> SelfTestStep(
                                t3,
                                context.getString(R.string.selftest_pass_alert_direct, alertRes.value.queuedForPoll),
                                SelfTestStepStatus.PASS,
                            )
                            alertRes.value.webhookDelivered -> SelfTestStep(
                                t3,
                                context.getString(R.string.selftest_pass_alert_webhook),
                                SelfTestStepStatus.PASS,
                            )
                            else -> SelfTestStep(
                                t3,
                                context.getString(R.string.selftest_warn_alert_no_peers),
                                SelfTestStepStatus.WARN,
                            )
                        }
                    }
                    else -> SelfTestStep(t3, "Unexpected state", SelfTestStepStatus.FAIL)
                }
                selfTestSteps = listOf(step1, step2, step3, selfTestSteps[3])

                // Step 4: Local Alert Channel v2 & Audible/Vibration Verification
                val ready = areChargeNotificationsReady(context)
                chargeNotificationsReady = ready
                val step4 = if (ready) {
                    ChargeAlertNotifier.show(
                        context = context,
                        title = context.getString(R.string.local_test_notif_title),
                        body = context.getString(R.string.local_test_notif_body),
                        notificationId = "local-selftest-notification".hashCode(),
                        playAlarmCue = true,
                        forceUrgent = true,
                    )
                    SelfTestStep(t4, context.getString(R.string.selftest_pass_channel), SelfTestStepStatus.PASS)
                } else {
                    SelfTestStep(t4, context.getString(R.string.selftest_fail_channel), SelfTestStepStatus.FAIL)
                }
                selfTestSteps = listOf(step1, step2, step3, step4)
                MonitorRuntime.recordEvent(
                    "SELFTEST",
                    if (listOf(step1, step2, step3, step4).any { it.status == SelfTestStepStatus.FAIL }) DiagnosticLevel.ERROR else DiagnosticLevel.OK,
                    "Completed: ${step1.status}/${step2.status}/${step3.status}/${step4.status}",
                )
            } finally {
                selfTestBusy = false
            }
        }
    }

    fun applyRemoteDevices(nextList: List<RemoteDevice>) {
        // Clear consumed one-time invite automatically once any new peer ID appears.
        if (nextList.any { next -> remoteDevices.none { it.id == next.id } }) {
            activeInvite = null
        }
        remoteDevices = nextList
    }

    fun applyRoomStatus(status: RoomStatus): List<RemoteDevice> {
        maxDevices = status.maxDevices
        webhookConfigured = status.webhookConfigured
        LanAlertRelay.onRoomStatusSynced(context, preferences, status, allowStartListener = monitoring)
        if (status.pairingExpiresAt > 0L) {
            pairingExpiresAt = status.pairingExpiresAt
            preferences.pairingExpiresAt = status.pairingExpiresAt
        }
        pairLocked = status.pairLocked
        val peers = status.devices.filter { it.id != preferences.deviceId }
        preferences.lastKnownPeerPushReady = peers.any { it.pushReady }
        applyRemoteDevices(peers)
        nowMs = System.currentTimeMillis()
        return peers
    }

    fun clearLocalPairing(notice: String) {
        refreshJob?.cancel()
        refreshJob = null
        refreshing = false
        preferences.endChargingSession()
        preferences.leaveRoom()
        LanAlertRelay.stop()
        LanAlertRelay.clearPeers()
        MonitorRuntime.clearRoomStatus()
        PushTokenRegistrar.invalidateCache(context)
        RemoteAlertTracker.clear(context)
        MonitorController.stop(context)
        paired = false
        roomCode = ""
        pairingExpiresAt = 0L
        pairLocked = false
        webhookConfigured = false
        activeInvite = null
        remoteDevices = emptyList()
        showMessage(notice)
    }

    fun requestInviteCode() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                when (val res = backend().createInvite(preferences)) {
                    is ApiResult.Success -> {
                        activeInvite = res.value
                        maxDevices = res.value.maxDevices
                        showMessage(context.getString(R.string.msg_pairing_code_refreshed))
                    }
                    is ApiResult.Error -> {
                        // Self-heal: if an unpaired solo room expired on an older Worker, silently
                        // recreate a fresh room in the same tap so the user never has to unpair manually.
                        val soloExpired = remoteDevices.isEmpty() &&
                            (res.code == "UNAUTHORIZED" || res.code == "ROOM_NOT_FOUND")
                        if (soloExpired) {
                            val effectiveName = preferences.deviceName.trim()
                                .ifEmpty { Build.MODEL.orEmpty().ifBlank { "Android" } }
                            when (val recreated = backend().createRoom(preferences.deviceId, effectiveName, deviceIcon)) {
                                is ApiResult.Success -> {
                                    PushTokenRegistrar.invalidateCache(context)
                                    RemoteAlertTracker.clear(context)
                                    preferences.savePairing(recreated.value)
                                    roomCode = recreated.value.roomCode
                                    pairingExpiresAt = recreated.value.expiresAt
                                    pairLocked = false
                                    activeInvite = null
                                    maxDevices = recreated.value.maxDevices
                                    paired = true
                                    showMessage(context.getString(R.string.msg_pairing_code_refreshed))
                                }
                                is ApiResult.Error -> showMessage(localizeApiError(context, recreated), true)
                            }
                        } else {
                            showMessage(localizeApiError(context, res), true)
                        }
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    fun applyQrPayload(payload: my.fgestudio.chargelink.data.SetupQrPayload) {
        if (busy) return
        var effectiveUrl = backendUrl
        var effectiveKey = serverAccessKey
        var urlChanged = false
        if (payload.hasServer) {
            val newUrl = payload.backendUrl!!
            val newKey = payload.accessKey ?: if (newUrl != backendUrl) "" else serverAccessKey
            urlChanged = newUrl != backendUrl
            backendUrl = newUrl
            serverAccessKey = newKey
            preferences.backendUrl = newUrl
            preferences.serverAccessKey = newKey
            effectiveUrl = newUrl
            effectiveKey = newKey
            if (urlChanged) {
                PushTokenRegistrar.invalidateCache(context)
                if (paired) {
                    clearLocalPairing(context.getString(R.string.msg_server_changed_unpaired))
                }
            }
        }

        val code = payload.pairingCode
        if (code != null && AppPreferences.isValidBackendUrl(effectiveUrl) && (!paired || urlChanged)) {
            val effectiveName = preferences.deviceName.trim().ifEmpty { Build.MODEL.orEmpty().ifBlank { "Android" } }
            joinCode = code
            selectedTab = 1
            busy = true
            scope.launch {
                try {
                    val client = BackendClient(effectiveUrl, effectiveKey)
                    when (val res = client.joinRoom(code, preferences.deviceId, effectiveName, deviceIcon)) {
                        is ApiResult.Success -> {
                            preferences.savePairing(res.value)
                            roomCode = res.value.roomCode
                            pairingExpiresAt = 0L
                            pairLocked = true
                            activeInvite = null
                            maxDevices = res.value.maxDevices
                            joinCode = ""
                            paired = true
                            showMessage(
                                context.getString(
                                    if (payload.hasServer) R.string.msg_qr_server_and_joined else R.string.msg_room_joined,
                                ),
                            )
                        }
                        is ApiResult.Error -> showMessage(localizeApiError(context, res), true)
                    }
                } finally {
                    busy = false
                }
            }
        } else if (code != null && !AppPreferences.isValidBackendUrl(effectiveUrl)) {
            joinCode = code
            showMessage(context.getString(R.string.err_server_not_configured), true)
        } else if (code != null && paired && !urlChanged) {
            showMessage(context.getString(R.string.err_already_paired), true)
        } else if (payload.hasServer) {
            showMessage(context.getString(R.string.msg_qr_server_applied))
        }
    }

    val qrScanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents?.trim().orEmpty()
        if (raw.isEmpty()) return@rememberLauncherForActivityResult
        when (val decoded = SetupQrCodec.decode(raw)) {
            is SetupQrDecodeResult.Invalid -> {
                val msg = when (decoded.reason) {
                    SetupQrDecodeResult.Reason.UNSAFE_SERVER_URL -> context.getString(R.string.msg_qr_unsafe_url)
                    SetupQrDecodeResult.Reason.UNRECOGNIZED_FORMAT -> context.getString(R.string.msg_qr_invalid)
                }
                showMessage(msg, true)
            }
            is SetupQrDecodeResult.Valid -> {
                val payload = decoded.payload
                val switchingConfiguredServer = payload.hasServer &&
                    serverConfigured &&
                    payload.backendUrl != backendUrl
                if (switchingConfiguredServer) {
                    pendingQrPayload = payload
                } else {
                    applyQrPayload(payload)
                }
            }
        }
    }

    fun launchQrScan() {
        qrScanLauncher.launch(QrCodeUtils.buildScanOptions(context.getString(R.string.qr_scan_prompt)))
    }

    fun refreshRoom(silent: Boolean = false) {
        val currentRoom = preferences.roomCode
        if (!preferences.isPaired || currentRoom.isNullOrBlank() || !serverConfigured) return
        scope.launch {
            when (val result = backend().roomStatus(preferences)) {
                is ApiResult.Success -> {
                    if (!preferences.isPaired || preferences.roomCode != currentRoom) return@launch
                    MonitorRuntime.recordPollSuccess(result.value)
                    val peers = applyRoomStatus(result.value)
                    val reconciled = RoomAlertReconciler.reconcile(context, preferences, result.value)
                    if (reconciled.shownTestAlert) {
                        showMessage(context.getString(R.string.msg_test_alert_received))
                    } else if (!silent && BuildConfig.FIREBASE_CONFIGURED && peers.isNotEmpty() && peers.none { it.pushReady }) {
                        showMessage(context.getString(R.string.msg_peer_push_not_ready), true)
                    }
                }
                is ApiResult.Error -> {
                    MonitorRuntime.recordPollError(result.code ?: result.message)
                    if (preferences.isPaired && preferences.roomCode == currentRoom) {
                        if (result.httpStatus == 401 && result.code == "UNAUTHORIZED") {
                            clearLocalPairing(localizeApiError(context, result))
                        } else if (!silent) {
                            showMessage(localizeApiError(context, result), true)
                        }
                    }
                }
            }
        }
    }

    fun refreshConnectedDevices() {
        val startRoom = preferences.roomCode
        if (!preferences.isPaired || startRoom.isNullOrBlank() || !serverConfigured || refreshing || busy) return
        refreshing = true
        showMessage(context.getString(R.string.msg_refreshing_peers))
        refreshJob?.cancel()
        refreshJob = scope.launch {
            try {
                val previousIds = remoteDevices.map { it.id }.toSet()
                val previousLastSeen = remoteDevices.associate { it.id to it.lastSeen }
                val snap = liveSafeBattery()
                when (val localUpdate = syncDeviceSerialized(snap)) {
                    is ApiResult.Error -> {
                        MonitorRuntime.recordUploadError(localUpdate.code ?: localUpdate.message)
                        if (preferences.isPaired && preferences.roomCode == startRoom) {
                            if (localUpdate.httpStatus == 401 && localUpdate.code == "UNAUTHORIZED") {
                                clearLocalPairing(localizeApiError(context, localUpdate))
                            } else {
                                showMessage(localizeApiError(context, localUpdate), true)
                            }
                        }
                        return@launch
                    }
                    is ApiResult.Success -> MonitorRuntime.recordUploadSuccess(snap.level, snap.charging)
                }

                var remoteRefreshSupported = true
                val requestedCount = when (
                    val result = backend().requestStatusRefresh(preferences, "status-${UUID.randomUUID()}")
                ) {
                    is ApiResult.Success -> result.value.requested
                    is ApiResult.Error -> {
                        if (result.httpStatus == 404 || result.code == "NOT_FOUND") {
                            remoteRefreshSupported = false
                            0
                        } else {
                            if (preferences.isPaired && preferences.roomCode == startRoom) {
                                showMessage(localizeApiError(context, result), true)
                            }
                            return@launch
                        }
                    }
                }

                var remoteResponded = false
                var latestDevices = remoteDevices
                val attempts = if (requestedCount > 0) 8 else 1
                for (attempt in 0 until attempts) {
                    if (attempt > 0) delay(1_000L)
                    if (!preferences.isPaired || preferences.roomCode != startRoom) return@launch
                    when (val status = backend().roomStatus(preferences)) {
                        is ApiResult.Success -> {
                            if (!preferences.isPaired || preferences.roomCode != startRoom) return@launch
                            MonitorRuntime.recordPollSuccess(status.value)
                            latestDevices = applyRoomStatus(status.value)
                            val reconciled = RoomAlertReconciler.reconcile(context, preferences, status.value)
                            if (reconciled.shownTestAlert) {
                                showMessage(context.getString(R.string.msg_test_alert_received))
                            }
                            remoteResponded = latestDevices.any { device ->
                                device.id !in previousIds || device.lastSeen > (previousLastSeen[device.id] ?: 0L)
                            }
                            if (remoteResponded) break
                        }
                        is ApiResult.Error -> {
                            MonitorRuntime.recordPollError(status.code ?: status.message)
                            if (preferences.isPaired && preferences.roomCode == startRoom) {
                                if (status.httpStatus == 401 && status.code == "UNAUTHORIZED") {
                                    clearLocalPairing(localizeApiError(context, status))
                                } else {
                                    showMessage(localizeApiError(context, status), true)
                                }
                            }
                            return@launch
                        }
                    }
                }

                if (!preferences.isPaired || preferences.roomCode != startRoom) return@launch
                when {
                    latestDevices.isEmpty() -> showMessage(context.getString(R.string.msg_waiting_peer))
                    remoteResponded -> showMessage(context.getString(R.string.msg_status_refreshed))
                    !remoteRefreshSupported -> showMessage(context.getString(R.string.msg_refresh_unsupported), true)
                    requestedCount == 0 && !BuildConfig.FIREBASE_CONFIGURED -> showMessage(context.getString(R.string.msg_status_refreshed_direct))
                    requestedCount == 0 -> showMessage(context.getString(R.string.msg_peer_cannot_wake), true)
                    else -> showMessage(context.getString(R.string.msg_peer_no_response), true)
                }
            } finally {
                refreshing = false
            }
        }
    }

    LaunchedEffect(paired, roomCode, serverConfigured, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (paired && serverConfigured) {
                val activeRoom = preferences.roomCode
                PushTokenRegistrar.refresh(context) { result ->
                    when (result) {
                        is ApiResult.Success -> {
                            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                                showMessage(context.getString(R.string.msg_notif_permission_needed), true)
                            }
                            refreshRoom()
                        }
                        is ApiResult.Error -> {
                            if (BuildConfig.FIREBASE_CONFIGURED) {
                                showMessage(
                                    context.getString(R.string.msg_push_register_failed, localizeApiError(context, result)),
                                    true,
                                )
                            }
                        }
                    }
                }
                // Always read fresh live hardware battery on resume and upload immediately even if FGS start lags.
                if (monitoring) {
                    runCatching { MonitorController.start(context, refreshConfig = true) }
                    if (preferences.lanRelayEnabled) {
                        LanAlertRelay.start(context)
                    }
                }
                val resumeBattery = liveSafeBattery()
                when (val up = syncDeviceSerialized(resumeBattery)) {
                    is ApiResult.Success -> MonitorRuntime.recordUploadSuccess(resumeBattery.level, resumeBattery.charging)
                    is ApiResult.Error -> MonitorRuntime.recordUploadError(up.code ?: up.message)
                }
                refreshRoom()

                val startedAtMs = System.currentTimeMillis()
                // Mirror every background service poll immediately into the foreground UI.
                val serviceStatusJob = launch {
                    MonitorRuntime.latestRoomStatus.collect { published ->
                        if (published != null &&
                            published.receivedAtMs >= startedAtMs &&
                            preferences.isPaired &&
                            preferences.roomCode == activeRoom &&
                            published.roomCode == activeRoom
                        ) {
                            applyRoomStatus(published.status)
                        }
                    }
                }
                // Refresh immediately whenever an incoming threshold/stop FCM push or Quick Settings Tile toggle arrives.
                val pushRefreshJob = launch {
                    MonitorRuntime.uiRefreshRequests.collect {
                        monitoring = preferences.monitorEnabled
                        monitorRunning = MonitorRuntime.running
                        if (preferences.isPaired && preferences.roomCode == activeRoom) {
                            refreshRoom(silent = true)
                        }
                    }
                }

                try {
                    while (preferences.isPaired && preferences.roomCode == activeRoom) {
                        val pollIntervalMs = if (remoteDevices.any { it.charging } || battery.charging) {
                            10_000L
                        } else {
                            15_000L
                        }
                        delay(pollIntervalMs)
                        when (val result = backend().roomStatus(preferences)) {
                            is ApiResult.Success -> {
                                if (preferences.isPaired && preferences.roomCode == activeRoom) {
                                    MonitorRuntime.recordPollSuccess(result.value)
                                    applyRoomStatus(result.value)
                                    val reconciled = RoomAlertReconciler.reconcile(context, preferences, result.value)
                                    if (reconciled.shownTestAlert) {
                                        showMessage(context.getString(R.string.msg_test_alert_received))
                                    }
                                }
                            }
                            is ApiResult.Error -> {
                                MonitorRuntime.recordPollError(result.code ?: result.message)
                                if (preferences.isPaired && preferences.roomCode == activeRoom &&
                                    result.httpStatus == 401 && result.code == "UNAUTHORIZED"
                                ) {
                                    clearLocalPairing(localizeApiError(context, result))
                                    break
                                }
                            }
                        }
                    }
                } finally {
                    serviceStatusJob.cancel()
                    pushRefreshJob.cancel()
                }
            }
        }
    }

    val reducedMotion = rememberReducedMotion()
    val homeScroll = rememberScrollState()
    val devicesScroll = rememberScrollState()
    val settingsScroll = rememberScrollState()
    val animatedTabs = remember { mutableStateMapOf<Int, Boolean>() }

    LaunchedEffect(selectedTab) {
        if (animatedTabs[selectedTab] != true) {
            delay(520L)
            animatedTabs[selectedTab] = true
        }
    }

    LaunchedEffect(monitoring, selectedTab, paired, activeInvite, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                monitoring = preferences.monitorEnabled
                monitorRunning = MonitorRuntime.running
                batteryOptimizationDisabled = isBatteryOptimizationDisabled(context)
                exactAlarmAllowed = canScheduleExactAlarms(context)
                fullScreenIntentAllowed = canUseFullScreenIntent(context)
                chargeNotificationsReady = areChargeNotificationsReady(context)
                silentMode = isSilentMode(context)
                alarmVolumeZero = isAlarmVolumeZero(context)
                dndSilencingAlarms = isDndSilencingAlarms(context)
                nowMs = System.currentTimeMillis()
                val liveCountdownActive = selectedTab == 1 && paired && (activeInvite != null || remoteDevices.isEmpty())
                delay(if (liveCountdownActive) 1_000L else 2_500L)
            }
        }
    }

    LiquidGlassBackground(
        charging = battery.charging,
        reached = battery.charging && battery.level >= threshold,
    ) {
        val contentHaze = LocalContentHazeState.current
        val activeScroll = when (selectedTab) {
            0 -> homeScroll
            1 -> devicesScroll
            else -> settingsScroll
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .then(if (contentHaze != null) Modifier.hazeSource(state = contentHaze) else Modifier)
                    .statusBarsPadding()
                    .imePadding()
                    .verticalScroll(activeScroll)
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = glass.ink,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp,
                        modifier = Modifier.weight(1f),
                    )
                    LiquidGlassPill(
                        label = when {
                            !serverConfigured -> stringResource(R.string.status_setup_needed)
                            paired -> stringResource(R.string.status_paired)
                            else -> stringResource(R.string.status_unpaired)
                        },
                        accent = when {
                            !serverConfigured -> glass.warning
                            paired -> glass.accent
                            else -> glass.inkSecondary
                        },
                        container = when {
                            !serverConfigured -> glass.warningSurface
                            paired -> glass.accentContainer
                            else -> glass.chipFill
                        },
                        showDot = paired || !serverConfigured,
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(glass.chipFill)
                            .border(0.8.dp, glass.divider, CircleShape)
                            .liquidPressable(onClick = { showGuideSheet = true }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = stringResource(R.string.guide_btn_cd),
                            tint = glass.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // In-app glowing reached alert banner so foreground users never miss an alert even if OEM hides heads-up banners
                val reachedPeer = if (paired) {
                    remoteDevices.firstOrNull { peer ->
                        val cycleKey = "${peer.id}:${peer.sessionId ?: peer.observedAt}"
                        peer.charging &&
                            peer.batteryLevel >= peer.threshold &&
                            mutedBannerCycles[cycleKey] != true
                    }
                } else null
                AnimatedVisibility(
                    visible = reachedPeer != null,
                    enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f),
                    exit = fadeOut(tween(180)),
                ) {
                    reachedPeer?.let { peer ->
                        val cycleKey = "${peer.id}:${peer.sessionId ?: peer.observedAt}"
                        LiquidGlassCard(
                            strong = true,
                            contentPadding = 14.dp,
                            modifier = Modifier.magicBorderBeam(
                                cornerRadius = 24.dp,
                                beamColor = glass.warning,
                                strokeWidth = 1.8.dp,
                                durationMillis = 2200,
                                active = true,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(glass.warningSurface)
                                        .border(0.9.dp, glass.warning.copy(alpha = 0.5f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        tint = glass.warning,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.banner_peer_reached_title, peer.name, peer.batteryLevel),
                                        color = glass.warning,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(R.string.banner_peer_reached_body, peer.threshold),
                                        color = glass.inkSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 16.5.sp,
                                    )
                                }
                                CraftGlassButton(
                                    text = stringResource(R.string.banner_btn_mute_cycle),
                                    accent = glass.warning,
                                    tintSurface = glass.warningSurface,
                                    borderColor = glass.warning.copy(alpha = 0.45f),
                                    onClick = {
                                        mutedBannerCycles[cycleKey] = true
                                        RemoteAlertTracker.muteSession(context, peer.id, peer.sessionId)
                                    },
                                )
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(1)).togetherWith(fadeOut(tween(1)))
                        } else {
                            val dir = if (targetState > initialState) 1 else -1
                            (fadeIn(CraftMotion.enterSpec()) +
                                scaleIn(CraftMotion.enterSpec(), initialScale = 0.985f) +
                                slideInHorizontally(CraftMotion.enterSpec()) { dir * it / 10 })
                                .togetherWith(
                                    fadeOut(CraftMotion.exitSpec()) +
                                        slideOutHorizontally(CraftMotion.exitSpec()) { -dir * it / 14 },
                                )
                        }
                    },
                    label = "tab_content_transition",
                ) { tab ->
                    val shouldAnimateEntrance = animatedTabs[tab] != true
                    val peerNowMs = nowMs + MonitorRuntime.serverClockOffsetMs
                    when (tab) {
                        0 -> HomeScreen(
                            localDeviceName = deviceNameDraft.trim().ifEmpty { Build.MODEL.orEmpty().ifBlank { "Android" } },
                            battery = battery,
                            threshold = threshold,
                            reminderIntervalMinutes = reminderIntervalMinutes,
                            monitoring = monitoring,
                            monitorHealthy = monitorHealthy,
                            chargeNotificationsReady = chargeNotificationsReady,
                            serverConfigured = serverConfigured,
                            firebaseConfigured = BuildConfig.FIREBASE_CONFIGURED,
                            paired = paired,
                            remoteDevices = remoteDevices,
                            nowMs = peerNowMs,
                            localEtaMinutes = localEtaMinutes,
                            overheatThresholdC = overheatThresholdC,
                            chargeCurvePoints = chargeCurvePoints,
                            chargeHistory = chargeHistory,
                            chargeHistoryStats = chargeHistoryStats,
                            legacyWorkerVersion = syncDiagnostics.lastProtocolVersion.takeIf { it in 1..3 },
                            activeSyncError = (syncDiagnostics.lastUploadError ?: syncDiagnostics.lastPollError)
                                ?.let { localizeSyncError(context, it) },
                            missingExactAlarm = !exactAlarmAllowed,
                            missingBatteryOptOff = !batteryOptimizationDisabled,
                            alarmVolumeZero = alarmOverrideEnabled && alarmVolumeZero,
                            dndSilencingAlarms = alarmOverrideEnabled && dndSilencingAlarms,
                            animateEntrance = shouldAnimateEntrance,
                            onToggleMonitoring = { enabled ->
                                monitoring = enabled
                                preferences.monitorEnabled = enabled
                                my.fgestudio.chargelink.widget.ChargeLinkTileService.requestSync(context)
                                if (enabled) {
                                    if (paired && serverConfigured) {
                                        runCatching { MonitorController.start(context, refreshConfig = true) }
                                            .onFailure {
                                                showMessage(
                                                    context.getString(R.string.msg_monitor_start_failed, it.message.orEmpty()),
                                                    true,
                                                )
                                            }
                                        if (preferences.lanRelayEnabled) {
                                            LanAlertRelay.start(context)
                                        }
                                    }
                                } else {
                                    preferences.endChargingSession()
                                    LanAlertRelay.stop()
                                    if (paired && serverConfigured && MonitorRuntime.running) {
                                        MonitorController.stopGracefully(context)
                                    } else {
                                        MonitorController.stop(context)
                                        if (paired && serverConfigured) {
                                            scope.launch {
                                                syncDeviceSerialized(liveSafeBattery().copy(charging = false))
                                            }
                                        }
                                    }
                                }
                            },
                            onThresholdPreview = { threshold = it },
                            onThresholdCommit = { committed ->
                                preferences.threshold = committed
                                if (monitoring && paired && serverConfigured) {
                                    runCatching { MonitorController.start(context, refreshConfig = true) }
                                } else if (paired && serverConfigured) {
                                    scope.launch { syncDeviceSerialized(liveSafeBattery()) }
                                }
                            },
                            onReminderIntervalChange = { minutes ->
                                reminderIntervalMinutes = minutes
                                preferences.reminderIntervalMinutes = minutes
                                if (monitoring && paired && serverConfigured) {
                                    runCatching { MonitorController.start(context, refreshConfig = true) }
                                }
                                showMessage(context.getString(R.string.msg_interval_saved, minutes))
                            },
                            onClearHistory = { MonitorRuntime.clearChargeHistory() },
                            onOpenServerSetup = { showServerDialog = true },
                            onOpenOneClickDeploy = { showOneClickDeploy = true },
                            onOpenGuide = { showGuideSheet = true },
                            onOpenDevicesTab = { selectedTab = 1 },
                            onOpenSettingsTab = { selectedTab = 2 },
                        )

                    1 -> DevicesScreen(
                        serverConfigured = serverConfigured,
                        firebaseConfigured = BuildConfig.FIREBASE_CONFIGURED,
                        paired = paired,
                        roomCode = roomCode,
                        pairingExpiresAt = pairingExpiresAt,
                        pairLocked = pairLocked,
                        activeInvite = activeInvite,
                        maxDevices = maxDevices,
                        joinCode = joinCode,
                        remoteDevices = remoteDevices,
                        busy = busy,
                        refreshing = refreshing,
                        nowMs = peerNowMs,
                        overheatThresholdC = overheatThresholdC,
                        webhookConfigured = webhookConfigured,
                        animateEntrance = shouldAnimateEntrance,
                        onJoinCodeChange = { joinCode = it },
                        onOpenServerSetup = { showServerDialog = true },
                        onOpenOneClickDeploy = { showOneClickDeploy = true },
                        onScanQr = { launchQrScan() },
                        onShareQr = { showQrShareDialog = true },
                        onCreateRoom = {
                            if (busy) return@DevicesScreen
                            val effectiveName = preferences.deviceName.trim()
                            if (effectiveName.isEmpty()) {
                                showMessage(context.getString(R.string.msg_enter_device_name), true)
                            } else {
                                busy = true
                                scope.launch {
                                    try {
                                        when (val res = backend().createRoom(preferences.deviceId, effectiveName, deviceIcon)) {
                                            is ApiResult.Success -> {
                                                preferences.savePairing(res.value)
                                                roomCode = res.value.roomCode
                                                pairingExpiresAt = res.value.expiresAt
                                                pairLocked = false
                                                activeInvite = null
                                                maxDevices = res.value.maxDevices
                                                paired = true
                                                showMessage(context.getString(R.string.msg_room_created))
                                            }
                                            is ApiResult.Error -> showMessage(localizeApiError(context, res), true)
                                        }
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        },
                        onJoinRoom = {
                            if (busy) return@DevicesScreen
                            val effectiveName = preferences.deviceName.trim()
                            if (effectiveName.isEmpty()) {
                                showMessage(context.getString(R.string.msg_enter_device_name), true)
                            } else if (joinCode.length != 8) {
                                showMessage(context.getString(R.string.msg_enter_full_code), true)
                            } else {
                                busy = true
                                val codeToJoin = joinCode
                                scope.launch {
                                    try {
                                        when (val res = backend().joinRoom(codeToJoin, preferences.deviceId, effectiveName, deviceIcon)) {
                                            is ApiResult.Success -> {
                                                preferences.savePairing(res.value)
                                                roomCode = res.value.roomCode
                                                pairingExpiresAt = 0L
                                                pairLocked = true
                                                activeInvite = null
                                                maxDevices = res.value.maxDevices
                                                joinCode = ""
                                                paired = true
                                                showMessage(context.getString(R.string.msg_room_joined))
                                            }
                                            is ApiResult.Error -> showMessage(localizeApiError(context, res), true)
                                        }
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        },
                        onGenerateInvite = { requestInviteCode() },
                        onCopyCode = { codeToCopy ->
                            copyPlainText(context, "ChargeLink Code", codeToCopy)
                            showMessage(context.getString(R.string.msg_code_copied))
                        },
                        onRefresh = { refreshConnectedDevices() },
                        onSendTestAlert = {
                            if (busy) return@DevicesScreen
                            busy = true
                            scope.launch {
                                try {
                                    val testEventId = "test-${UUID.randomUUID()}"
                                    val snap = liveSafeBattery()
                                    LanAlertRelay.sendThresholdAlert(
                                        context = context,
                                        preferences = preferences,
                                        battery = snap,
                                        eventId = testEventId,
                                        isTest = true,
                                    )
                                    when (
                                        val result = MonitorRuntime.syncMutex.withLock {
                                            backend().sendThresholdAlert(
                                                preferences,
                                                snap,
                                                testEventId,
                                            )
                                        }
                                    ) {
                                        is ApiResult.Success -> {
                                            when {
                                                result.value.sent > 0 -> showMessage(
                                                    context.getString(R.string.msg_test_sent, result.value.sent),
                                                )
                                                result.value.queuedForPoll > 0 -> showMessage(
                                                    context.getString(R.string.msg_test_queued_direct, result.value.queuedForPoll),
                                                )
                                                result.value.webhookDelivered -> showMessage(
                                                    context.getString(R.string.msg_test_webhook_sent),
                                                )
                                                result.value.duplicate -> showMessage(context.getString(R.string.msg_test_duplicate))
                                                else -> showMessage(context.getString(R.string.msg_test_no_targets), true)
                                            }
                                        }
                                        is ApiResult.Error -> showMessage(localizeApiError(context, result), true)
                                    }
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        onRequestLeave = { confirmLeave = true },
                        onRequestRemoveDevice = { device -> pendingRemoveDevice = device },
                    )

                    else -> SettingsScreen(
                        backendUrl = backendUrl,
                        hasAccessKey = serverAccessKey.isNotBlank(),
                        firebaseConfigured = BuildConfig.FIREBASE_CONFIGURED,
                        keystoreActive = keystoreActive,
                        screenShieldEnabled = screenShieldEnabled,
                        deviceName = deviceNameDraft,
                        deviceIcon = deviceIcon,
                        themeMode = themeMode,
                        paired = paired,
                        monitoring = monitoring,
                        monitorHealthy = monitorHealthy,
                        batteryOptimizationDisabled = batteryOptimizationDisabled,
                        exactAlarmAllowed = exactAlarmAllowed,
                        aggressiveWakeEnabled = aggressiveWakeEnabled,
                        lanRelayEnabled = lanRelayEnabled,
                        alarmOverrideEnabled = alarmOverrideEnabled,
                        lockscreenAlertEnabled = lockscreenAlertEnabled,
                        fullScreenIntentAllowed = fullScreenIntentAllowed,
                        overheatAlertEnabled = overheatAlertEnabled,
                        overheatThresholdC = overheatThresholdC,
                        quietHoursEnabled = quietHoursEnabled,
                        quietStartHour = quietStartHour,
                        quietEndHour = quietEndHour,
                        chargeNotificationsReady = chargeNotificationsReady,
                        silentMode = silentMode,
                        alarmVolumeZero = alarmVolumeZero,
                        dndSilencingAlarms = dndSilencingAlarms,
                        webhookConfigured = webhookConfigured,
                        webhookTesting = webhookTesting,
                        restrictiveOem = restrictiveOem,
                        syncDiagnostics = syncDiagnostics,
                        diagnosticTimeline = diagnosticTimeline,
                        selfTestSteps = selfTestSteps,
                        selfTestBusy = selfTestBusy,
                        syncBusy = refreshing,
                        nowMs = nowMs,
                        animateEntrance = shouldAnimateEntrance,
                        onOpenServerSetup = { showServerDialog = true },
                        onOpenOneClickDeploy = { showOneClickDeploy = true },
                        onOpenGuide = { showGuideSheet = true },
                        onOpenLicenses = { showLicenseSheet = true },
                        onScanQr = { launchQrScan() },
                        onShareQr = { showQrShareDialog = true },
                        onTestWebhook = { triggerWebhookTest() },
                        onDeviceNameChange = { deviceNameDraft = it },
                        onSaveDeviceName = {
                            val cleaned = deviceNameDraft.trim()
                            if (cleaned.isBlank()) {
                                showMessage(context.getString(R.string.msg_enter_device_name), true)
                            } else {
                                preferences.deviceName = cleaned
                                deviceNameDraft = cleaned
                                if (paired && serverConfigured) {
                                    scope.launch {
                                        when (val res = syncDeviceSerialized(liveSafeBattery())) {
                                            is ApiResult.Error -> showMessage(
                                                context.getString(
                                                    R.string.msg_name_saved_sync_failed,
                                                    localizeApiError(context, res),
                                                ),
                                                true,
                                            )
                                            is ApiResult.Success -> showMessage(context.getString(R.string.msg_name_saved))
                                        }
                                    }
                                } else {
                                    showMessage(context.getString(R.string.msg_name_saved))
                                }
                            }
                        },
                        onDeviceIconChange = { nextIcon ->
                            deviceIcon = nextIcon
                            preferences.deviceIcon = nextIcon
                            if (paired && serverConfigured) {
                                scope.launch { syncDeviceSerialized(liveSafeBattery()) }
                            }
                        },
                        onThemeModeChange = onThemeModeChange,
                        onScreenShieldChange = onScreenShieldChange,
                        onAggressiveWakeChange = { enabled ->
                            aggressiveWakeEnabled = enabled
                            preferences.aggressiveWakeEnabled = enabled
                            if (monitoring && paired && serverConfigured) {
                                runCatching { MonitorController.start(context, refreshConfig = true) }
                            }
                        },
                        onLanRelayChange = { enabled ->
                            lanRelayEnabled = enabled
                            preferences.lanRelayEnabled = enabled
                            if (enabled && monitoring && paired && serverConfigured) {
                                LanAlertRelay.start(context)
                            } else if (!enabled) {
                                LanAlertRelay.stop()
                            }
                        },
                        onAlarmOverrideChange = { enabled ->
                            alarmOverrideEnabled = enabled
                            preferences.alarmOverrideEnabled = enabled
                        },
                        onLockscreenAlertChange = { enabled ->
                            lockscreenAlertEnabled = enabled
                            preferences.lockscreenAlertEnabled = enabled
                        },
                        onOpenFullScreenIntentSettings = { openFullScreenIntentSettings(context) },
                        onOverheatAlertChange = { enabled ->
                            overheatAlertEnabled = enabled
                            preferences.overheatAlertEnabled = enabled
                        },
                        onOverheatThresholdChange = { temp ->
                            overheatThresholdC = temp
                            preferences.overheatThresholdC = temp
                        },
                        onQuietHoursChange = { enabled ->
                            quietHoursEnabled = enabled
                            preferences.quietHoursEnabled = enabled
                        },
                        onQuietWindowChange = { startH, endH ->
                            quietStartHour = startH
                            quietEndHour = endH
                            preferences.quietStartHour = startH
                            preferences.quietEndHour = endH
                        },
                        onSyncCheckNow = { refreshConnectedDevices() },
                        onRunSelfTest = { runEndToEndSelfTest() },
                        onCopyDiagnostics = { copyDiagnosticReport() },
                        onClearTimeline = { MonitorRuntime.clearTimeline() },
                        onRestartMonitor = {
                            runCatching { MonitorController.start(context, refreshConfig = true) }
                                .onSuccess { showMessage(context.getString(R.string.msg_monitor_restarting)) }
                                .onFailure {
                                    showMessage(
                                        context.getString(R.string.msg_monitor_start_failed, it.message.orEmpty()),
                                        true,
                                    )
                                }
                        },
                        onDisableBatteryOptimization = { openBatteryOptimizationSettings(context) },
                        onOpenExactAlarmSettings = { openExactAlarmSettings(context) },
                        onOpenStartupManager = { openStartupManager(context) },
                        onOpenAppDetailsSettings = { openAppDetailsSettings(context) },
                        onLocalTestNotification = {
                            ChargeAlertNotifier.show(
                                context = context,
                                title = context.getString(R.string.local_test_notif_title),
                                body = context.getString(R.string.local_test_notif_body),
                                notificationId = "local-notification-test".hashCode(),
                                playAlarmCue = true,
                                forceUrgent = true,
                            )
                            showMessage(context.getString(R.string.msg_local_test_sent))
                        },
                        onOpenAppNotificationSettings = { openAppNotificationSettings(context) },
                        onOpenNotificationSettings = { openChargeNotificationSettings(context) },
                        onOpenSoundSettings = { openSoundSettings(context) },
                    )
                    }
                }

                Spacer(Modifier.height(8.dp))
            }

            LiquidGlassDock(
                selectedTab = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier.align(Alignment.BottomCenter),
            )

            LiquidSonnerToast(
                message = message,
                messageId = messageId,
                isError = messageIsError,
                onDismiss = { message = null },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }

    if (showGuideSheet) {
        SetupGuideSheet(
            serverConfigured = serverConfigured,
            paired = paired,
            notificationsReady = chargeNotificationsReady,
            onDismiss = { showGuideSheet = false },
            onOpenServerSetup = { showServerDialog = true },
            onOpenOneClickDeploy = { showOneClickDeploy = true },
            onOpenDevicesTab = { selectedTab = 1 },
            onOpenSettingsTab = { selectedTab = 2 },
        )
    }

    if (showLicenseSheet) {
        LicenseSheet(onDismiss = { showLicenseSheet = false })
    }

    if (showQrShareDialog && serverConfigured) {
        val qrNowMs = nowMs + MonitorRuntime.serverClockOffsetMs
        val hasInvite = activeInvite != null
        val inviteValid = hasInvite && activeInvite!!.expiresAt > qrNowMs
        val initialEligible = paired && remoteDevices.isEmpty() && !pairLocked && roomCode.length == 8
        val initialValid = initialEligible && (pairingExpiresAt <= 0L || pairingExpiresAt > qrNowMs)
        val sharePairingCode = when {
            inviteValid -> activeInvite!!.inviteCode
            initialValid -> roomCode
            else -> null
        }
        val shareCodeExpired = when {
            hasInvite -> !inviteValid
            initialEligible -> !initialValid
            else -> false
        }
        QrShareDialog(
            backendUrl = backendUrl,
            accessKey = serverAccessKey,
            pairingCode = sharePairingCode,
            pairingCodeExpired = shareCodeExpired,
            paired = paired,
            canAttachInvite = paired && (remoteDevices.size + 1) < maxDevices,
            busy = busy,
            onGenerateInvite = { requestInviteCode() },
            onDismiss = { showQrShareDialog = false },
        )
    }

    if (showOneClickDeploy) {
        val guessedName = remember(backendUrl) {
            runCatching {
                val host = URI(backendUrl).host.orEmpty()
                if (host.endsWith(".workers.dev")) host.substringBefore('.') else "charge-link-api"
            }.getOrDefault("charge-link-api").ifBlank { "charge-link-api" }
        }
        OneClickDeployDialog(
            initialWorkerName = guessedName,
            initialAccessKey = serverAccessKey,
            onDismiss = { showOneClickDeploy = false },
            onDeployed = { deployedUrl, deployedKey, upgraded, deployedWebhook ->
                val urlChanged = deployedUrl != backendUrl
                backendUrl = deployedUrl
                serverAccessKey = deployedKey
                webhookConfigured = deployedWebhook
                preferences.backendUrl = deployedUrl
                preferences.serverAccessKey = deployedKey
                showOneClickDeploy = false
                if (urlChanged) {
                    PushTokenRegistrar.invalidateCache(context)
                    if (paired) {
                        clearLocalPairing(context.getString(R.string.msg_server_changed_unpaired))
                    } else {
                        showMessage(context.getString(R.string.msg_deploy_created, deployedUrl))
                    }
                } else {
                    PushTokenRegistrar.invalidateCache(context)
                    showMessage(
                        context.getString(
                            if (upgraded) R.string.msg_deploy_upgraded else R.string.msg_deploy_created,
                            deployedUrl,
                        ),
                    )
                    if (paired) {
                        PushTokenRegistrar.refresh(context)
                        refreshRoom()
                    }
                }
            },
        )
    }

    if (showServerDialog) {
        ServerSetupDialog(
            initialUrl = backendUrl,
            initialAccessKey = serverAccessKey,
            onDismiss = { showServerDialog = false },
            onOpenGuide = { showGuideSheet = true },
            onScanQr = { launchQrScan() },
            onOpenOneClickDeploy = { showOneClickDeploy = true },
            onSave = { newUrl, newKey ->
                val urlChanged = newUrl != backendUrl
                backendUrl = newUrl
                serverAccessKey = newKey
                preferences.backendUrl = newUrl
                preferences.serverAccessKey = newKey
                showServerDialog = false
                if (urlChanged) {
                    PushTokenRegistrar.invalidateCache(context)
                    if (paired) {
                        clearLocalPairing(context.getString(R.string.msg_server_changed_unpaired))
                    } else {
                        showMessage(context.getString(R.string.msg_server_saved))
                    }
                } else {
                    showMessage(context.getString(R.string.msg_server_saved))
                }
            },
        )
    }

    if (confirmLeave) {
        LiquidGlassConfirmDialog(
            title = stringResource(R.string.unpair_dialog_title),
            body = stringResource(R.string.unpair_dialog_body),
            cancelLabel = stringResource(R.string.unpair_btn_keep),
            confirmLabel = stringResource(R.string.unpair_btn_confirm),
            destructive = true,
            onDismiss = { confirmLeave = false },
            onConfirm = {
                if (busy) return@LiquidGlassConfirmDialog
                confirmLeave = false
                busy = true
                scope.launch {
                    try {
                        when (val result = backend().leaveRoom(preferences)) {
                            is ApiResult.Success -> clearLocalPairing(context.getString(R.string.msg_unpaired))
                            is ApiResult.Error -> {
                                if (result.httpStatus == 404 || result.httpStatus == 401 || !serverConfigured) {
                                    clearLocalPairing(context.getString(R.string.msg_unpaired))
                                } else {
                                    forceUnpairOffer = localizeApiError(context, result)
                                }
                            }
                        }
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }

    pendingRemoveDevice?.let { target ->
        LiquidGlassConfirmDialog(
            title = stringResource(R.string.remove_peer_title, target.name),
            body = stringResource(R.string.remove_peer_body),
            confirmLabel = stringResource(R.string.remove_peer_confirm),
            destructive = true,
            onDismiss = { pendingRemoveDevice = null },
            onConfirm = {
                if (busy) return@LiquidGlassConfirmDialog
                pendingRemoveDevice = null
                busy = true
                scope.launch {
                    try {
                        when (val result = backend().removeDevice(preferences, target.id)) {
                            is ApiResult.Success -> {
                                remoteDevices = remoteDevices.filterNot { it.id == target.id }
                                LanAlertRelay.clearPeers()
                                refreshRoom(silent = true)
                                showMessage(context.getString(R.string.msg_peer_removed, target.name))
                            }
                            is ApiResult.Error -> showMessage(localizeApiError(context, result), true)
                        }
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }

    if (forceUnpairOffer != null) {
        LiquidGlassConfirmDialog(
            title = stringResource(R.string.force_unpair_title),
            body = stringResource(R.string.force_unpair_body, forceUnpairOffer.orEmpty()),
            confirmLabel = stringResource(R.string.force_unpair_confirm),
            destructive = true,
            onDismiss = { forceUnpairOffer = null },
            onConfirm = {
                forceUnpairOffer = null
                clearLocalPairing(context.getString(R.string.msg_unpaired_local))
            },
        )
    }

    pendingQrPayload?.let { pending ->
        val hostLabel = remember(pending.backendUrl) {
            runCatching { URI(pending.backendUrl.orEmpty()).host.orEmpty() }
                .getOrDefault(pending.backendUrl.orEmpty())
                .ifBlank { pending.backendUrl.orEmpty() }
        }
        LiquidGlassConfirmDialog(
            title = stringResource(R.string.qr_confirm_server_title),
            body = stringResource(R.string.qr_confirm_server_body, hostLabel),
            confirmLabel = stringResource(R.string.qr_confirm_server_apply),
            destructive = false,
            onDismiss = { pendingQrPayload = null },
            onConfirm = {
                pendingQrPayload = null
                applyQrPayload(pending)
            },
        )
    }
}

@Composable
private fun rememberBatterySnapshot(): BatterySnapshot {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf(BatteryReader.read(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                snapshot = BatteryReader.read(receiverContext, intent)
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return snapshot
}
