package my.fgestudio.chargelink.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.ChargeCurvePoint
import my.fgestudio.chargelink.data.ChargeHistoryEntry
import my.fgestudio.chargelink.data.ChargeHistoryStats
import my.fgestudio.chargelink.data.RemoteDevice
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftShimmerButton
import my.fgestudio.chargelink.ui.components.DeviceLinkBeamCard
import my.fgestudio.chargelink.ui.components.EnergyRingHero
import my.fgestudio.chargelink.ui.components.GlassSectionHeader
import my.fgestudio.chargelink.ui.components.LiquidGlassCard
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.LiquidSegmentedBar
import my.fgestudio.chargelink.ui.components.LiquidThresholdSlider
import my.fgestudio.chargelink.ui.components.LiquidToggle
import my.fgestudio.chargelink.ui.components.LiveChargingCurveSparkline
import my.fgestudio.chargelink.ui.components.NumberTickerText
import my.fgestudio.chargelink.ui.components.PeerDeviceItem
import my.fgestudio.chargelink.ui.components.StaggeredCraftItem
import my.fgestudio.chargelink.ui.components.deviceIconVector
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.format.TelemetryFormatters
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    localDeviceName: String,
    battery: BatterySnapshot,
    threshold: Int,
    reminderIntervalMinutes: Int,
    monitoring: Boolean,
    monitorHealthy: Boolean,
    chargeNotificationsReady: Boolean,
    serverConfigured: Boolean,
    firebaseConfigured: Boolean,
    paired: Boolean,
    remoteDevices: List<RemoteDevice>,
    nowMs: Long,
    localEtaMinutes: Int? = null,
    overheatThresholdC: Int = 42,
    chargeCurvePoints: List<ChargeCurvePoint> = emptyList(),
    chargeHistory: List<ChargeHistoryEntry> = emptyList(),
    chargeHistoryStats: ChargeHistoryStats = ChargeHistoryStats(),
    legacyWorkerVersion: Int? = null,
    activeSyncError: String? = null,
    missingExactAlarm: Boolean = false,
    missingBatteryOptOff: Boolean = false,
    alarmVolumeZero: Boolean = false,
    dndSilencingAlarms: Boolean = false,
    animateEntrance: Boolean = true,
    onToggleMonitoring: (Boolean) -> Unit,
    onThresholdPreview: (Int) -> Unit,
    onThresholdCommit: (Int) -> Unit,
    onReminderIntervalChange: (Int) -> Unit,
    onClearHistory: () -> Unit = {},
    onOpenServerSetup: () -> Unit,
    onOpenOneClickDeploy: () -> Unit = {},
    onOpenGuide: () -> Unit,
    onOpenDevicesTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val reached = battery.charging && battery.level >= threshold
    val localHot = battery.charging && (battery.temperatureC ?: 0f) >= overheatThresholdC

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StaggeredCraftItem(index = 0, animate = animateEntrance) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EnergyRingHero(
                    battery = battery,
                    threshold = threshold,
                    reminderIntervalMinutes = reminderIntervalMinutes,
                    monitoring = monitoring,
                    onTapRing = { onToggleMonitoring(!monitoring) },
                )
                val showEtaPill = battery.charging && !reached && localEtaMinutes != null && localEtaMinutes > 0
                val showPowerPill = battery.charging && battery.powerWatts != null && battery.powerWatts >= 1.0f
                if (showPowerPill || showEtaPill || localHot) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (showPowerPill) {
                            val watts = battery.powerWatts!!
                            val wattsStr = TelemetryFormatters.formatWatts(watts)
                            val label = if (watts >= 18.0f) {
                                stringResource(R.string.home_power_fast_pill, wattsStr)
                            } else {
                                wattsStr
                            }
                            LiquidGlassPill(
                                label = label,
                                icon = Icons.Rounded.Bolt,
                                accent = glass.accent,
                                container = glass.accentContainer,
                            )
                        }
                        if (showEtaPill) {
                            LiquidGlassPill(
                                label = stringResource(R.string.home_eta_pill, localEtaMinutes!!, threshold),
                                icon = Icons.Rounded.Schedule,
                                accent = glass.accent,
                                container = glass.accentContainer,
                            )
                        }
                        if (localHot && battery.temperatureC != null) {
                            LiquidGlassPill(
                                label = stringResource(
                                    R.string.home_overheat_pill,
                                    TelemetryFormatters.formatTemperature(battery.temperatureC),
                                ),
                                icon = Icons.Rounded.LocalFireDepartment,
                                accent = glass.danger,
                                container = glass.dangerSurface,
                            )
                        }
                    }
                }
            }
        }

        // Magic UI AnimatedBeam visualizer bridging This Device -> Paired Peer(s)
        StaggeredCraftItem(index = 1, animate = animateEntrance) {
            val primaryPeer = remoteDevices.firstOrNull()
            val peerSummary = when {
                !paired -> stringResource(R.string.status_unpaired)
                primaryPeer != null && remoteDevices.size == 1 -> primaryPeer.name
                remoteDevices.isNotEmpty() -> "${primaryPeer!!.name} +${remoteDevices.size - 1}"
                else -> stringResource(R.string.home_peers_title)
            }
            DeviceLinkBeamCard(
                localName = localDeviceName,
                localLevel = battery.level,
                localCharging = battery.charging,
                localReached = reached,
                paired = paired,
                peerCount = remoteDevices.size,
                peerSummary = peerSummary,
                peerIcon = primaryPeer?.let { deviceIconVector(it.icon) } ?: Icons.Rounded.Devices,
                onClick = onOpenDevicesTab,
            )
        }

        // Actionable Delivery Health Banner: never show false green confidence if Worker is legacy v3,
        // sync failed (e.g. KV quota / network), or exact alarm / battery-opt / alarm audio is blocked.
        val missingReadinessLabels = buildList {
            if (missingExactAlarm) add(stringResource(R.string.home_alert_issue_exact))
            if (missingBatteryOptOff) add(stringResource(R.string.home_alert_issue_battery))
            if (alarmVolumeZero) add(stringResource(R.string.home_alert_issue_alarm_vol))
            if (dndSilencingAlarms) add(stringResource(R.string.home_alert_issue_dnd))
        }
        val showDeliveryWarning = paired && monitoring && (
            legacyWorkerVersion != null ||
                !activeSyncError.isNullOrBlank() ||
                missingReadinessLabels.isNotEmpty()
            )
        if (showDeliveryWarning) {
            val showingSyncError = legacyWorkerVersion == null && !activeSyncError.isNullOrBlank()
            val warningAccent = if (showingSyncError) glass.danger else glass.warning
            val warningSurface = if (showingSyncError) glass.dangerSurface else glass.warningSurface
            StaggeredCraftItem(index = 2, animate = animateEntrance) {
                LiquidGlassCard(strong = true, contentPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Build,
                            contentDescription = null,
                            tint = warningAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.home_alert_health_title),
                            color = warningAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    when {
                        legacyWorkerVersion != null -> {
                            Text(
                                text = stringResource(R.string.home_alert_legacy_worker, legacyWorkerVersion),
                                color = glass.inkSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                            CraftGlassButton(
                                text = stringResource(R.string.diag_btn_upgrade_worker),
                                accent = warningAccent,
                                tintSurface = warningSurface,
                                borderColor = warningAccent.copy(alpha = 0.45f),
                                onClick = onOpenOneClickDeploy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        !activeSyncError.isNullOrBlank() -> {
                            Text(
                                text = stringResource(R.string.home_alert_sync_error, activeSyncError),
                                color = glass.inkSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                            CraftGlassButton(
                                text = stringResource(R.string.home_btn_diagnose),
                                accent = warningAccent,
                                tintSurface = warningSurface,
                                borderColor = warningAccent.copy(alpha = 0.45f),
                                onClick = onOpenSettingsTab,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        else -> {
                            Text(
                                text = stringResource(
                                    R.string.home_alert_perms_needed,
                                    missingReadinessLabels.joinToString(" · "),
                                ),
                                color = glass.inkSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                            CraftGlassButton(
                                text = stringResource(R.string.home_alert_btn_fix),
                                accent = warningAccent,
                                tintSurface = warningSurface,
                                borderColor = warningAccent.copy(alpha = 0.45f),
                                onClick = onOpenSettingsTab,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        // Clean interactive 3-step Quick-Start strip shown until setup is finished
        if (!serverConfigured || !paired || !chargeNotificationsReady) {
            StaggeredCraftItem(index = 2, animate = animateEntrance) {
                LiquidGlassCard(strong = true, contentPadding = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.quickstart_title),
                            color = glass.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.quickstart_guide_link),
                            color = glass.accent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(glass.accentContainer)
                                .liquidPressable(onClick = onOpenGuide)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QuickStepPill(
                            step = 1,
                            label = stringResource(R.string.quickstart_step_server),
                            done = serverConfigured,
                            active = !serverConfigured,
                            onClick = onOpenServerSetup,
                            modifier = Modifier.weight(1f),
                        )
                        QuickStepPill(
                            step = 2,
                            label = stringResource(R.string.quickstart_step_pair),
                            done = paired,
                            active = serverConfigured && !paired,
                            onClick = onOpenDevicesTab,
                            modifier = Modifier.weight(1f),
                        )
                        QuickStepPill(
                            step = 3,
                            label = stringResource(R.string.quickstart_step_notif),
                            done = chargeNotificationsReady,
                            active = serverConfigured && paired && !chargeNotificationsReady,
                            onClick = onOpenSettingsTab,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Tactile Target Threshold & Repeat Interval Card
        StaggeredCraftItem(index = 3, animate = animateEntrance) {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        NumberTickerText(
                            value = threshold,
                            suffix = "%",
                            color = glass.ink,
                            fontSize = 36.sp,
                            letterSpacing = (-1.2).sp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.padding(bottom = 5.dp)) {
                            Text(
                                text = stringResource(R.string.home_threshold_title),
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (monitoring) {
                                    stringResource(R.string.home_monitor_on)
                                } else {
                                    stringResource(R.string.home_monitor_off)
                                },
                                color = if (monitoring) glass.accent else glass.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    LiquidToggle(
                        checked = monitoring,
                        onCheckedChange = onToggleMonitoring,
                    )
                }

                // Sliding Liquid Glass preset bar
                val presets = listOf(80, 85, 90, 95, 100)
                if (threshold in presets) {
                    LiquidSegmentedBar(
                        options = presets.map { it to "$it%" },
                        selected = threshold,
                        onSelect = { preset ->
                            onThresholdPreview(preset)
                            onThresholdCommit(preset)
                        },
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        presets.forEach { preset ->
                            val shape = RoundedCornerShape(13.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(shape)
                                    .background(glass.chipFill)
                                    .border(0.8.dp, glass.divider, shape)
                                    .liquidPressable(
                                        onClick = {
                                            onThresholdPreview(preset)
                                            onThresholdCommit(preset)
                                        },
                                    )
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$preset%",
                                    color = glass.inkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }
                }

                LiquidThresholdSlider(
                    value = threshold,
                    onValuePreview = onThresholdPreview,
                    onValueCommit = onThresholdCommit,
                )

                // Sliding Liquid Glass repeat-interval bar
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = glass.inkSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.home_repeat_label),
                                color = glass.inkSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        LiquidGlassPill(
                            label = stringResource(R.string.interval_pill, reminderIntervalMinutes),
                            icon = Icons.Rounded.Schedule,
                            accent = glass.inkSecondary,
                            container = glass.chipFill,
                        )
                    }
                    val intervalOptions = listOf(1, 2, 3, 5).map { m ->
                        m to stringResource(R.string.interval_short, m)
                    }
                    LiquidSegmentedBar(
                        options = intervalOptions,
                        selected = reminderIntervalMinutes,
                        onSelect = onReminderIntervalChange,
                    )
                }
            }
        }

        // Paired Devices Overview Card
        StaggeredCraftItem(index = 4, animate = animateEntrance) {
            LiquidGlassCard {
                val subtitle = when {
                    !serverConfigured -> stringResource(R.string.home_peers_need_server)
                    !paired -> stringResource(R.string.home_peers_unpaired)
                    !monitoring -> stringResource(R.string.home_peers_paused)
                    monitorHealthy -> stringResource(R.string.home_peers_healthy)
                    else -> stringResource(R.string.home_peers_check_settings)
                }
                GlassSectionHeader(
                    title = stringResource(R.string.home_peers_title),
                    subtitle = subtitle,
                    trailing = if (paired && monitoring) {
                        {
                            LiquidGlassPill(
                                label = if (monitorHealthy) {
                                    stringResource(R.string.pill_live)
                                } else {
                                    stringResource(R.string.pill_check)
                                },
                                accent = if (monitorHealthy) glass.accent else glass.warning,
                                container = if (monitorHealthy) glass.accentContainer else glass.warningSurface,
                                showDot = true,
                                pulseDot = monitorHealthy,
                            )
                        }
                    } else null,
                )

                if (paired && remoteDevices.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        remoteDevices.forEach { device ->
                            PeerDeviceItem(
                                device = device,
                                nowMs = nowMs,
                                overheatThresholdC = overheatThresholdC,
                            )
                        }
                    }
                } else {
                    Text(
                        text = if (paired) {
                            stringResource(R.string.home_peers_waiting)
                        } else {
                            stringResource(R.string.home_peers_intro)
                        },
                        color = glass.inkSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }

                val showDiagnose = (paired && monitoring && !monitorHealthy) || !firebaseConfigured
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (paired) {
                        CraftGlassButton(
                            text = stringResource(R.string.home_btn_manage_devices),
                            icon = Icons.Rounded.Devices,
                            onClick = onOpenDevicesTab,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        CraftShimmerButton(
                            text = stringResource(R.string.home_btn_pair_now),
                            icon = Icons.Rounded.Devices,
                            onClick = onOpenDevicesTab,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (showDiagnose) {
                        CraftGlassButton(
                            text = stringResource(R.string.home_btn_diagnose),
                            icon = Icons.Rounded.Build,
                            accent = glass.warning,
                            tintSurface = glass.warningSurface,
                            borderColor = glass.warning.copy(alpha = 0.40f),
                            onClick = onOpenSettingsTab,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Local Charging Protection Insights & History Card
        StaggeredCraftItem(index = 5, animate = animateEntrance) {
            var historyExpanded by remember { mutableStateOf(false) }
            val dateFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
            LiquidGlassCard {
                GlassSectionHeader(
                    title = stringResource(R.string.history_card_title),
                    subtitle = if (chargeHistoryStats.totalSessions == 0) {
                        stringResource(R.string.history_card_subtitle_empty)
                    } else {
                        stringResource(R.string.history_card_subtitle, chargeHistoryStats.totalSessions)
                    },
                    trailing = {
                        LiquidGlassPill(
                            label = "${chargeHistoryStats.safeStopStreak}",
                            icon = Icons.Rounded.History,
                            accent = if (chargeHistoryStats.safeStopStreak > 0) glass.accent else glass.inkSecondary,
                            container = if (chargeHistoryStats.safeStopStreak > 0) glass.accentContainer else glass.chipFill,
                        )
                    },
                )

                if (battery.charging && chargeCurvePoints.size >= 2) {
                    LiveChargingCurveSparkline(
                        points = chargeCurvePoints,
                        threshold = threshold,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InsightMetricTile(
                        label = stringResource(R.string.history_stat_streak),
                        value = "${chargeHistoryStats.safeStopStreak}",
                        accent = if (chargeHistoryStats.safeStopStreak > 0) glass.accent else glass.ink,
                        modifier = Modifier.weight(1f),
                    )
                    InsightMetricTile(
                        label = stringResource(R.string.history_stat_avg),
                        value = if (chargeHistoryStats.totalSessions > 0) {
                            stringResource(R.string.history_stat_unit_min, chargeHistoryStats.avgDurationMinutes)
                        } else {
                            "—"
                        },
                        accent = glass.ink,
                        modifier = Modifier.weight(1f),
                    )
                    val peakTemp = chargeHistoryStats.highestPeakTempC
                    InsightMetricTile(
                        label = stringResource(R.string.history_stat_peak_temp),
                        value = if (peakTemp != null) TelemetryFormatters.formatTemperature(peakTemp) else "—",
                        accent = if (peakTemp != null && peakTemp >= overheatThresholdC) glass.danger else glass.ink,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (chargeHistory.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(glass.chipFill)
                            .liquidPressable(onClick = { historyExpanded = !historyExpanded })
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (historyExpanded) {
                                stringResource(R.string.history_recent_collapse)
                            } else {
                                stringResource(R.string.history_recent_expand, chargeHistory.size)
                            },
                            color = glass.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            imageVector = if (historyExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = glass.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    AnimatedVisibility(visible = historyExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            chargeHistory.take(5).forEach { entry ->
                                val badgeColor = if (entry.unpluggedSafely) glass.accent else glass.warning
                                val badgeBg = if (entry.unpluggedSafely) glass.accentContainer else glass.warningSurface
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (glass.isDark) Color(0x14FFFFFF) else Color(0x80FFFFFF))
                                        .border(0.7.dp, glass.divider, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "${entry.startLevel}% → ${entry.endLevel}% (${stringResource(R.string.history_stat_unit_min, entry.durationMinutes)})",
                                            color = glass.ink,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        val meta = buildString {
                                            append(dateFmt.format(Date(entry.endedAtMs)))
                                            entry.peakPowerWatts?.takeIf { it >= 1.0f }?.let { w ->
                                                append(" · ")
                                                append(TelemetryFormatters.formatWatts(w))
                                            }
                                            entry.peakTempC?.let { t ->
                                                append(" · ")
                                                append(TelemetryFormatters.formatTemperature(t))
                                            }
                                        }
                                        Text(
                                            text = meta,
                                            color = glass.inkSecondary,
                                            fontSize = 11.sp,
                                        )
                                    }
                                    Text(
                                        text = stringResource(
                                            if (entry.unpluggedSafely) R.string.history_badge_safe else R.string.history_badge_over,
                                        ),
                                        color = badgeColor,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(badgeBg)
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            HorizontalDivider(color = glass.divider)
                            CraftGlassButton(
                                text = stringResource(R.string.history_btn_clear),
                                icon = Icons.Rounded.DeleteOutline,
                                accent = glass.inkSecondary,
                                onClick = {
                                    historyExpanded = false
                                    onClearHistory()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun InsightMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(glass.chipFill)
            .border(0.75.dp, glass.divider, shape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
        Text(
            text = label,
            color = glass.inkSecondary,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickStepPill(
    step: Int,
    label: String,
    done: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(15.dp)
    val bg = when {
        done -> glass.accentContainer
        active -> glass.dockLensTop
        else -> glass.chipFill
    }
    val border = when {
        done -> glass.accent.copy(alpha = 0.45f)
        active -> glass.accent.copy(alpha = 0.55f)
        else -> glass.divider
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(0.9.dp, border, shape)
            .liquidPressable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(
                    color = when {
                        done -> glass.accent
                        active -> glass.accentContainer
                        else -> glass.divider
                    },
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = if (glass.isDark) Color(0xFF041C13) else Color.White,
                    modifier = Modifier.size(14.dp),
                )
            } else {
                Text(
                    text = "$step",
                    color = if (active) glass.accent else glass.inkSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            text = label,
            color = if (done || active) glass.ink else glass.inkSecondary,
            fontSize = 11.5.sp,
            lineHeight = 14.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
