package my.fgestudio.chargelink.ui.components

import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.RemoteDevice
import my.fgestudio.chargelink.ui.format.TelemetryFormatters
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

fun deviceIconVector(iconKey: String): ImageVector = when (iconKey) {
    "tablet", "ipad" -> Icons.Rounded.TabletAndroid
    "fold", "iphone" -> Icons.Rounded.Smartphone
    "other" -> Icons.Rounded.DevicesOther
    else -> Icons.Rounded.PhoneAndroid
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeerDeviceItem(
    device: RemoteDevice,
    nowMs: Long,
    modifier: Modifier = Modifier,
    overheatThresholdC: Int = 42,
    onRemove: (() -> Unit)? = null,
) {
    val glass = LocalGlassPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val reached = device.charging && device.batteryLevel >= device.threshold
    val relative = when {
        device.lastSeen <= 0L -> stringResource(R.string.device_never_synced)
        nowMs - device.lastSeen >= 7L * DateUtils.DAY_IN_MILLIS -> DateUtils.formatDateTime(
            context,
            device.lastSeen,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
        )
        else -> DateUtils.getRelativeTimeSpanString(
            device.lastSeen,
            nowMs,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }
    val stale = device.lastSeen <= 0L || nowMs - device.lastSeen > STALE_THRESHOLD_MS

    val iconAccent = when {
        reached -> glass.warning
        device.charging -> glass.accent
        else -> glass.inkSecondary
    }
    val iconBg = when {
        reached -> glass.warningSurface
        device.charging -> glass.accentContainer
        else -> glass.chipFill
    }

    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (glass.isDark) Color(0x16FFFFFF) else Color(0x99FFFFFF))
            .border(
                width = 0.8.dp,
                color = if (reached) glass.warning.copy(alpha = 0.45f) else glass.divider,
                shape = shape,
            )
            .magicBorderBeam(
                cornerRadius = 18.dp,
                beamColor = if (reached) glass.warning else glass.accent,
                strokeWidth = 1.4.dp,
                durationMillis = if (reached) 2600 else 4400,
                active = device.charging,
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Row 1: Icon + Full Device Name + Battery % + Remove button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(iconBg, CircleShape)
                    .border(0.75.dp, iconAccent.copy(alpha = 0.30f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = deviceIconVector(device.icon),
                    contentDescription = null,
                    tint = iconAccent,
                    modifier = Modifier.size(19.dp),
                )
            }

            Spacer(Modifier.width(10.dp))

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = device.name,
                    color = glass.ink,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (device.charging) {
                    PulsingBeacon(
                        color = if (reached) glass.warning else glass.accent,
                        active = true,
                        size = 5.5.dp,
                    )
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = if (reached) glass.warning else glass.accent,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            NumberTickerText(
                value = device.batteryLevel,
                suffix = "%",
                color = if (reached) glass.warning else glass.ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
            )

            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonRemove,
                        contentDescription = stringResource(R.string.device_remove_cd),
                        tint = glass.danger.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Row 2: Status & freshness + Platform badge + Target %
        val stateLabel = when {
            reached -> stringResource(R.string.device_state_reached)
            device.charging -> stringResource(R.string.device_state_charging)
            else -> stringResource(R.string.device_state_idle)
        }
        val channelLabel = when {
            device.pushReady -> stringResource(R.string.device_push_ready)
            !stale -> stringResource(R.string.device_direct_ready)
            !my.fgestudio.chargelink.BuildConfig.FIREBASE_CONFIGURED -> stringResource(R.string.device_direct_offline)
            else -> stringResource(R.string.device_push_pending)
        }
        val isHot = device.temperatureC != null && device.temperatureC >= overheatThresholdC.toFloat()
        val showPower = device.charging && device.powerWatts != null && device.powerWatts >= 1.0f
        val showEta = device.charging && !reached && device.etaMinutes != null && device.etaMinutes > 0
        val showTemp = device.temperatureC != null && device.temperatureC in 10f..90f

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "$stateLabel · $relative",
                color = if (reached) glass.warning else glass.inkSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (device.platform == "ios") "iOS" else "Android",
                color = glass.inkSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(glass.chipFill)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Text(
                text = stringResource(R.string.device_target_short, device.threshold),
                color = glass.inkSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            )
        }

        if (showPower || showEta || showTemp) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (showPower) {
                    Text(
                        text = TelemetryFormatters.formatWatts(device.powerWatts!!),
                        color = glass.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(glass.accentContainer)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (showEta) {
                    Text(
                        text = stringResource(R.string.peer_eta_short, device.etaMinutes!!, device.threshold),
                        color = glass.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(glass.accentContainer)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (showTemp) {
                    val tempStr = TelemetryFormatters.formatTemperature(device.temperatureC!!)
                    Text(
                        text = if (isHot) stringResource(R.string.peer_temp_hot, tempStr) else tempStr,
                        color = if (isHot) glass.danger else glass.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (isHot) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isHot) glass.dangerSurface else glass.chipFill)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Text(
            text = channelLabel,
            color = if (stale && !device.pushReady) glass.warning else glass.inkSecondary,
            fontSize = 11.5.sp,
            lineHeight = 15.5.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        // Sleek battery bar with smooth spring fill and threshold tick marker
        val animatedBatteryRatio = androidx.compose.animation.core.animateFloatAsState(
            targetValue = (device.batteryLevel / 100f).coerceIn(0f, 1f),
            animationSpec = CraftMotion.tactileSpring(rememberReducedMotion()),
            label = "peer_battery_fill",
        ).value
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
        ) {
            if (size.width < 6f || size.height <= 0f) return@Canvas
            val h = size.height
            val r = CornerRadius(h / 2f, h / 2f)
            drawRoundRect(
                color = glass.sliderTrack,
                size = Size(size.width, h),
                cornerRadius = r,
            )
            val fillWidth = (size.width * animatedBatteryRatio).coerceIn(0f, size.width)
            if (fillWidth > 0f) {
                val barBrush = when {
                    reached -> Brush.horizontalGradient(listOf(glass.warning, Color(0xFFFFD580)))
                    device.charging -> Brush.horizontalGradient(listOf(glass.energyEnd, glass.energyMid, glass.energyStart))
                    else -> Brush.horizontalGradient(listOf(glass.inkSecondary.copy(alpha = 0.55f), glass.inkSecondary))
                }
                drawRoundRect(
                    brush = barBrush,
                    size = Size(fillWidth, h),
                    cornerRadius = r,
                )
            }
            val markerX = (size.width * (device.threshold / 100f)).coerceIn(3f, size.width - 3f)
            drawLine(
                color = if (glass.isDark) Color.White else glass.ink,
                start = Offset(markerX, 0f),
                end = Offset(markerX, h),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}

private const val STALE_THRESHOLD_MS = 35 * 60_000L
