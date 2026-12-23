package my.fgestudio.chargelink.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.RemoteDevice
import my.fgestudio.chargelink.ui.components.EnergyRingHero
import my.fgestudio.chargelink.ui.components.GlassSectionHeader
import my.fgestudio.chargelink.ui.components.LiquidGlassCard
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.LiquidSegmentedBar
import my.fgestudio.chargelink.ui.components.PeerDeviceItem
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

@Composable
fun HomeScreen(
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
    onToggleMonitoring: (Boolean) -> Unit,
    onThresholdPreview: (Int) -> Unit,
    onThresholdCommit: (Int) -> Unit,
    onReminderIntervalChange: (Int) -> Unit,
    onOpenServerSetup: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenDevicesTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val haptics = LocalHapticFeedback.current
    var lastHapticBucket by remember { mutableIntStateOf(threshold / 5) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        EnergyRingHero(
            battery = battery,
            threshold = threshold,
            reminderIntervalMinutes = reminderIntervalMinutes,
            monitoring = monitoring,
            onTapRing = { onToggleMonitoring(!monitoring) },
        )

        // Clean interactive 3-step Quick-Start strip shown until setup is finished
        if (!serverConfigured || !paired || !chargeNotificationsReady) {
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

        // Tactile Target Threshold & Repeat Interval Card
        LiquidGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    AnimatedContent(
                        targetState = threshold,
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (fadeIn(tween(140)) + slideInVertically { dir * it / 3 })
                                .togetherWith(fadeOut(tween(110)) + slideOutVertically { -dir * it / 3 })
                        },
                        label = "threshold_roll",
                    ) { value ->
                        Text(
                            text = "$value%",
                            color = glass.ink,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-1.2).sp,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.padding(bottom = 5.dp)) {
                        Text(
                            text = stringResource(R.string.home_threshold_title),
                            color = glass.inkSecondary,
                            fontSize = 11.5.sp,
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
                        )
                    }
                }
                Switch(
                    checked = monitoring,
                    onCheckedChange = { next ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleMonitoring(next)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = glass.accent,
                    ),
                )
            }

            // Sliding Liquid Glass preset bar
            val presets = listOf(80, 85, 90, 95, 100)
            if (threshold in presets) {
                LiquidSegmentedBar(
                    options = presets.map { it to "$it%" },
                    selected = threshold,
                    onSelect = { preset ->
                        lastHapticBucket = preset / 5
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
                                        lastHapticBucket = preset / 5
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
                            )
                        }
                    }
                }
            }

            Column {
                Slider(
                    value = threshold.toFloat(),
                    onValueChange = { raw ->
                        val next = raw.toInt()
                        val bucket = next / 5
                        if (bucket != lastHapticBucket) {
                            lastHapticBucket = bucket
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onThresholdPreview(next)
                    },
                    onValueChangeFinished = { onThresholdCommit(threshold) },
                    valueRange = 50f..100f,
                    steps = 49,
                    colors = SliderDefaults.colors(
                        thumbColor = glass.accent,
                        activeTrackColor = glass.accent,
                        inactiveTrackColor = glass.divider,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("50%", color = glass.inkSecondary, fontSize = 11.sp)
                    Text("75%", color = glass.inkSecondary, fontSize = 11.sp)
                    Text("100%", color = glass.inkSecondary, fontSize = 11.sp)
                }
            }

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

        // Paired Devices Overview Card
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
                        )
                    }
                } else null,
            )

            if (paired && remoteDevices.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    remoteDevices.forEach { device ->
                        PeerDeviceItem(device = device, nowMs = nowMs)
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenDevicesTab,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, glass.divider),
                ) {
                    Text(
                        text = if (paired) {
                            stringResource(R.string.home_btn_manage_devices)
                        } else {
                            stringResource(R.string.home_btn_pair_now)
                        },
                        color = glass.ink,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if ((paired && monitoring && !monitorHealthy) || !firebaseConfigured) {
                    Button(
                        onClick = onOpenSettingsTab,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = glass.warningSurface,
                            contentColor = glass.warning,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.home_btn_diagnose),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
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
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}
