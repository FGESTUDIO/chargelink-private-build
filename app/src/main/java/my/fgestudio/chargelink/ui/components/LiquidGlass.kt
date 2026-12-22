package my.fgestudio.chargelink.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.ChargeSource
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ambient atmospheric gradient backdrop that gives translucent Liquid Glass surfaces depth.
 */
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(glass.backdrop),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glass.orbPrimary.copy(alpha = if (glass.isDark) 0.24f else 0.22f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.14f, h * 0.10f),
                    radius = w * 0.85f,
                ),
                center = Offset(w * 0.14f, h * 0.10f),
                radius = w * 0.85f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glass.orbSecondary.copy(alpha = if (glass.isDark) 0.16f else 0.16f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.92f, h * 0.28f),
                    radius = w * 0.72f,
                ),
                center = Offset(w * 0.92f, h * 0.28f),
                radius = w * 0.72f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glass.orbAccent.copy(alpha = if (glass.isDark) 0.18f else 0.18f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.35f, h * 0.88f),
                    radius = w * 0.82f,
                ),
                center = Offset(w * 0.35f, h * 0.88f),
                radius = w * 0.82f,
            )
        }
        content()
    }
}

/**
 * Translucent Liquid Glass card with multi-stop glass fill, subtle top specular sheen,
 * and diagonal glass-refraction rim border.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    strong: Boolean = false,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val fillBrush = Brush.verticalGradient(
        colors = if (strong) {
            listOf(glass.glassStrongTop, glass.glassStrongBottom)
        } else {
            listOf(glass.glassFillTop, glass.glassFillBottom)
        },
    )
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            glass.glassBorderStart,
            glass.glassBorderMid,
            glass.glassBorderEnd,
        ),
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (glass.isDark) 10.dp else 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.35f else 0.08f),
                spotColor = glass.orbPrimary.copy(alpha = if (glass.isDark) 0.14f else 0.10f),
            )
            .clip(shape)
            .background(fillBrush)
            .border(width = 1.dp, brush = rimBrush, shape = shape),
    ) {
        // Subtle specular liquid sheen across top edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, glass.glassSheen, Color.Transparent),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
fun GlassSectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val glass = LocalGlassPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = glass.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = glass.inkSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun LiquidGlassPill(
    label: String,
    modifier: Modifier = Modifier,
    accent: Color = LocalGlassPalette.current.accent,
    container: Color = LocalGlassPalette.current.accentContainer,
    showDot: Boolean = false,
    icon: ImageVector? = null,
) {
    val glass = LocalGlassPalette.current
    Surface(
        modifier = modifier,
        color = container,
        shape = CircleShape,
        border = BorderStroke(
            width = 0.8.dp,
            color = accent.copy(alpha = if (glass.isDark) 0.42f else 0.30f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(accent, CircleShape),
                )
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Floating Liquid Glass bottom navigation dock with glowing active capsule.
 */
@Composable
fun LiquidGlassDock(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val items = listOf(
        Triple(0, stringResource(R.string.nav_home), Icons.Rounded.Home),
        Triple(1, stringResource(R.string.nav_devices), Icons.Rounded.Devices),
        Triple(2, stringResource(R.string.nav_settings), Icons.Rounded.Tune),
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val dockShape = RoundedCornerShape(32.dp)
        Row(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = if (glass.isDark) 20.dp else 18.dp,
                    shape = dockShape,
                    ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.5f else 0.12f),
                    spotColor = glass.orbPrimary.copy(alpha = 0.16f),
                )
                .clip(dockShape)
                .background(glass.dockFill)
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(glass.glassBorderStart, glass.dockBorder, glass.glassBorderEnd),
                    ),
                    shape = dockShape,
                )
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (index, label, icon) ->
                val selected = selectedTab == index
                val pillColor by animateColorAsState(
                    targetValue = if (selected) glass.dockActivePill else Color.Transparent,
                    animationSpec = tween(220),
                    label = "dock_pill",
                )
                val contentColor by animateColorAsState(
                    targetValue = if (selected) glass.accent else glass.inkSecondary,
                    animationSpec = tween(220),
                    label = "dock_content",
                )
                val interactionSource = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(pillColor)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    0.8.dp,
                                    glass.accent.copy(alpha = 0.40f),
                                    CircleShape,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelect(index) },
                        )
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = label,
                        color = contentColor,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Signature Energy Dashboard Hero card with Liquid Glass rim, ambient charging glow,
 * smooth animated battery arc, and a target-threshold marker dot on the ring perimeter.
 */
