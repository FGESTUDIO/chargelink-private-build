package my.fgestudio.chargelink.ui

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.data.RemoteDevice
import my.fgestudio.chargelink.monitor.MonitorController
import my.fgestudio.chargelink.monitor.MonitorRuntime
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import my.fgestudio.chargelink.notifications.ChargeAlertNotifier
import my.fgestudio.chargelink.notifications.NotificationChannels
import java.util.Locale
import java.util.UUID

private val HeroInk = Color(0xFF13201D)
private val Ink: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFEAF5EF) else HeroInk
private val Leaf = Color(0xFF00A964)
private val Mint = Color(0xFF19E68C)
private val Mist: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF101A16) else Color(0xFFF3F7F5)
private val SoftGreen: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF183D2D) else Color(0xFFE2F8ED)
private val Muted: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFA6B9AF) else Color(0xFF62736D)
private val ErrorRed: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFF9B94) else Color(0xFFB3261E)
private val ErrorSurface: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF422725) else Color(0xFFFFE9E7)
private val WarningSurface: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3B301D) else Color(0xFFFFF3D8)
private val AmberText: Color @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFD28A) else Color(0xFF735B16)

@Composable
fun ChargeLinkTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF65DDA8), onPrimary = HeroInk,
        primaryContainer = SoftGreen, onPrimaryContainer = Ink,
        background = Mist, onBackground = Ink,
        surface = Color(0xFF1B2922), onSurface = Ink,
        outline = Color(0xFF41534A),
    ) else lightColorScheme(
        primary = Leaf, onPrimary = Color.White,
        primaryContainer = SoftGreen, onPrimaryContainer = Ink,
        background = Mist, onBackground = Ink,
        surface = Color.White, onSurface = Ink,
        outline = Color(0xFFD7E3DD), error = ErrorRed,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun ChargeLinkScreen(preferences: AppPreferences) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var confirmLeave by remember { mutableStateOf(false) }
    val backend = remember { BackendClient() }
    val scope = rememberCoroutineScope()
    val battery = rememberBatterySnapshot()

    var deviceName by remember { mutableStateOf(preferences.deviceName) }
    var threshold by remember { mutableStateOf(preferences.threshold) }
    var monitoring by remember { mutableStateOf(preferences.monitorEnabled) }
    var paired by remember { mutableStateOf(preferences.isPaired) }
    var roomCode by remember { mutableStateOf(preferences.roomCode.orEmpty()) }
    var joinCode by remember { mutableStateOf("") }
    var remoteDevices by remember { mutableStateOf<List<RemoteDevice>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var monitorRunning by remember { mutableStateOf(MonitorRuntime.running) }
    var batteryOptimizationDisabled by remember {
        mutableStateOf(isBatteryOptimizationDisabled(context))
    }
    var chargeNotificationsReady by remember {
        mutableStateOf(areChargeNotificationsReady(context))
    }
    var silentMode by remember { mutableStateOf(isSilentMode(context)) }
    val isHonorDevice = remember {
        Build.MANUFACTURER.contains("honor", ignoreCase = true) ||
            Build.MANUFACTURER.contains("huawei", ignoreCase = true)
    }
    val monitorHealthy = monitoring && monitorRunning

    fun showMessage(text: String, error: Boolean = false) {
        message = text
        messageIsError = error
    }

    fun refreshRoom() {
        if (!preferences.isPaired) return
        scope.launch {
            when (val result = backend.roomStatus(preferences)) {
                is ApiResult.Success -> {
                    remoteDevices = result.value.devices.filter { it.id != preferences.deviceId }
                    when {
                        remoteDevices.isEmpty() -> showMessage("等待另一台设备加入")
                        remoteDevices.none { it.pushReady } -> showMessage(
                            "另一台设备尚未完成推送注册，请在另一台设备打开新版 App",
                            true,
                        )
                    }
                }
                is ApiResult.Error -> showMessage(result.message, true)
            }
        }
    }

    fun refreshConnectedDevices() {
        if (!preferences.isPaired || refreshing) return
        refreshing = true
        showMessage("正在刷新设备状态…")
        scope.launch {
            try {
                val previousLastSeen = remoteDevices.associate { it.id to it.lastSeen }
                when (val localUpdate = backend.updateDevice(preferences, battery = battery)) {
                    is ApiResult.Error -> {
                        showMessage(localUpdate.message, true)
                        return@launch
                    }
                    is ApiResult.Success -> Unit
                }

                var remoteRefreshSupported = true
                val requestedCount = when (
                    val result = backend.requestStatusRefresh(
                        preferences,
                        "status-${UUID.randomUUID()}",
                    )
                ) {
                    is ApiResult.Success -> result.value.requested
                    is ApiResult.Error -> {
                        if (result.message == "找不到这个接口") {
                            remoteRefreshSupported = false
                            0
                        } else {
                            showMessage(result.message, true)
                            return@launch
                        }
                    }
                }

                var remoteResponded = false
                var latestDevices = remoteDevices
                val attempts = if (requestedCount > 0) 8 else 1
                for (attempt in 0 until attempts) {
                    if (attempt > 0) delay(1_000L)
                    when (val status = backend.roomStatus(preferences)) {
                        is ApiResult.Success -> {
                            latestDevices = status.value.devices.filter {
                                it.id != preferences.deviceId
                            }
                            remoteDevices = latestDevices
                            remoteResponded = latestDevices.any { device ->
                                device.lastSeen > (previousLastSeen[device.id] ?: device.lastSeen)
                            }
                            if (remoteResponded) break
                        }
                        is ApiResult.Error -> {
                            showMessage(status.message, true)
                            return@launch
                        }
                    }
                }

                when {
                    latestDevices.isEmpty() -> showMessage("等待另一台设备加入")
                    remoteResponded -> showMessage("状态已刷新")
                    !remoteRefreshSupported -> showMessage(
                        "已读取云端旧记录；线上刷新服务尚未升级，另一台设备没有被唤醒",
                        true,
                    )
                    requestedCount == 0 -> showMessage(
                        "已读取云端状态，但另一台设备暂时无法接收刷新请求",
                        true,
                    )
                    else -> showMessage(
                        "刷新请求已发出，但另一台设备暂未回应，请确认它可以上网",
                        true,
                    )
                }
            } finally {
                refreshing = false
            }
        }
    }

    LaunchedEffect(paired, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        if (paired) {
            PushTokenRegistrar.refresh(context) { result ->
                when (result) {
                    is ApiResult.Success -> {
                        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                            showMessage("本机通知权限未开启，请到系统设置允许通知", true)
                        }
                        refreshRoom()
                    }
                    is ApiResult.Error -> showMessage("本机推送注册失败：${result.message}", true)
                }
            }
            backend.updateDevice(preferences, battery = battery)
            if (monitoring) runCatching { MonitorController.start(context) }
            refreshRoom()

            while (preferences.isPaired) {
                delay(60_000L)
                when (val result = backend.roomStatus(preferences)) {
                    is ApiResult.Success -> {
                        remoteDevices = result.value.devices.filter {
                            it.id != preferences.deviceId
                        }
                    }
                    is ApiResult.Error -> Unit
                }
            }
        }
        }
    }

    LaunchedEffect(message) {
        if (message != null && !messageIsError) {
            delay(6_000L)
            message = null
        }
    }

    LaunchedEffect(monitoring, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
            monitorRunning = MonitorRuntime.running
            batteryOptimizationDisabled = isBatteryOptimizationDisabled(context)
            chargeNotificationsReady = areChargeNotificationsReady(context)
            silentMode = isSilentMode(context)
            delay(2_000L)
        }
        }
    }

    Scaffold(
        containerColor = Mist,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                listOf("首页", "设备", "设置").forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { NavigationGlyph(index) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { insets ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .padding(insets)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(HeroInk, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("ϟ", color = Mint, fontSize = 28.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("充电互联", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("ChargeLink · 随时互联", fontSize = 13.sp, color = Muted)
                }
                StatusPill(if (paired) "已配对" else "未配对", paired)
            }

            if (selectedTab == 0) BatteryHero(battery = battery, threshold = threshold)

            AnimatedVisibility(message != null) {
                Surface(
                    color = if (messageIsError) ErrorSurface else SoftGreen,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = message.orEmpty(),
                        color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        fontSize = 14.sp,
                    )
                }
            }

            if (selectedTab == 0) {
            SectionCard(title = "充电提醒", subtitle = "只提醒另一台设备 · 每分钟一次，直到断电") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${threshold}%", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Text(if (monitoring) "充电监测已开启" else "充电监测已暂停", color = Muted, fontSize = 13.sp)
                    }
                    Switch(
                        checked = monitoring,
                        onCheckedChange = { enabled ->
                            monitoring = enabled
                            preferences.monitorEnabled = enabled
                            if (enabled) {
                                runCatching { MonitorController.start(context) }
                                    .onFailure { showMessage("无法启动后台监测：${it.message}", true) }
                            } else {
                                preferences.endChargingSession()
                                MonitorController.stop(context)
                                if (paired) scope.launch {
                                    backend.updateDevice(preferences, battery = battery.copy(charging = false))
                                }
                            }
                        },
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(80, 90, 95, 100).forEach { preset ->
                        FilterChip(
                            selected = threshold == preset,
                            onClick = {
                                threshold = preset
                                preferences.threshold = preset
                                if (monitoring) runCatching { MonitorController.start(context) }
                                else if (paired) scope.launch { backend.updateDevice(preferences, battery = battery) }
                            },
                            label = { Text("$preset%", fontSize = 12.sp, maxLines = 1, softWrap = false) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Slider(
                    value = threshold.toFloat(),
                    onValueChange = { threshold = it.toInt() },
                    onValueChangeFinished = {
                        preferences.threshold = threshold
                        if (monitoring) runCatching { MonitorController.start(context) }
                        else if (paired) scope.launch { backend.updateDevice(preferences, battery = battery) }
                    },
                    valueRange = 50f..100f,
                    steps = 49,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("50%", color = Muted, fontSize = 12.sp)
                    Text("100%", color = Muted, fontSize = 12.sp)
                }
            }

            HomeDevicesCard(remoteDevices, paired, monitoring, monitorHealthy) { selectedTab = 1 }
            }

            if (selectedTab == 2) {
            SectionCard(title = "运行与通知", subtitle = "查看后台监测和通知权限") {
                MonitorHealthPanel(
                    monitoring = monitoring,
                    healthy = monitorHealthy,
                    paired = paired,
                    batteryOptimizationDisabled = batteryOptimizationDisabled,
                    isHonorDevice = isHonorDevice,
                    onRestart = {
                        runCatching { MonitorController.start(context) }
                            .onSuccess { showMessage("正在重新启动后台监测…") }
                            .onFailure { showMessage("无法启动后台监测：${it.message}", true) }
                    },
                    onDisableBatteryOptimization = {
                        openBatteryOptimizationSettings(context)
                    },
                    onOpenStartupManager = {
                        openStartupManager(context)
                    },
                )
                NotificationHealthPanel(
                    notificationsReady = chargeNotificationsReady,
                    silentMode = silentMode,
                    onLocalTest = {
                        ChargeAlertNotifier.show(
                            context = context,
                            title = "充电互联测试通知",
                            body = "如果你看到这条通知，代表本机接收功能正常。",
                            notificationId = "local-notification-test".hashCode(),
                        )
                        showMessage("已发出本机测试通知，请查看通知栏")
                    },
                    onOpenNotificationSettings = {
                        openChargeNotificationSettings(context)
                    },
                    onOpenSoundSettings = {
                        startFirstAvailable(
                            context,
                            listOf(Intent(Settings.ACTION_SOUND_SETTINGS)),
                        )
                    },
                )
            }
            SectionCard(title = "设备名称", subtitle = "另一台设备收到提醒时会显示这个名称") {
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it.take(32) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("设备名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
                Button(
                    onClick = {
                        val cleaned = deviceName.trim()
                        if (cleaned.isBlank()) {
                            showMessage("设备名称不能为空", true)
                        } else {
                            preferences.deviceName = cleaned
                            deviceName = cleaned
                            if (paired) scope.launch {
                                when (val result = backend.updateDevice(preferences, battery = battery)) {
                                    is ApiResult.Error -> showMessage("本机名称已保存，云端同步失败：${result.message}", true)
                                    is ApiResult.Success -> Unit
                                }
                            }
                            showMessage("设备名称已保存")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    Text("保存设备名称")
                }
            }

            SectionCard(title = "关于充电互联", subtitle = "版本 ${BuildConfig.VERSION_NAME}") {
                Text("两台设备只需能够上网，无需连接同一个 Wi-Fi。", color = Muted, fontSize = 14.sp)
                Text("此 App 负责提醒，不会直接停止充电。", color = Muted, fontSize = 14.sp)
            }
            }

            if (selectedTab == 1) {
            if (!paired) {
                PairingCard(
                    cloudReady = backend.isConfigured && BuildConfig.FIREBASE_CONFIGURED,
                    busy = busy,
                    joinCode = joinCode,
                    onJoinCodeChange = { joinCode = it },
                    onCreate = {
                        if (deviceName.trim().isEmpty()) {
                            showMessage("请先填写设备名称", true)
                        } else {
                            busy = true
                            preferences.deviceName = deviceName
                            scope.launch {
                                when (val result = backend.createRoom(preferences.deviceId, deviceName)) {
                                    is ApiResult.Success -> {
                                        preferences.savePairing(result.value)
                                        roomCode = result.value.roomCode
                                        paired = true
                                        showMessage("配对码已建立，请在另一台设备输入")
                                    }
                                    is ApiResult.Error -> showMessage(result.message, true)
                                }
                                busy = false
                            }
                        }
                    },
                    onJoin = {
                        if (joinCode.length != 8) {
                            showMessage("请输入完整配对码", true)
                        } else {
                            busy = true
                            preferences.deviceName = deviceName
                            scope.launch {
                                when (
                                    val result = backend.joinRoom(
                                        joinCode,
                                        preferences.deviceId,
                                        deviceName,
                                    )
                                ) {
                                    is ApiResult.Success -> {
                                        preferences.savePairing(result.value)
                                        roomCode = result.value.roomCode
                                        paired = true
                                        showMessage("配对成功，之后两台设备会互相提醒")
                                    }
                                    is ApiResult.Error -> showMessage(result.message, true)
                                }
                                busy = false
                            }
                        }
                    },
                )
            } else {
                ConnectedCard(
                    roomCode = roomCode,
                    devices = remoteDevices,
                    busy = busy,
                    refreshing = refreshing,
                    onCopy = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("配对码", roomCode))
                        showMessage("配对码已复制")
                    },
                    onRefresh = { refreshConnectedDevices() },
                    onTest = {
                        busy = true
                        scope.launch {
                            when (
                                val result = backend.sendThresholdAlert(
                                    preferences,
                                    battery,
                                    "test-${UUID.randomUUID()}",
                                )
                            ) {
                                is ApiResult.Success -> {
                                    when {
                                        result.value.sent > 0 -> showMessage(
                                            "测试提醒已发送给 ${result.value.sent} 台设备",
                                        )
                                        result.value.duplicate -> showMessage("本次测试提醒已经发送过")
                                        else -> showMessage(
                                            "没有可接收通知的设备，请在另一台设备打开新版 App 并允许通知",
                                            true,
                                        )
                                    }
                                }
                                is ApiResult.Error -> showMessage(result.message, true)
                            }
                            busy = false
                        }
                    },
                    onLeave = { confirmLeave = true },
                )
            }

            }
        }
        }
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("解除设备配对？") },
            text = { Text("解除后将停止互相提醒，需要重新输入配对码连接。") },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("保留配对") } },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    busy = true
                    scope.launch {
                        when (val result = backend.leaveRoom(preferences)) {
                            is ApiResult.Success -> {
                                preferences.leaveRoom()
                                RemoteAlertTracker.clear(context)
                                paired = false
                                roomCode = ""
                                remoteDevices = emptyList()
                                showMessage("已解除配对")
                            }
                            is ApiResult.Error -> showMessage(result.message, true)
                        }
                        busy = false
                    }
                }) { Text("解除配对") }
            },
        )
    }
}

