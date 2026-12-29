package my.fgestudio.chargelink.ui.screens

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.monitor.DiagnosticEvent
import my.fgestudio.chargelink.monitor.DiagnosticLevel
import my.fgestudio.chargelink.monitor.SyncDiagnostics
import my.fgestudio.chargelink.ui.components.BentoActionTile
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftShimmerButton
import my.fgestudio.chargelink.ui.components.GlassSectionHeader
import my.fgestudio.chargelink.ui.components.LiquidGlassCard
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.LiquidSegmentedBar
import my.fgestudio.chargelink.ui.components.LiquidToggle
import my.fgestudio.chargelink.ui.components.StaggeredCraftItem
import my.fgestudio.chargelink.ui.components.glassOutlinedTextFieldColors
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SelfTestStepStatus { RUNNING, PASS, WARN, FAIL }

data class SelfTestStep(
    val title: String,
    val detail: String,
    val status: SelfTestStepStatus,
)

@Composable
fun SettingsScreen(
    backendUrl: String,
    hasAccessKey: Boolean,
    firebaseConfigured: Boolean,
    keystoreActive: Boolean,
    screenShieldEnabled: Boolean,
    deviceName: String,
    deviceIcon: String,
    themeMode: String,
    paired: Boolean,
    monitoring: Boolean,
    monitorHealthy: Boolean,
    batteryOptimizationDisabled: Boolean,
    exactAlarmAllowed: Boolean = true,
    aggressiveWakeEnabled: Boolean = true,
    lanRelayEnabled: Boolean = true,
    alarmOverrideEnabled: Boolean = true,
    lockscreenAlertEnabled: Boolean = true,
    fullScreenIntentAllowed: Boolean = true,
    overheatAlertEnabled: Boolean = true,
    overheatThresholdC: Int = 42,
    quietHoursEnabled: Boolean = false,
    quietStartHour: Int = 23,
    quietEndHour: Int = 7,
    chargeNotificationsReady: Boolean,
    silentMode: Boolean,
    alarmVolumeZero: Boolean = false,
    dndSilencingAlarms: Boolean = false,
    webhookConfigured: Boolean = false,
    webhookTesting: Boolean = false,
    restrictiveOem: Boolean,
    syncDiagnostics: SyncDiagnostics = SyncDiagnostics(),
    diagnosticTimeline: List<DiagnosticEvent> = emptyList(),
    selfTestSteps: List<SelfTestStep> = emptyList(),
    selfTestBusy: Boolean = false,
    syncBusy: Boolean = false,
    nowMs: Long = System.currentTimeMillis(),
    animateEntrance: Boolean = true,
    onOpenServerSetup: () -> Unit,
    onOpenOneClickDeploy: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenLicenses: () -> Unit,
    onScanQr: () -> Unit,
    onShareQr: () -> Unit,
    onTestWebhook: () -> Unit = {},
    onDeviceNameChange: (String) -> Unit,
    onSaveDeviceName: () -> Unit,
    onDeviceIconChange: (String) -> Unit,
    onThemeModeChange: (String) -> Unit,
    onScreenShieldChange: (Boolean) -> Unit,
    onAggressiveWakeChange: (Boolean) -> Unit = {},
    onLanRelayChange: (Boolean) -> Unit = {},
    onAlarmOverrideChange: (Boolean) -> Unit = {},
    onLockscreenAlertChange: (Boolean) -> Unit = {},
    onOpenFullScreenIntentSettings: () -> Unit = {},
    onOverheatAlertChange: (Boolean) -> Unit = {},
    onOverheatThresholdChange: (Int) -> Unit = {},
    onQuietHoursChange: (Boolean) -> Unit = {},
    onQuietWindowChange: (Int, Int) -> Unit = { _, _ -> },
    onSyncCheckNow: () -> Unit = {},
    onRunSelfTest: () -> Unit = {},
    onCopyDiagnostics: () -> Unit = {},
    onClearTimeline: () -> Unit = {},
    onRestartMonitor: () -> Unit,
    onDisableBatteryOptimization: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit = {},
    onOpenStartupManager: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit = {},
    onLocalTestNotification: () -> Unit,
    onOpenAppNotificationSettings: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit,
    onOpenSoundSettings: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val serverReady = AppPreferences.isValidBackendUrl(backendUrl)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1. Self-Hosted Server Configuration Card
        StaggeredCraftItem(index = 0, animate = animateEntrance) {
            LiquidGlassCard(strong = true) {
                GlassSectionHeader(
                    title = stringResource(R.string.settings_server_title),
                    subtitle = stringResource(R.string.settings_server_subtitle),
                    trailing = {
                        LiquidGlassPill(
                            label = if (serverReady) {
                                stringResource(R.string.settings_server_ready)
                            } else {
                                stringResource(R.string.settings_server_unset)
                            },
                            icon = if (serverReady) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            accent = if (serverReady) glass.accent else glass.warning,
                            container = if (serverReady) glass.accentContainer else glass.warningSurface,
                        )
                    },
                )

                val boxShape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(boxShape)
                        .background(if (glass.isDark) Color(0x18FFFFFF) else Color(0x88FFFFFF))
                        .border(0.8.dp, glass.divider, boxShape)
                        .padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (serverReady) backendUrl else stringResource(R.string.settings_server_empty_hint),
                        color = if (serverReady) glass.ink else glass.inkSecondary,
                        fontSize = 13.sp,
                        fontFamily = if (serverReady) FontFamily.Monospace else FontFamily.Default,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaParts = buildList {
                        if (hasAccessKey) add(stringResource(R.string.settings_server_key_set))
                        add(
                            if (firebaseConfigured) {
                                stringResource(R.string.settings_firebase_built_in)
                            } else {
                                stringResource(R.string.device_direct_ready)
                            },
                        )
                    }
                    Text(
                        text = metaParts.joinToString(" · "),
                        color = glass.inkSecondary,
                        fontSize = 11.5.sp,
                    )
                    if (webhookConfigured) {
                        LiquidGlassPill(
                            label = stringResource(R.string.settings_webhook_active_pill),
                            icon = Icons.Rounded.Power,
                            accent = glass.accent,
                            container = glass.accentContainer,
                        )
                    }
                }

                if (serverReady && paired && webhookConfigured) {
                    CraftGlassButton(
                        text = stringResource(
                            if (webhookTesting) R.string.settings_btn_webhook_testing else R.string.settings_btn_webhook_test,
                        ),
                        icon = Icons.Rounded.Power,
                        accent = glass.accent,
                        borderColor = glass.accent.copy(alpha = 0.40f),
                        enabled = !webhookTesting,
                        loading = webhookTesting,
                        onClick = onTestWebhook,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                CraftShimmerButton(
                    text = stringResource(if (serverReady) R.string.deploy_btn_upgrade else R.string.deploy_btn_entry),
                    icon = Icons.Rounded.CloudUpload,
                    shimmer = !serverReady,
                    onClick = onOpenOneClickDeploy,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BentoActionTile(
                        title = stringResource(R.string.bento_edit_server),
                        icon = Icons.Rounded.Edit,
                        accent = glass.accent,
                        onClick = onOpenServerSetup,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    BentoActionTile(
                        title = stringResource(R.string.quickstart_guide_link),
                        icon = Icons.AutoMirrored.Rounded.HelpOutline,
                        accent = glass.ink,
                        onClick = onOpenGuide,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }

                CraftGlassButton(
                    text = stringResource(if (serverReady) R.string.qr_btn_share_server else R.string.qr_btn_scan),
                    icon = if (serverReady) Icons.Rounded.QrCode2 else Icons.Rounded.QrCodeScanner,
                    accent = glass.accent,
                    borderColor = glass.accent.copy(alpha = 0.35f),
                    onClick = if (serverReady) onShareQr else onScanQr,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // 2. Device Identity Card
        StaggeredCraftItem(index = 1, animate = animateEntrance) {
            LiquidGlassCard {
                GlassSectionHeader(
                    title = stringResource(R.string.settings_device_title),
                )

                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { onDeviceNameChange(it.take(32)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.settings_device_name_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = glassOutlinedTextFieldColors(),
                )

                LiquidSegmentedBar(
                    options = listOf(
                        "phone" to stringResource(R.string.icon_phone),
                        "tablet" to stringResource(R.string.icon_tablet),
                    ),
                    selected = if (deviceIcon == "tablet") "tablet" else "phone",
                    onSelect = onDeviceIconChange,
                )

                CraftShimmerButton(
                    text = stringResource(R.string.settings_device_save),
                    icon = Icons.Rounded.Check,
                    shimmer = false,
                    onClick = onSaveDeviceName,
                )
            }
        }

        // 3. Appearance (Theme) Card
        StaggeredCraftItem(index = 2, animate = animateEntrance) {
            LiquidGlassCard {
                GlassSectionHeader(
                    title = stringResource(R.string.settings_appearance_title),
                )
                LiquidSegmentedBar(
                    options = listOf(
                        AppPreferences.THEME_SYSTEM to stringResource(R.string.theme_system),
                        AppPreferences.THEME_DARK to stringResource(R.string.theme_dark),
                        AppPreferences.THEME_LIGHT to stringResource(R.string.theme_light),
                    ),
                    selected = themeMode,
                    onSelect = onThemeModeChange,
                )
            }
        }

        // 4. Background Reliability & Notification Diagnostics Card
        StaggeredCraftItem(index = 3, animate = animateEntrance) {
            val readinessScore = listOf(
                chargeNotificationsReady,
                exactAlarmAllowed,
                batteryOptimizationDisabled,
                !paired || !monitoring || monitorHealthy,
            ).count { it }
            LiquidGlassCard {
                GlassSectionHeader(
                    title = stringResource(R.string.settings_health_title),
                    subtitle = stringResource(R.string.settings_health_subtitle),
                    trailing = {
                        LiquidGlassPill(
                            label = stringResource(R.string.health_readiness_pill, readinessScore, 4),
                            accent = if (readinessScore == 4) glass.accent else glass.warning,
                            container = if (readinessScore == 4) glass.accentContainer else glass.warningSurface,
                        )
                    },
                )

                val monitorStatusColor = when {
                    !paired || !monitoring -> glass.inkSecondary
                    monitorHealthy -> glass.accent
                    else -> glass.danger
                }
                val monitorBg = when {
                    !paired || !monitoring -> if (glass.isDark) Color(0x18FFFFFF) else Color(0x88FFFFFF)
                    monitorHealthy -> glass.accentContainer
                    else -> glass.dangerSurface
                }
                DiagnosticPanel(background = monitorBg, borderColor = monitorStatusColor.copy(alpha = 0.35f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (monitorHealthy) Icons.Rounded.CheckCircle else Icons.Rounded.BatteryAlert,
                            contentDescription = null,
                            tint = monitorStatusColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = when {
                                !paired -> stringResource(R.string.health_monitor_unpaired)
                                !monitoring -> stringResource(R.string.health_monitor_paused)
                                monitorHealthy -> stringResource(R.string.health_monitor_running)
                                else -> stringResource(R.string.health_monitor_stopped)
                            },
                            color = monitorStatusColor,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                        )
                    }
                    if (paired && monitoring && !monitorHealthy) {
                        Text(
                            text = stringResource(R.string.health_monitor_restart_hint),
                            color = glass.danger,
                            fontSize = 12.sp,
                        )
                        CraftGlassButton(
                            text = stringResource(R.string.health_btn_restart),
                            accent = glass.danger,
                            borderColor = glass.danger.copy(alpha = 0.45f),
                            onClick = onRestartMonitor,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (monitoring && !batteryOptimizationDisabled) {
                        Text(
                            text = stringResource(R.string.health_battery_opt_hint),
                            color = glass.inkSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    if (monitoring && restrictiveOem) {
                        Text(
                            text = stringResource(
                                if (my.fgestudio.chargelink.ui.isHonorOrHuaweiOem()) {
                                    R.string.diag_honor_checklist
                                } else {
                                    R.string.health_oem_hint
                                },
                            ),
                            color = glass.inkSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                        )
                    }
                    HorizontalDivider(color = glass.divider)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.anti_freeze_title),
                                color = glass.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.anti_freeze_desc),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        LiquidToggle(
                            checked = aggressiveWakeEnabled,
                            onCheckedChange = onAggressiveWakeChange,
                        )
                    }
                    HorizontalDivider(color = glass.divider)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.lan_relay_title),
                                color = glass.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (lanRelayEnabled && syncDiagnostics.lanRelayActive) {
                                LiquidGlassPill(
                                    label = if (syncDiagnostics.lanPeerCount > 0) {
                                        stringResource(R.string.lan_relay_pill_peers, syncDiagnostics.lanPeerCount)
                                    } else {
                                        stringResource(R.string.lan_relay_pill_listening)
                                    },
                                    accent = glass.accent,
                                    container = glass.accentContainer,
                                )
                            }
                            Text(
                                text = stringResource(R.string.lan_relay_desc),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        LiquidToggle(
                            checked = lanRelayEnabled,
                            onCheckedChange = onLanRelayChange,
                        )
                    }
                }

                val audioBlocked = silentMode || (alarmOverrideEnabled && (alarmVolumeZero || dndSilencingAlarms))
                val notifNeedsAttention = !chargeNotificationsReady || audioBlocked || (lockscreenAlertEnabled && !fullScreenIntentAllowed)
                val notifColor = when {
                    !chargeNotificationsReady -> glass.danger
                    audioBlocked || (lockscreenAlertEnabled && !fullScreenIntentAllowed) -> glass.warning
                    else -> glass.accent
                }
                DiagnosticPanel(
                    background = if (notifNeedsAttention) glass.warningSurface else glass.accentContainer,
                    borderColor = notifColor.copy(alpha = 0.35f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = when {
                                !chargeNotificationsReady -> Icons.Rounded.NotificationsOff
                                audioBlocked -> Icons.AutoMirrored.Rounded.VolumeOff
                                else -> Icons.Rounded.NotificationsActive
                            },
                            contentDescription = null,
                            tint = notifColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (chargeNotificationsReady) {
                                stringResource(R.string.health_notif_ready)
                            } else {
                                stringResource(R.string.health_notif_blocked)
                            },
                            color = notifColor,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                        )
                    }
                    if (!chargeNotificationsReady) {
                        Text(
                            text = stringResource(R.string.health_notif_blocked_hint),
                            color = glass.danger,
                            fontSize = 12.sp,
                        )
                        CraftGlassButton(
                            text = stringResource(R.string.health_btn_enable_notif),
                            icon = Icons.Rounded.NotificationsActive,
                            accent = glass.danger,
                            borderColor = glass.danger.copy(alpha = 0.45f),
                            onClick = onOpenNotificationSettings,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (alarmOverrideEnabled && (alarmVolumeZero || dndSilencingAlarms)) {
                        Text(
                            text = stringResource(
                                if (dndSilencingAlarms) R.string.health_dnd_alarms_blocked_hint else R.string.health_alarm_vol_zero_hint,
                            ),
                            color = glass.warning,
                            fontSize = 12.sp,
                        )
                        CraftGlassButton(
                            text = stringResource(R.string.health_btn_sound_settings),
                            accent = glass.warning,
                            borderColor = glass.warning.copy(alpha = 0.45f),
                            onClick = onOpenSoundSettings,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (silentMode) {
                        Text(
                            text = stringResource(R.string.health_silent_hint),
                            color = glass.warning,
                            fontSize = 12.sp,
                        )
                        CraftGlassButton(
                            text = stringResource(R.string.health_btn_sound_settings),
                            accent = glass.warning,
                            borderColor = glass.warning.copy(alpha = 0.45f),
                            onClick = onOpenSoundSettings,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    HorizontalDivider(color = glass.divider)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.alarm_override_title),
                                color = glass.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.alarm_override_desc),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        LiquidToggle(
                            checked = alarmOverrideEnabled,
                            onCheckedChange = onAlarmOverrideChange,
                        )
                    }
                    HorizontalDivider(color = glass.divider)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.lockscreen_alert_toggle_title),
                                color = glass.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.lockscreen_alert_toggle_desc),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        LiquidToggle(
                            checked = lockscreenAlertEnabled,
                            onCheckedChange = onLockscreenAlertChange,
                        )
                    }
                    if (lockscreenAlertEnabled && !fullScreenIntentAllowed) {
                        Text(
                            text = stringResource(R.string.lockscreen_perm_missing_hint),
                            color = glass.warning,
                            fontSize = 12.sp,
                        )
                        CraftGlassButton(
                            text = stringResource(R.string.lockscreen_btn_enable_perm),
                            accent = glass.warning,
                            borderColor = glass.warning.copy(alpha = 0.45f),
                            onClick = onOpenFullScreenIntentSettings,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    HorizontalDivider(color = glass.divider)
                    // Battery Overheat Cross-Device Protection
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.overheat_title),
                                color = glass.ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.overheat_desc),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        LiquidToggle(
                            checked = overheatAlertEnabled,
                            onCheckedChange = onOverheatAlertChange,
                        )
                    }
                    AnimatedVisibility(visible = overheatAlertEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.overheat_threshold_label),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                            )
                            LiquidSegmentedBar(
                                options = listOf(40, 42, 44, 46).map { it to "${it}°C" },
                                selected = overheatThresholdC.coerceIn(40, 46).let {
                                    when {
                                        it <= 40 -> 40
                                        it <= 42 -> 42
                                        it <= 44 -> 44
                                        else -> 46
                                    }
                                },
                                onSelect = onOverheatThresholdChange,
                            )
                        }
                    }
                    HorizontalDivider(color = glass.divider)
                    // Night Quiet Hours (Soft Alert)
                    val quietActiveNow = my.fgestudio.chargelink.monitor.QuietHoursPolicy.isQuietNow(
                        enabled = quietHoursEnabled,
                        startHour = quietStartHour,
                        endHour = quietEndHour,
                        nowMs = nowMs,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.quiet_hours_title),
                                    color = glass.ink,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (quietActiveNow) {
                                    LiquidGlassPill(
                                        label = stringResource(R.string.quiet_hours_active_pill),
                                        accent = glass.accent,
                                        container = glass.accentContainer,
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.quiet_hours_desc),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                        }
                        LiquidToggle(
                            checked = quietHoursEnabled,
                            onCheckedChange = onQuietHoursChange,
                        )
                    }
                    AnimatedVisibility(visible = quietHoursEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.quiet_hours_window_label),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                            )
                            val quietKey = "${quietStartHour}-${quietEndHour}"
                            LiquidSegmentedBar(
                                options = listOf(
                                    "22-7" to "22:00–07:00",
                                    "23-7" to "23:00–07:00",
                                    "0-8" to "00:00–08:00",
                                ),
                                selected = if (quietKey in listOf("22-7", "23-7", "0-8")) quietKey else "23-7",
                                onSelect = { picked ->
                                    when (picked) {
                                        "22-7" -> onQuietWindowChange(22, 7)
                                        "0-8" -> onQuietWindowChange(0, 8)
                                        else -> onQuietWindowChange(23, 7)
                                    }
                                },
                            )
                        }
                    }
                    CraftGlassButton(
                        text = stringResource(R.string.health_btn_local_test),
                        icon = Icons.Rounded.NotificationsActive,
                        accent = glass.accent,
                        borderColor = glass.accent.copy(alpha = 0.35f),
                        enabled = chargeNotificationsReady,
                        onClick = onLocalTestNotification,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Always-visible One-Tap System Settings Shortcuts (2x3 equal-height Bento grid)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.perm_shortcuts_title),
                            color = glass.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.perm_shortcuts_subtitle),
                            color = glass.inkSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BentoActionTile(
                            title = stringResource(R.string.perm_notif_app_title),
                            subtitle = stringResource(
                                if (chargeNotificationsReady) R.string.perm_status_enabled else R.string.perm_status_enable_now,
                            ),
                            icon = Icons.Rounded.NotificationsActive,
                            accent = if (chargeNotificationsReady) glass.accent else glass.danger,
                            onClick = onOpenAppNotificationSettings,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        BentoActionTile(
                            title = stringResource(R.string.perm_notif_channel_title),
                            subtitle = stringResource(R.string.perm_notif_channel_sub),
                            icon = Icons.Rounded.Tune,
                            accent = if (chargeNotificationsReady) glass.accent else glass.danger,
                            onClick = onOpenNotificationSettings,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BentoActionTile(
                            title = stringResource(R.string.perm_exact_alarm_title),
                            subtitle = stringResource(
                                if (exactAlarmAllowed) R.string.perm_status_enabled else R.string.perm_status_recommended,
                            ),
                            icon = Icons.Rounded.Alarm,
                            accent = if (exactAlarmAllowed) glass.accent else glass.warning,
                            onClick = onOpenExactAlarmSettings,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        BentoActionTile(
                            title = stringResource(R.string.perm_battery_title),
                            subtitle = stringResource(
                                if (batteryOptimizationDisabled) R.string.perm_status_enabled else R.string.perm_status_enable_now,
                            ),
                            icon = Icons.Rounded.BatteryChargingFull,
                            accent = if (batteryOptimizationDisabled) glass.accent else glass.warning,
                            onClick = onDisableBatteryOptimization,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BentoActionTile(
                            title = stringResource(R.string.perm_startup_title),
                            subtitle = stringResource(R.string.perm_startup_sub),
                            icon = Icons.Rounded.PowerSettingsNew,
                            accent = glass.accent,
                            onClick = onOpenStartupManager,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        BentoActionTile(
                            title = stringResource(R.string.perm_app_details_title),
                            subtitle = stringResource(R.string.perm_app_details_sub),
                            icon = Icons.Rounded.SettingsApplications,
                            accent = glass.ink,
                            onClick = onOpenAppDetailsSettings,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }

                if (paired && serverReady) {
                    var timelineExpanded by remember { mutableStateOf(false) }
                    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                    val hasSyncError = syncDiagnostics.lastUploadError != null || syncDiagnostics.lastPollError != null
                    val legacyWorker = syncDiagnostics.lastProtocolVersion in 1..3
                    val diagColor = when {
                        hasSyncError -> glass.danger
                        legacyWorker -> glass.warning
                        else -> glass.accent
                    }
                    DiagnosticPanel(
                        background = if (hasSyncError || legacyWorker) glass.warningSurface else glass.chipFill,
                        borderColor = diagColor.copy(alpha = 0.35f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = null,
                                tint = diagColor,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.diag_sync_title),
                                color = diagColor,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                            )
                        }
                        val uploadTime = if (syncDiagnostics.lastUploadAtMs > 0L) {
                            DateUtils.getRelativeTimeSpanString(
                                syncDiagnostics.lastUploadAtMs,
                                nowMs,
                                DateUtils.SECOND_IN_MILLIS,
                                DateUtils.FORMAT_ABBREV_RELATIVE,
                            ).toString()
                        } else null
                        val uploadLine = when {
                            syncDiagnostics.lastUploadError != null -> stringResource(
                                R.string.diag_upload_err,
                                syncDiagnostics.lastUploadError,
                            )
                            uploadTime != null && syncDiagnostics.lastUploadLevel != null -> stringResource(
                                R.string.diag_upload_ok,
                                uploadTime,
                                syncDiagnostics.lastUploadLevel,
                                if (syncDiagnostics.lastUploadCharging == true) {
                                    stringResource(R.string.device_state_charging)
                                } else {
                                    stringResource(R.string.device_state_idle)
                                },
                            )
                            else -> stringResource(R.string.diag_upload_none)
                        }
                        Text(
                            text = uploadLine,
                            color = if (syncDiagnostics.lastUploadError != null) glass.danger else glass.inkSecondary,
                            fontSize = 12.sp,
                        )

                        val pollTime = if (syncDiagnostics.lastPollAtMs > 0L) {
                            DateUtils.getRelativeTimeSpanString(
                                syncDiagnostics.lastPollAtMs,
                                nowMs,
                                DateUtils.SECOND_IN_MILLIS,
                                DateUtils.FORMAT_ABBREV_RELATIVE,
                            ).toString()
                        } else null
                        val pollLine = when {
                            syncDiagnostics.lastPollError != null -> stringResource(
                                R.string.diag_poll_err,
                                syncDiagnostics.lastPollError,
                            )
                            pollTime != null -> stringResource(
                                R.string.diag_poll_ok,
                                pollTime,
                                syncDiagnostics.lastProtocolVersion,
                                syncDiagnostics.lastActiveAlertCount,
                            )
                            else -> stringResource(R.string.diag_poll_none)
                        }
                        Text(
                            text = pollLine,
                            color = if (syncDiagnostics.lastPollError != null) glass.danger else glass.inkSecondary,
                            fontSize = 12.sp,
                        )

                        val bgTime = if (syncDiagnostics.lastBgSyncAtMs > 0L) {
                            DateUtils.getRelativeTimeSpanString(
                                syncDiagnostics.lastBgSyncAtMs,
                                nowMs,
                                DateUtils.SECOND_IN_MILLIS,
                                DateUtils.FORMAT_ABBREV_RELATIVE,
                            ).toString()
                        } else null
                        Text(
                            text = if (bgTime != null) {
                                stringResource(R.string.diag_bg_sync_ok, bgTime)
                            } else {
                                stringResource(R.string.diag_bg_sync_none)
                            },
                            color = if (bgTime != null) glass.accent else glass.inkSecondary,
                            fontSize = 12.sp,
                        )

                        val engineLabel = when (syncDiagnostics.wakeEngineMode) {
                            "ALARM_CLOCK" -> stringResource(R.string.diag_engine_alarm_clock)
                            "EXACT" -> stringResource(R.string.diag_engine_exact)
                            else -> stringResource(R.string.diag_engine_standard)
                        }
                        val lockLabel = stringResource(
                            if (syncDiagnostics.chargingKeepAliveActive) R.string.diag_lock_active else R.string.diag_lock_standby,
                        )
                        Text(
                            text = stringResource(R.string.diag_engine_line, engineLabel, lockLabel),
                            color = if (syncDiagnostics.wakeEngineMode == "ALARM_CLOCK" || syncDiagnostics.chargingKeepAliveActive) {
                                glass.accent
                            } else {
                                glass.inkSecondary
                            },
                            fontSize = 12.sp,
                        )

                        Text(
                            text = stringResource(
                                R.string.diag_lan_line,
                                stringResource(if (syncDiagnostics.lanRelayActive) R.string.diag_lan_on else R.string.diag_lan_off),
                                syncDiagnostics.lanPeerCount,
                            ),
                            color = if (syncDiagnostics.lanPeerCount > 0 || syncDiagnostics.lanRelayActive) {
                                glass.accent
                            } else {
                                glass.inkSecondary
                            },
                            fontSize = 12.sp,
                        )

                        if (syncDiagnostics.lastAlertOutcome != null && syncDiagnostics.lastAlertOutcomeAtMs > 0L) {
                            val outcomeTime = DateUtils.getRelativeTimeSpanString(
                                syncDiagnostics.lastAlertOutcomeAtMs,
                                nowMs,
                                DateUtils.SECOND_IN_MILLIS,
                                DateUtils.FORMAT_ABBREV_RELATIVE,
                            ).toString()
                            Text(
                                text = stringResource(
                                    R.string.diag_alert_outcome,
                                    syncDiagnostics.lastAlertOutcome,
                                    outcomeTime,
                                ),
                                color = if (syncDiagnostics.lastAlertOutcome == "SHOWN") glass.accent else glass.warning,
                                fontSize = 12.sp,
                            )
                        }

                        if (legacyWorker) {
                            Text(
                                text = stringResource(R.string.diag_worker_upgrade_needed, syncDiagnostics.lastProtocolVersion),
                                color = glass.warning,
                                fontSize = 12.sp,
                            )
                            CraftGlassButton(
                                text = stringResource(R.string.diag_btn_upgrade_worker),
                                icon = Icons.Rounded.CloudUpload,
                                accent = glass.warning,
                                borderColor = glass.warning.copy(alpha = 0.45f),
                                onClick = onOpenOneClickDeploy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        CraftGlassButton(
                            text = if (selfTestBusy) {
                                stringResource(R.string.diag_btn_self_testing)
                            } else {
                                stringResource(R.string.diag_btn_self_test)
                            },
                            icon = Icons.Rounded.NotificationsActive,
                            accent = glass.accent,
                            borderColor = glass.accent.copy(alpha = 0.45f),
                            enabled = !selfTestBusy && !syncBusy,
                            loading = selfTestBusy,
                            onClick = onRunSelfTest,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        AnimatedVisibility(visible = selfTestSteps.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(glass.chipFill.copy(alpha = 0.65f))
                                    .border(0.8.dp, glass.divider, RoundedCornerShape(12.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                selfTestSteps.forEach { step ->
                                    val stepColor = when (step.status) {
                                        SelfTestStepStatus.PASS -> glass.accent
                                        SelfTestStepStatus.WARN -> glass.warning
                                        SelfTestStepStatus.FAIL -> glass.danger
                                        SelfTestStepStatus.RUNNING -> glass.inkSecondary
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (step.status == SelfTestStepStatus.RUNNING) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                                color = glass.accent,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = when (step.status) {
                                                    SelfTestStepStatus.PASS -> Icons.Rounded.CheckCircle
                                                    SelfTestStepStatus.WARN -> Icons.Rounded.WarningAmber
                                                    else -> Icons.Rounded.ErrorOutline
                                                },
                                                contentDescription = null,
                                                tint = stepColor,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = step.title,
                                                color = glass.ink,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            if (step.detail.isNotBlank()) {
                                                Text(
                                                    text = step.detail,
                                                    color = stepColor,
                                                    fontSize = 11.sp,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        CraftGlassButton(
                            text = if (syncBusy) stringResource(R.string.connected_btn_refreshing) else stringResource(R.string.diag_btn_sync_now),
                            icon = Icons.Rounded.Sync,
                            accent = glass.accent,
                            borderColor = glass.accent.copy(alpha = 0.35f),
                            enabled = !syncBusy && !selfTestBusy,
                            loading = syncBusy,
                            onClick = onSyncCheckNow,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        HorizontalDivider(color = glass.divider)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .liquidPressable(onClick = { timelineExpanded = !timelineExpanded })
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = glass.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.diag_timeline_title),
                                color = glass.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            LiquidGlassPill(
                                label = "${diagnosticTimeline.size}",
                                accent = glass.accent,
                                container = glass.accentContainer,
                            )
                            Icon(
                                imageVector = if (timelineExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = glass.inkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        val visibleEvents = if (timelineExpanded) {
                            diagnosticTimeline.take(25)
                        } else {
                            diagnosticTimeline.take(2)
                        }
                        if (visibleEvents.isEmpty()) {
                            Text(
                                text = stringResource(R.string.diag_timeline_empty),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                visibleEvents.forEach { ev ->
                                    val dotColor = when (ev.level) {
                                        DiagnosticLevel.OK -> glass.accent
                                        DiagnosticLevel.WARN -> glass.warning
                                        DiagnosticLevel.ERROR -> glass.danger
                                        DiagnosticLevel.INFO -> glass.inkSecondary
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(dotColor),
                                        )
                                        Text(
                                            text = timeFormat.format(Date(ev.timestampMs)),
                                            color = glass.inkSecondary,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                        )
                                        Text(
                                            text = "[${ev.category}] ${ev.summary}",
                                            color = glass.ink,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = timelineExpanded) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CraftGlassButton(
                                    text = stringResource(R.string.diag_timeline_copy),
                                    icon = Icons.Rounded.ContentCopy,
                                    accent = glass.accent,
                                    borderColor = glass.accent.copy(alpha = 0.35f),
                                    onClick = onCopyDiagnostics,
                                    modifier = Modifier.weight(1f),
                                )
                                CraftGlassButton(
                                    text = stringResource(R.string.diag_timeline_clear),
                                    icon = Icons.Rounded.DeleteOutline,
                                    accent = glass.inkSecondary,
                                    borderColor = glass.divider,
                                    onClick = onClearTimeline,
                                    modifier = Modifier.weight(0.6f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Security & Privacy Card
        StaggeredCraftItem(index = 4, animate = animateEntrance) {
            LiquidGlassCard {
                GlassSectionHeader(
                    title = stringResource(R.string.settings_security_title),
                    subtitle = stringResource(R.string.settings_security_subtitle),
                )
                SecurityStatusRow(
                    icon = Icons.Rounded.VerifiedUser,
                    label = if (keystoreActive) {
                        stringResource(R.string.security_keystore_active)
                    } else {
                        stringResource(R.string.security_keystore_fallback)
                    },
                    accent = glass.accent,
                    ink = glass.ink,
                )
                SecurityStatusRow(
                    icon = Icons.Rounded.Shield,
                    label = stringResource(R.string.security_https_guard),
                    accent = glass.accent,
                    ink = glass.ink,
                )
                SecurityStatusRow(
                    icon = Icons.Rounded.Lock,
                    label = stringResource(R.string.security_pair_lock),
                    accent = glass.accent,
                    ink = glass.ink,
                )
                HorizontalDivider(color = glass.divider)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.security_screen_shield_title),
                            color = glass.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.security_screen_shield_desc),
                            color = glass.inkSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    LiquidToggle(
                        checked = screenShieldEnabled,
                        onCheckedChange = onScreenShieldChange,
                    )
                }
            }
        }

        // 6. About Card (stacked version + MIT badge so narrow screens never crush the badge)
        StaggeredCraftItem(index = 5, animate = animateEntrance) {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(
                            id = if (glass.isDark) R.drawable.ic_fgestudio_logo_dark else R.drawable.ic_fgestudio_logo_light,
                        ),
                        contentDescription = "FGESTUDIO",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.height(18.dp),
                    )
                    LiquidGlassPill(
                        label = "v${BuildConfig.VERSION_NAME}",
                        accent = glass.accent,
                        container = glass.accentContainer,
                    )
                }
                Text(
                    text = "FANTASY GENESIS ENTERTAINMENT STUDIO",
                    color = glass.inkSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.1.sp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                        color = glass.accent,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LiquidGlassPill(
                        label = stringResource(R.string.about_license_badge),
                        accent = glass.inkSecondary,
                        container = glass.chipFill,
                    )
                }
                Text(
                    text = stringResource(R.string.about_desc_1),
                    color = glass.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Text(
                    text = stringResource(R.string.about_desc_2),
                    color = glass.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                CraftGlassButton(
                    text = stringResource(R.string.about_btn_licenses),
                    icon = Icons.Rounded.Gavel,
                    accent = glass.accent,
                    onClick = onOpenLicenses,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SecurityStatusRow(
    icon: ImageVector,
    label: String,
    accent: Color,
    ink: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            color = ink,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

@Composable
private fun DiagnosticPanel(
    background: Color,
    borderColor: Color,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(0.8.dp, borderColor, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        content()
    }
}
