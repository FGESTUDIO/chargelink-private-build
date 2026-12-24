package my.fgestudio.chargelink.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import my.fgestudio.chargelink.ui.components.GlassSectionHeader
import my.fgestudio.chargelink.ui.components.LiquidGlassCard
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.LiquidSegmentedBar
import my.fgestudio.chargelink.ui.components.LiquidToggle
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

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
    chargeNotificationsReady: Boolean,
    silentMode: Boolean,
    restrictiveOem: Boolean,
    onOpenServerSetup: () -> Unit,
    onOpenOneClickDeploy: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenLicenses: () -> Unit,
    onScanQr: () -> Unit,
    onShareQr: () -> Unit,
    onDeviceNameChange: (String) -> Unit,
    onSaveDeviceName: () -> Unit,
    onDeviceIconChange: (String) -> Unit,
    onThemeModeChange: (String) -> Unit,
    onScreenShieldChange: (Boolean) -> Unit,
    onRestartMonitor: () -> Unit,
    onDisableBatteryOptimization: () -> Unit,
    onOpenStartupManager: () -> Unit,
    onLocalTestNotification: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenSoundSettings: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val serverReady = AppPreferences.isValidBackendUrl(backendUrl)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1. Self-Hosted Server Configuration Card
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
                verticalArrangement = Arrangement.spacedBy(4.dp),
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
            }

            Button(
                onClick = onOpenOneClickDeploy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 11.dp),
            ) {
                Text(
                    text = stringResource(if (serverReady) R.string.deploy_btn_upgrade else R.string.deploy_btn_entry),
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenServerSetup,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.settings_server_btn_edit),
                        color = glass.accent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onOpenGuide,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, glass.divider),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = null,
                        tint = glass.ink,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.quickstart_guide_link),
                        color = glass.ink,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }

            OutlinedButton(
                onClick = if (serverReady) onShareQr else onScanQr,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, glass.divider),
            ) {
                Icon(
                    imageVector = if (serverReady) Icons.Rounded.QrCode2 else Icons.Rounded.QrCodeScanner,
                    contentDescription = null,
                    tint = glass.accent,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = stringResource(if (serverReady) R.string.qr_btn_share_server else R.string.qr_btn_scan),
                    color = glass.ink,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // 2. Device Identity Card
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
            )

            LiquidSegmentedBar(
                options = listOf(
                    "phone" to stringResource(R.string.icon_phone),
                    "tablet" to stringResource(R.string.icon_tablet),
                ),
                selected = if (deviceIcon == "tablet") "tablet" else "phone",
                onSelect = onDeviceIconChange,
            )

            Button(
                onClick = onSaveDeviceName,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                Text(stringResource(R.string.settings_device_save), fontWeight = FontWeight.SemiBold)
            }
        }

        // 3. Appearance (Theme) Card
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

        // 4. Background Reliability & Notification Diagnostics Card
        LiquidGlassCard {
            GlassSectionHeader(
                title = stringResource(R.string.settings_health_title),
                subtitle = stringResource(R.string.settings_health_subtitle),
            )

            // Foreground monitor panel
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
                    OutlinedButton(
                        onClick = onRestartMonitor,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.health_btn_restart))
                    }
                }
                if (monitoring && !batteryOptimizationDisabled) {
                    Text(
                        text = stringResource(R.string.health_battery_opt_hint),
                        color = glass.inkSecondary,
                        fontSize = 12.sp,
                    )
                    OutlinedButton(
                        onClick = onDisableBatteryOptimization,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.health_btn_battery_opt))
                    }
                }
                if (monitoring && restrictiveOem) {
                    Text(
                        text = stringResource(R.string.health_oem_hint),
                        color = glass.inkSecondary,
                        fontSize = 12.sp,
                    )
                    OutlinedButton(
                        onClick = onOpenStartupManager,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.health_btn_startup_mgr))
                    }
                }
            }

            // Notification health panel
            val notifNeedsAttention = !chargeNotificationsReady || silentMode
            val notifColor = when {
                !chargeNotificationsReady -> glass.danger
                silentMode -> glass.warning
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
                            silentMode -> Icons.AutoMirrored.Rounded.VolumeOff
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
                    OutlinedButton(
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.health_btn_notif_settings))
                    }
                }
                if (silentMode) {
                    Text(
                        text = stringResource(R.string.health_silent_hint),
                        color = glass.warning,
                        fontSize = 12.sp,
                    )
                    OutlinedButton(
                        onClick = onOpenSoundSettings,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.health_btn_sound_settings))
                    }
                }
                OutlinedButton(
                    onClick = onLocalTestNotification,
                    enabled = chargeNotificationsReady,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.health_btn_local_test))
                }
            }
        }

        // 5. Security & Privacy Card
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

        // 6. About Card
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                    color = glass.accent,
                    fontSize = 12.5.sp,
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
            OutlinedButton(
                onClick = onOpenLicenses,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, glass.divider),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Gavel,
                    contentDescription = null,
                    tint = glass.accent,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.about_btn_licenses),
                    color = glass.ink,
                    fontWeight = FontWeight.SemiBold,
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