@Composable
private fun BatteryHero(battery: BatterySnapshot, threshold: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = HeroInk),
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BatteryRing(battery.level, battery.charging)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (battery.charging) "正在充电" else "目前未充电",
                    color = if (battery.charging) Mint else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text("${battery.level}%", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                Text(
                    when {
                        !battery.charging -> "接通电源后，达到 ${threshold}% 提醒"
                        battery.level >= threshold -> "每分钟提醒另一台设备，直到断电"
                        else -> "距离提醒还有 ${threshold - battery.level}%"
                    },
                    color = Color(0xFFB7CBC3),
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun BatteryRing(level: Int, charging: Boolean) {
    Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            drawArc(
                color = Color(0xFF2D3B37),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(Color(0xFF69F8BD), Mint, Leaf)),
                startAngle = -90f,
                sweepAngle = 360f * level / 100f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Text(if (charging) "ϟ" else "•", color = if (charging) Mint else Color.White, fontSize = 34.sp)
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(subtitle, fontSize = 13.sp, color = Muted)
            content()
        }
    }
}

@Composable
private fun PairingCard(
    cloudReady: Boolean,
    busy: Boolean,
    joinCode: String,
    onJoinCodeChange: (String) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
) {
    SectionCard("连接另一台设备", "两台设备都安装本 App 后，只需配对一次") {
        if (!cloudReady) {
            Surface(color = WarningSurface, shape = RoundedCornerShape(12.dp)) {
                Text(
                    "通知服务暂未就绪，请稍后重新打开 App。",
                    color = AmberText,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
        Button(
            onClick = onCreate,
            enabled = cloudReady && !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(vertical = 14.dp),
        ) {
            Text(if (busy) "处理中…" else "在这台设备建立配对")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f))
            Text("或", color = Muted, modifier = Modifier.padding(horizontal = 12.dp), fontSize = 12.sp)
            HorizontalDivider(Modifier.weight(1f))
        }
        OutlinedTextField(
            value = joinCode,
            onValueChange = {
                onJoinCodeChange(
                    it.uppercase(Locale.ROOT).filter { char -> char in "23456789ABCDEFGHJKLMNPQRSTUVWXYZ" }.take(8),
                )
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("输入另一台设备显示的配对码") },
            placeholder = { Text("例如 A7K9M2QX") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            shape = RoundedCornerShape(14.dp),
        )
        OutlinedButton(
            onClick = onJoin,
            enabled = cloudReady && !busy && joinCode.length == 8,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(vertical = 14.dp),
        ) {
            Text("使用配对码加入")
        }
    }
}

@Composable
private fun ConnectedCard(
    roomCode: String,
    devices: List<RemoteDevice>,
    busy: Boolean,
    refreshing: Boolean,
    onCopy: () -> Unit,
    onRefresh: () -> Unit,
    onTest: () -> Unit,
    onLeave: () -> Unit,
) {
    SectionCard("设备连接", "不同网络也能接收提醒，无需保持 App 在前台") {
        Surface(color = SoftGreen, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (devices.isEmpty()) "在另一台设备输入 · 10 分钟内有效" else "已完成配对 · 配对码已使用", color = Muted, fontSize = 12.sp)
                    Text(roomCode, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                }
                if (devices.isEmpty()) OutlinedButton(onClick = onCopy, shape = RoundedCornerShape(12.dp)) { Text("复制") }
            }
        }

        if (devices.isEmpty()) {
            Text("目前还没有检测到另一台设备", color = Muted, fontSize = 14.sp)
        } else {
            devices.forEachIndexed { index, device ->
                RemoteDeviceRow(device)
                if (index != devices.lastIndex) HorizontalDivider(color = Color(0xFFE9EFEC))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onRefresh,
                enabled = !busy && !refreshing,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                if (refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("刷新中…")
                } else {
                    Text("刷新状态")
                }
            }
            Button(
                onClick = onTest,
                enabled = !busy && devices.isNotEmpty(),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HeroInk),
            ) { Text("测试提醒", color = Color.White) }
        }
        OutlinedButton(
            onClick = onLeave,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text("解除配对")
        }
    }
}

