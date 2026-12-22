package my.fgestudio.chargelink.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CloudOff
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import my.fgestudio.chargelink.ui.components.PeerDeviceItem
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

@Composable
fun HomeScreen(
    battery: BatterySnapshot,
    threshold: Int,
    reminderIntervalMinutes: Int,
    monitoring: Boolean,
    monitorHealthy: Boolean,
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
    onOpenDevicesTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
) {
    val glass = LocalGlassPalette.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        EnergyRingHero(
            battery = battery,
            threshold = threshold,
            reminderIntervalMinutes = reminderIntervalMinutes,
            monitoring = monitoring,
        )

        if (!serverConfigured) {
            LiquidGlassCard(strong = true) {
                GlassSectionHeader(
                    title = stringResource(R.string.setup_banner_title),
                    subtitle = stringResource(R.string.setup_banner_subtitle),
                    trailing = {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = glass.warning,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                )
                Button(
                    onClick = onOpenServerSetup,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(vertical = 13.dp),
                ) {
                    Text(
                        text = stringResource(R.string.setup_banner_action),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }

        LiquidGlassCard {
            GlassSectionHeader(
                title = stringResource(R.string.home_threshold_title),
                subtitle = stringResource(R.string.home_threshold_subtitle),
                trailing = {
                    Switch(
                        checked = monitoring,
                        onCheckedChange = onToggleMonitoring,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = glass.accent,
                        ),
                    )
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$threshold%",
                        color = glass.ink,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-1).sp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (monitoring) {
                            stringResource(R.string.home_monitor_on)
                        } else {
                            stringResource(R.string.home_monitor_off)
                        },
                        color = if (monitoring) glass.accent else glass.inkSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }

                LiquidGlassPill(
                    label = stringResource(R.string.interval_pill, reminderIntervalMinutes),
                    icon = Icons.Rounded.Schedule,
                    accent = glass.inkSecondary,
                    container = if (glass.isDark) Color(0x1FFFFFFF) else Color(0x140D1F19),
                )
            }

            // Compact Liquid Glass preset pills (never clip "100%" even on 360dp narrow screens)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                listOf(80, 85, 90, 95, 100).forEach { preset ->
                    val selected = threshold == preset
                    val shape = RoundedCornerShape(13.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(
                                if (selected) glass.accentContainer
                                else if (glass.isDark) Color(0x18FFFFFF) else Color(0x88FFFFFF),
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) glass.accent.copy(alpha = 0.55f) else glass.divider,
                                shape = shape,
                            )
                            .clickable {
                                onThresholdPreview(preset)
                                onThresholdCommit(preset)
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$preset%",
                            color = if (selected) glass.accent else glass.inkSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            Column {
                Slider(
                    value = threshold.toFloat(),
                    onValueChange = { onThresholdPreview(it.toInt()) },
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
                    Text("50%", color = glass.inkSecondary, fontSize = 11.5.sp)
                    Text("75%", color = glass.inkSecondary, fontSize = 11.5.sp)
                    Text("100%", color = glass.inkSecondary, fontSize = 11.5.sp)
                }
            }

            // Stacked repeat interval selector for crisp readability on narrow screens
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = glass.inkSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.home_repeat_label),
                        color = glass.inkSecondary,
                        fontSize = 12.5.sp,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(1, 2, 3, 5).forEach { minutes ->
                        val active = reminderIntervalMinutes == minutes
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(if (active) glass.accentContainer else Color.Transparent)
                                .border(
                                    width = 1.dp,
                                    color = if (active) glass.accent.copy(alpha = 0.55f) else glass.divider,
                                    shape = shape,
                                )
                                .clickable { onReminderIntervalChange(minutes) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.interval_short, minutes),
                                color = if (active) glass.accent else glass.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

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
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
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
                if (paired && monitoring && !monitorHealthy || !firebaseConfigured) {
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
