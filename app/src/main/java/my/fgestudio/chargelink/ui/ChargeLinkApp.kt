package my.fgestudio.chargelink.ui

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import my.fgestudio.chargelink.data.SecureSecretStore
import my.fgestudio.chargelink.data.SetupQrCodec
import my.fgestudio.chargelink.data.SetupQrDecodeResult
import my.fgestudio.chargelink.monitor.MonitorController
import my.fgestudio.chargelink.monitor.MonitorRuntime
import my.fgestudio.chargelink.notifications.ChargeAlertNotifier
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import my.fgestudio.chargelink.notifications.RoomAlertReconciler
import my.fgestudio.chargelink.ui.components.LiquidGlassBackground
import my.fgestudio.chargelink.ui.components.LiquidGlassDock
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.LocalContentHazeState
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.qr.QrCodeUtils
import my.fgestudio.chargelink.ui.screens.DevicesScreen
import my.fgestudio.chargelink.ui.screens.HomeScreen
import my.fgestudio.chargelink.ui.screens.LicenseSheet
import my.fgestudio.chargelink.ui.screens.OneClickDeployDialog
import my.fgestudio.chargelink.ui.screens.QrShareDialog
import my.fgestudio.chargelink.ui.screens.ServerSetupDialog
import my.fgestudio.chargelink.ui.screens.SettingsScreen
import my.fgestudio.chargelink.ui.screens.SetupGuideSheet
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import java.net.URI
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
    var batteryOptimizationDisabled by remember { mutableStateOf(isBatteryOptimizationDisabled(context)) }
    var chargeNotificationsReady by remember { mutableStateOf(areChargeNotificationsReady(context)) }
    var silentMode by remember { mutableStateOf(isSilentMode(context)) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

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

    fun showMessage(text: String, error: Boolean = false) {
        message = text
        messageIsError = error
        messageId += 1
    }

    fun applyRemoteDevices(nextList: List<RemoteDevice>) {
        // Clear consumed one-time invite automatically once any new peer ID appears.
        if (nextList.any { next -> remoteDevices.none { it.id == next.id } }) {
            activeInvite = null
        }
        remoteDevices = nextList
    }

    fun clearLocalPairing(notice: String) {
        refreshJob?.cancel()
        refreshJob = null
        refreshing = false
        preferences.endChargingSession()
        preferences.leaveRoom()
        PushTokenRegistrar.invalidateCache(context)
        RemoteAlertTracker.clear(context)
        MonitorController.stop(context)
        paired = false
        roomCode = ""
        pairingExpiresAt = 0L
        pairLocked = false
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

    fun refreshRoom() {
        val currentRoom = preferences.roomCode
        if (!preferences.isPaired || currentRoom.isNullOrBlank() || !serverConfigured) return
        scope.launch {
            when (val result = backend().roomStatus(preferences)) {
                is ApiResult.Success -> {
                    if (!preferences.isPaired || preferences.roomCode != currentRoom) return@launch
                    maxDevices = result.value.maxDevices
                    if (result.value.pairingExpiresAt > 0L) {
                        pairingExpiresAt = result.value.pairingExpiresAt
                        preferences.pairingExpiresAt = result.value.pairingExpiresAt
                    }
                    pairLocked = result.value.pairLocked
                    val peers = result.value.devices.filter { it.id != preferences.deviceId }
                    applyRemoteDevices(peers)
                    RoomAlertReconciler.reconcile(context, preferences, result.value)
                    if (BuildConfig.FIREBASE_CONFIGURED && peers.isNotEmpty() && peers.none { it.pushReady }) {
                        showMessage(context.getString(R.string.msg_peer_push_not_ready), true)
                    }
                }
                is ApiResult.Error -> {
                    if (preferences.isPaired && preferences.roomCode == currentRoom) {
                        if (result.httpStatus == 401 && result.code == "UNAUTHORIZED") {
                            clearLocalPairing(localizeApiError(context, result))
                        } else {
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
                when (val localUpdate = backend().updateDevice(preferences, battery = liveSafeBattery())) {
                    is ApiResult.Error -> {
                        if (preferences.isPaired && preferences.roomCode == startRoom) {
                            if (localUpdate.httpStatus == 401 && localUpdate.code == "UNAUTHORIZED") {
                                clearLocalPairing(localizeApiError(context, localUpdate))
                            } else {
                                showMessage(localizeApiError(context, localUpdate), true)
                            }
                        }
                        return@launch
                    }
                    is ApiResult.Success -> Unit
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
                            maxDevices = status.value.maxDevices
                            if (status.value.pairingExpiresAt > 0L) {
                                pairingExpiresAt = status.value.pairingExpiresAt
                                preferences.pairingExpiresAt = status.value.pairingExpiresAt
                            }
                            pairLocked = status.value.pairLocked
                            latestDevices = status.value.devices.filter { it.id != preferences.deviceId }
                            applyRemoteDevices(latestDevices)
                            RoomAlertReconciler.reconcile(context, preferences, status.value)
                            nowMs = System.currentTimeMillis()
                            remoteResponded = latestDevices.any { device ->
                                device.id !in previousIds || device.lastSeen > (previousLastSeen[device.id] ?: 0L)
                            }
                            if (remoteResponded) break
                        }
                        is ApiResult.Error -> {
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
                // Always read fresh live hardware battery on resume instead of a stale composition snapshot.
                if (monitoring) {
                    runCatching { MonitorController.start(context, refreshConfig = true) }
                } else {
                    backend().updateDevice(preferences, battery = liveSafeBattery())
                }
                refreshRoom()

                while (preferences.isPaired && preferences.roomCode == activeRoom) {
                    delay(60_000L)
                    when (val result = backend().roomStatus(preferences)) {
                        is ApiResult.Success -> {
                            if (preferences.isPaired && preferences.roomCode == activeRoom) {
                                maxDevices = result.value.maxDevices
                                if (result.value.pairingExpiresAt > 0L) {
                                    pairingExpiresAt = result.value.pairingExpiresAt
                                    preferences.pairingExpiresAt = result.value.pairingExpiresAt
                                }
                                pairLocked = result.value.pairLocked
                                applyRemoteDevices(result.value.devices.filter { it.id != preferences.deviceId })
                                RoomAlertReconciler.reconcile(context, preferences, result.value)
                            }
                        }
                        is ApiResult.Error -> {
                            if (preferences.isPaired && preferences.roomCode == activeRoom &&
                                result.httpStatus == 401 && result.code == "UNAUTHORIZED"
                            ) {
                                clearLocalPairing(localizeApiError(context, result))
                                break
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(messageId) {
        if (message != null && !messageIsError) {
            delay(5_000L)
            message = null
        }
    }

    LaunchedEffect(monitoring, selectedTab, paired, activeInvite, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                monitorRunning = MonitorRuntime.running
                batteryOptimizationDisabled = isBatteryOptimizationDisabled(context)
                chargeNotificationsReady = areChargeNotificationsReady(context)
                silentMode = isSilentMode(context)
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
                    .verticalScroll(rememberScrollState())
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

                // Dismissable Liquid Glass toast banner
                AnimatedVisibility(
                    visible = message != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    val toastShape = RoundedCornerShape(16.dp)
                    val accent = if (messageIsError) glass.danger else glass.accent
                    val bg = if (messageIsError) glass.dangerSurface else glass.accentContainer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(toastShape)
                            .background(bg)
                            .border(0.8.dp, accent.copy(alpha = 0.45f), toastShape)
                            .padding(start = 15.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = message.orEmpty(),
                            color = accent,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                        )
                        IconButton(
                            onClick = { message = null },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.common_cancel),
                                tint = accent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { dir * it / 8 })
                            .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { -dir * it / 10 })
                    },
                    label = "tab_content_transition",
                ) { tab ->
                    when (tab) {
                        0 -> HomeScreen(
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
                            nowMs = nowMs,
                            onToggleMonitoring = { enabled ->
                                monitoring = enabled
                                preferences.monitorEnabled = enabled
                                if (enabled) {
                                    if (paired && serverConfigured) {
                                        runCatching { MonitorController.start(context, refreshConfig = true) }
                                            .onFailure {
                                                showMessage(
                                                    context.getString(R.string.msg_monitor_start_failed, it.message.orEmpty()),
                                                    true,
                                                )
                                            }
                                    }
                                } else {
                                    preferences.endChargingSession()
                                    if (paired && serverConfigured && MonitorRuntime.running) {
                                        MonitorController.stopGracefully(context)
                                    } else {
                                        MonitorController.stop(context)
                                        if (paired && serverConfigured) {
                                            scope.launch {
                                                backend().updateDevice(
                                                    preferences = preferences,
                                                    battery = liveSafeBattery().copy(charging = false),
                                                )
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
                                    scope.launch { backend().updateDevice(preferences, battery = liveSafeBattery()) }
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
                            onOpenServerSetup = { showServerDialog = true },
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
                        nowMs = nowMs,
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
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard.setPrimaryClip(ClipData.newPlainText("ChargeLink Code", codeToCopy))
                            showMessage(context.getString(R.string.msg_code_copied))
                        },
                        onRefresh = { refreshConnectedDevices() },
                        onSendTestAlert = {
                            if (busy) return@DevicesScreen
                            busy = true
                            scope.launch {
                                try {
                                    when (
                                        val result = backend().sendThresholdAlert(
                                            preferences,
                                            liveSafeBattery(),
                                            "test-${UUID.randomUUID()}",
                                        )
                                    ) {
                                        is ApiResult.Success -> {
                                            when {
                                                result.value.sent > 0 -> showMessage(
                                                    context.getString(R.string.msg_test_sent, result.value.sent),
                                                )
                                                result.value.queuedForPoll > 0 -> showMessage(
                                                    context.getString(R.string.msg_test_queued_direct, result.value.queuedForPoll),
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
                        chargeNotificationsReady = chargeNotificationsReady,
                        silentMode = silentMode,
                        restrictiveOem = restrictiveOem,
                        onOpenServerSetup = { showServerDialog = true },
                        onOpenOneClickDeploy = { showOneClickDeploy = true },
                        onOpenGuide = { showGuideSheet = true },
                        onOpenLicenses = { showLicenseSheet = true },
                        onScanQr = { launchQrScan() },
                        onShareQr = { showQrShareDialog = true },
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
                                        when (val res = backend().updateDevice(preferences, battery = liveSafeBattery())) {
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
                                scope.launch { backend().updateDevice(preferences, battery = liveSafeBattery()) }
                            }
                        },
                        onThemeModeChange = onThemeModeChange,
                        onScreenShieldChange = onScreenShieldChange,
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
                        onOpenStartupManager = { openStartupManager(context) },
                        onLocalTestNotification = {
                            ChargeAlertNotifier.show(
                                context = context,
                                title = context.getString(R.string.local_test_notif_title),
                                body = context.getString(R.string.local_test_notif_body),
                                notificationId = "local-notification-test".hashCode(),
                            )
                            showMessage(context.getString(R.string.msg_local_test_sent))
                        },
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
        val hasInvite = activeInvite != null
        val inviteValid = hasInvite && activeInvite!!.expiresAt > nowMs
        val initialEligible = paired && remoteDevices.isEmpty() && !pairLocked && roomCode.length == 8
        val initialValid = initialEligible && (pairingExpiresAt <= 0L || pairingExpiresAt > nowMs)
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
            onDeployed = { deployedUrl, deployedKey, upgraded ->
                val urlChanged = deployedUrl != backendUrl
                backendUrl = deployedUrl
                serverAccessKey = deployedKey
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
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.unpair_dialog_title)) },
            text = { Text(stringResource(R.string.unpair_dialog_body)) },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) {
                    Text(stringResource(R.string.unpair_btn_keep))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (busy) return@TextButton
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
                ) {
                    Text(stringResource(R.string.unpair_btn_confirm), color = glass.danger)
                }
            },
        )
    }

    pendingRemoveDevice?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemoveDevice = null },
            title = { Text(stringResource(R.string.remove_peer_title, target.name)) },
            text = { Text(stringResource(R.string.remove_peer_body)) },
            dismissButton = {
                TextButton(onClick = { pendingRemoveDevice = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (busy) return@TextButton
                        pendingRemoveDevice = null
                        busy = true
                        scope.launch {
                            try {
                                when (val result = backend().removeDevice(preferences, target.id)) {
                                    is ApiResult.Success -> {
                                        remoteDevices = remoteDevices.filterNot { it.id == target.id }
                                        showMessage(context.getString(R.string.msg_peer_removed, target.name))
                                    }
                                    is ApiResult.Error -> showMessage(localizeApiError(context, result), true)
                                }
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.remove_peer_confirm), color = glass.danger)
                }
            },
        )
    }

    if (forceUnpairOffer != null) {
        AlertDialog(
            onDismissRequest = { forceUnpairOffer = null },
            title = { Text(stringResource(R.string.force_unpair_title)) },
            text = { Text(stringResource(R.string.force_unpair_body, forceUnpairOffer.orEmpty())) },
            dismissButton = {
                TextButton(onClick = { forceUnpairOffer = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        forceUnpairOffer = null
                        clearLocalPairing(context.getString(R.string.msg_unpaired_local))
                    },
                ) {
                    Text(stringResource(R.string.force_unpair_confirm), color = glass.danger)
                }
            },
        )
    }

    pendingQrPayload?.let { pending ->
        val hostLabel = remember(pending.backendUrl) {
            runCatching { URI(pending.backendUrl.orEmpty()).host.orEmpty() }
                .getOrDefault(pending.backendUrl.orEmpty())
                .ifBlank { pending.backendUrl.orEmpty() }
        }
        AlertDialog(
            onDismissRequest = { pendingQrPayload = null },
            title = { Text(stringResource(R.string.qr_confirm_server_title)) },
            text = { Text(stringResource(R.string.qr_confirm_server_body, hostLabel)) },
            dismissButton = {
                TextButton(onClick = { pendingQrPayload = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingQrPayload = null
                        applyQrPayload(pending)
                    },
                ) {
                    Text(stringResource(R.string.qr_confirm_server_apply), color = glass.accent)
                }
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