@Composable
private fun RemoteDeviceRow(device: RemoteDevice) {
    val relative = if (device.lastSeen > 0) {
        DateUtils.getRelativeTimeSpanString(
            device.lastSeen,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        ).toString()
    } else "尚未上报"
    val stale = device.lastSeen <= 0L ||
        System.currentTimeMillis() - device.lastSeen > REMOTE_STALE_AFTER_MS
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(42.dp).background(if (device.charging) SoftGreen else Mist, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (device.charging) "ϟ" else "▯", color = if (device.charging) Leaf else Muted, fontSize = 20.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, color = Ink, fontWeight = FontWeight.SemiBold)
            Text(
                "$relative · ${if (device.charging) "正在充电" else "未充电"} · ${if (device.pushReady) "推送已就绪" else "推送未注册"}",
                color = if (device.pushReady && !stale) Muted else ErrorRed,
                fontSize = 12.sp,
            )
            if (stale) {
                Text(
                    "这是上次同步的状态，点击刷新获取最新电量",
                    color = ErrorRed,
                    fontSize = 12.sp,
                )
            }
        }
        Text("${device.batteryLevel}%", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MonitorHealthPanel(
    monitoring: Boolean,
    healthy: Boolean,
    paired: Boolean,
    batteryOptimizationDisabled: Boolean,
    isHonorDevice: Boolean,
    onRestart: () -> Unit,
    onDisableBatteryOptimization: () -> Unit,
    onOpenStartupManager: () -> Unit,
) {
    Surface(
        color = when {
            !paired || !monitoring -> Mist
            healthy -> SoftGreen
            else -> ErrorSurface
        },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(
                when {
                    !paired -> "完成配对后将自动开始监测"
                    !monitoring -> "后台监测已关闭"
                    healthy -> "后台监测正在运行"
                    else -> "后台监测暂未就绪"
                },
                color = if (paired && monitoring && !healthy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
            if (paired && monitoring && !healthy) {
                Text(
                    "重新启动监测后，设备会继续上报充电状态。",
                    color = ErrorRed,
                    fontSize = 12.sp,
                )
                OutlinedButton(
                    onClick = onRestart,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("重新启动监测") }
            }
            if (monitoring && !batteryOptimizationDisabled) {
                Text(
                    "如果锁屏后收不到提醒，可在电池设置中允许后台运行。",
                    color = Muted,
                    fontSize = 12.sp,
                )
                OutlinedButton(
                    onClick = onDisableBatteryOptimization,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("检查后台运行权限") }
            }
            if (monitoring && isHonorDevice) {
                Text(
                    "荣耀/华为还需在“应用启动管理”中改为手动管理，并打开全部 3 个开关。",
                    color = Muted,
                    fontSize = 12.sp,
                )
                OutlinedButton(
                    onClick = onOpenStartupManager,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("打开应用启动管理") }
            }
        }
    }
}

@Composable
private fun NotificationHealthPanel(
    notificationsReady: Boolean,
    silentMode: Boolean,
    onLocalTest: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenSoundSettings: () -> Unit,
) {
    val needsAttention = !notificationsReady || silentMode
    Surface(
        color = if (needsAttention) WarningSurface else SoftGreen,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(
                if (notificationsReady) "本机提醒通知已开启" else "本机提醒通知被关闭",
                color = if (notificationsReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
            if (!notificationsReady) {
                Text(
                    "系统不会显示充电提醒，请重新允许“充电提醒”通知通道。",
                    color = ErrorRed,
                    fontSize = 12.sp,
                )
                OutlinedButton(
                    onClick = onOpenNotificationSettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("打开通知设置") }
            }
            if (silentMode) {
                Text(
                    "设备当前处于静音模式，提醒可能不会响铃或弹出横幅。",
                    color = AmberText,
                    fontSize = 12.sp,
                )
                OutlinedButton(
                    onClick = onOpenSoundSettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("打开声音设置") }
            }
            OutlinedButton(
                onClick = onLocalTest,
                enabled = notificationsReady,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text("测试本机通知") }
        }
    }
}

private fun isBatteryOptimizationDisabled(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java)
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

private fun areChargeNotificationsReady(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    val manager = context.getSystemService(NotificationManager::class.java)
    val channel = manager.getNotificationChannel(NotificationChannels.ALERTS)
    return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
}

private fun isSilentMode(context: Context): Boolean {
    val audioManager = context.getSystemService(AudioManager::class.java)
    return audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL
}

private fun openChargeNotificationSettings(context: Context) {
    val appNotification = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    val channelNotification = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        putExtra(Settings.EXTRA_CHANNEL_ID, NotificationChannels.ALERTS)
    }
    startFirstAvailable(context, listOf(channelNotification, appNotification))
}

private fun openBatteryOptimizationSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
    )
    startFirstAvailable(context, intents)
}