@Composable
fun EnergyRingHero(
    battery: BatterySnapshot,
    threshold: Int,
    reminderIntervalMinutes: Int,
    monitoring: Boolean,
) {
    val glass = LocalGlassPalette.current
    val reached = battery.charging && battery.level >= threshold
    val shape = RoundedCornerShape(30.dp)

    val animatedProgress by animateFloatAsState(
        targetValue = (battery.level / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "battery_progress",
    )

    val pulseTransition = rememberInfiniteTransition(label = "energy_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )

    val sourceLabel = when (battery.chargeSource) {
        ChargeSource.AC -> stringResource(R.string.charge_source_ac)
        ChargeSource.USB -> stringResource(R.string.charge_source_usb)
        ChargeSource.WIRELESS -> stringResource(R.string.charge_source_wireless)
        ChargeSource.NONE -> stringResource(R.string.charge_source_none)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 20.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.30f),
                spotColor = glass.energyMid.copy(alpha = 0.28f),
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(glass.heroFillTop, glass.heroFillBottom),
                ),
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(glass.heroBorderStart, Color(0x18FFFFFF), glass.heroBorderEnd),
                ),
                shape = shape,
            ),
    ) {
        // Subtle radial glow behind the ring inside the hero glass card
        Canvas(modifier = Modifier.matchParentSize()) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val glowColor = when {
                reached -> Color(0xFFFBBF24)
                battery.charging -> glass.energyMid
                else -> glass.energyEnd
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = if (battery.charging) pulseAlpha else 0.14f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.25f, size.height * 0.5f),
                    radius = size.width * 0.55f,
                ),
                center = Offset(size.width * 0.25f, size.height * 0.5f),
                radius = size.width * 0.55f,
            )
        }

        // Top glass specular line
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0x66FFFFFF), Color.Transparent),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 11.dp.toPx()
                    val inset = strokePx / 2f + 3.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = Offset(inset, inset)

                    // Base ring track
                    drawArc(
                        color = glass.ringTrack,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    // Active battery arc
                    val sweep = (360f * animatedProgress).coerceAtLeast(if (battery.level > 0) 6f else 0f)
                    val arcBrush = if (reached) {
                        Brush.sweepGradient(listOf(Color(0xFFFDE68A), Color(0xFFF59E0B), Color(0xFF19E68C)))
                    } else {
                        Brush.sweepGradient(listOf(glass.energyStart, glass.energyMid, glass.energyEnd))
                    }
                    drawArc(
                        brush = arcBrush,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    // Target threshold marker jewel on ring perimeter
                    val targetAngleRad = ((-90.0 + 360.0 * (threshold / 100.0)) * PI / 180.0)
                    val radius = arcSize.width / 2f
                    val markerCenter = Offset(
                        x = center.x + (radius * cos(targetAngleRad)).toFloat(),
                        y = center.y + (radius * sin(targetAngleRad)).toFloat(),
                    )
                    drawCircle(
                        color = Color(0xFF0A1611),
                        radius = 7.dp.toPx(),
                        center = markerCenter,
                    )
                    drawCircle(
                        color = if (reached) Color(0xFFFBBF24) else Color.White,
                        radius = 4.8.dp.toPx(),
                        center = markerCenter,
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (battery.charging) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = if (reached) Color(0xFFFBBF24) else glass.energyMid,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = "${battery.level}%",
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-1).sp,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(R.string.hero_target_tag, threshold),
                        color = Color(0xFFA2C4B7),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(Modifier.width(18.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val badgeColor = when {
                    reached -> Color(0xFFFBBF24)
                    battery.charging -> glass.energyMid
                    else -> Color(0xFFA8C5B9)
                }
                val badgeLabel = when {
                    reached -> stringResource(R.string.hero_state_reached)
                    battery.charging -> sourceLabel
                    else -> stringResource(R.string.hero_state_unplugged)
                }
                Surface(
                    color = badgeColor.copy(alpha = 0.18f),
                    shape = CircleShape,
                    border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(badgeColor, CircleShape),
                        )
                        Text(
                            text = badgeLabel,
                            color = badgeColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }

                Text(
                    text = when {
                        !monitoring -> stringResource(R.string.hero_desc_paused)
                        reached -> stringResource(R.string.hero_desc_alerting, reminderIntervalMinutes)
                        battery.charging -> stringResource(R.string.hero_desc_remaining, (threshold - battery.level).coerceAtLeast(0))
                        else -> stringResource(R.string.hero_desc_standby, threshold)
                    },
                    color = Color(0xFFE7F5EE),
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                )

                val tempText = battery.temperatureC?.let {
                    String.format(Locale.US, "%.1f°C", it)
                }
                if (tempText != null) {
                    Text(
                        text = stringResource(R.string.hero_battery_temp, tempText),
                        color = Color(0xFF8AA89C),
                        fontSize = 11.5.sp,
                    )
                }
            }
        }
    }
}