private fun openStartupManager(context: Context) {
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
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
        ),
        Intent("huawei.intent.action.HSM_PROTECTED_APPS"),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
    )
    startFirstAvailable(context, intents)
}

private fun startFirstAvailable(context: Context, intents: List<Intent>) {
    for (intent in intents) {
        try {
            context.startActivity(intent)
            return
        } catch (_: Exception) {
            // Try the next system settings screen.
        }
    }
}

private const val REMOTE_STALE_AFTER_MS = 20 * 60_000L

@Composable
private fun StatusPill(label: String, active: Boolean) {
    Surface(
        color = if (active) SoftGreen else Color(0xFFE8EEEB),
        shape = CircleShape,
    ) {
        Text(
            label,
            color = if (active) MaterialTheme.colorScheme.primary else Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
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


@Composable
private fun HomeDevicesCard(devices: List<RemoteDevice>, paired: Boolean, monitoring: Boolean, healthy: Boolean, onOpen: () -> Unit) {
    SectionCard("互联状态", if (!paired) "完成配对后自动开始监测" else if (!monitoring) "监测已暂停" else if (healthy) "监测正常 · 电量变化时自动同步" else "监测暂未就绪，请到设置页检查") {
        if (paired && devices.isNotEmpty()) devices.forEach { RemoteDeviceRow(it) }
        else Text(if (paired) "等待另一台设备加入" else "连接手机和平板，让它们互相提醒。", color = Muted, fontSize = 14.sp)
        OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Text(if (paired) "管理设备" else "开始配对")
        }
    }
}

@Composable
private fun NavigationGlyph(index: Int) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(24.dp)) {
        val stroke = 1.8.dp.toPx()
        when (index) {
            0 -> {
                drawLine(color, Offset(size.width * .15f, size.height * .45f), Offset(size.width * .5f, size.height * .15f), stroke, StrokeCap.Round)
                drawLine(color, Offset(size.width * .5f, size.height * .15f), Offset(size.width * .85f, size.height * .45f), stroke, StrokeCap.Round)
                drawRoundRect(color, Offset(size.width * .25f, size.height * .43f), Size(size.width * .5f, size.height * .42f), style = Stroke(stroke))
            }
            1 -> {
                drawRoundRect(color, Offset(size.width * .1f, size.height * .1f), Size(size.width * .48f, size.height * .7f), style = Stroke(stroke))
                drawRoundRect(color, Offset(size.width * .52f, size.height * .3f), Size(size.width * .34f, size.height * .6f), style = Stroke(stroke))
            }
            else -> {
                drawCircle(color, size.width * .28f, style = Stroke(stroke))
                drawCircle(color, size.width * .09f, style = Stroke(stroke))
                for (i in 0..7) {
                    val angle = i * Math.PI / 4
                    val dx = kotlin.math.cos(angle).toFloat()
                    val dy = kotlin.math.sin(angle).toFloat()
                    drawLine(color, center + Offset(dx, dy) * size.width * .3f, center + Offset(dx, dy) * size.width * .42f, stroke, StrokeCap.Round)
                }
            }
        }
    }
}
