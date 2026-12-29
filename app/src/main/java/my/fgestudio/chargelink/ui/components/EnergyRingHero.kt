package my.fgestudio.chargelink.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.ChargeSource
import my.fgestudio.chargelink.ui.format.TelemetryFormatters
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DIAL_TICK_COUNT = 60

// Precomputed 60-tick unit-circle trig table so 60fps charging animation performs zero per-tick cos/sin calls.
private val DIAL_TICK_COS = FloatArray(DIAL_TICK_COUNT) { i ->
    cos((-90.0 + i * (360.0 / DIAL_TICK_COUNT)) * PI / 180.0).toFloat()
}
private val DIAL_TICK_SIN = FloatArray(DIAL_TICK_COUNT) { i ->
    sin((-90.0 + i * (360.0 / DIAL_TICK_COUNT)) * PI / 180.0).toFloat()
}

/**
 * Precision Watch-Bezel Hardware Instrument Hero:
 * - Magic UI BorderBeam luminous perimeter light comet
 * - Centered 186dp dial with 60 precomputed micro-engraved radial ticks + crystal liquid wave core
 * - NumberTicker per-digit rolling odometer percentage (zero jitter)
 * - 3-column Bento telemetry strip (Target / Reminder / Temp & Source)
 * - Real Haze backdrop frost + Android 13+ AGSL optical bezel refraction
 */
@Composable
fun EnergyRingHero(
    battery: BatterySnapshot,
    threshold: Int,
    reminderIntervalMinutes: Int,
    monitoring: Boolean,
    onTapRing: (() -> Unit)? = null,
) {
    val glass = LocalGlassPalette.current
    val ambientHaze = LocalAmbientHazeState.current
    val reducedMotion = rememberReducedMotion()
    val reached = battery.charging && battery.level >= threshold
    val shape = RoundedCornerShape(30.dp)

    val animatedProgress by animateFloatAsState(
        targetValue = (battery.level / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 130f),
        label = "battery_progress",
    )
    val animatedTarget by animateFloatAsState(
        targetValue = (threshold / 100f).coerceIn(0.5f, 1f),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 280f),
        label = "target_progress",
    )

    val wavePhaseState: State<Float>?
    val orbitAngleState: State<Float>?
    val pulseAlphaState: State<Float>?
    if (battery.charging && !reducedMotion) {
        val motion = rememberInfiniteTransition(label = "instrument_motion")
        wavePhaseState = motion.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "fluid_wave_phase",
        )
        orbitAngleState = motion.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "charging_orbit",
        )
        pulseAlphaState = motion.animateFloat(
            initialValue = 0.16f,
            targetValue = 0.30f,
            animationSpec = infiniteRepeatable(
                animation = tween(2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulse_alpha",
        )
    } else {
        wavePhaseState = null
        orbitAngleState = null
        pulseAlphaState = null
    }

    val sourceLabel = when (battery.chargeSource) {
        ChargeSource.AC -> stringResource(R.string.charge_source_ac)
        ChargeSource.USB -> stringResource(R.string.charge_source_usb)
        ChargeSource.WIRELESS -> stringResource(R.string.charge_source_wireless)
        ChargeSource.NONE -> stringResource(R.string.charge_source_none)
    }
    val compactSourceLabel = when (battery.chargeSource) {
        ChargeSource.AC -> stringResource(R.string.hero_source_ac)
        ChargeSource.USB -> stringResource(R.string.hero_source_usb)
        ChargeSource.WIRELESS -> stringResource(R.string.hero_source_wireless)
        ChargeSource.NONE -> stringResource(R.string.hero_source_none)
    }

    val activeAccent = when {
        !monitoring -> glass.heroInkSecondary
        reached -> glass.warning
        battery.charging -> glass.accent
        else -> glass.accent
    }

    val heroHazeStyle = remember(glass.isDark) {
        HazeStyle(
            backgroundColor = glass.backdrop,
            tints = emptyList(),
            blurRadius = 24.dp,
            noiseFactor = if (glass.isDark) 0.045f else 0.02f,
        )
    }

    // Cached SweepGradient brushes avoid per-frame allocations inside Canvas draw phase.
    val arcBrush = remember(glass, reached) {
        if (reached) {
            Brush.sweepGradient(listOf(Color(0xFFFFD580), glass.warning, glass.energyMid))
        } else {
            Brush.sweepGradient(listOf(glass.energyStart, glass.energyMid, glass.energyEnd))
        }
    }

    val circlePath = remember { Path() }
    val fluidPath = remember { Path() }
    val monitorStateText = stringResource(if (monitoring) R.string.home_monitor_on else R.string.home_monitor_off)
    val a11yState = "${battery.level}%, $monitorStateText, ${stringResource(R.string.hero_target_tag, threshold)}"

    val containerMod = Modifier
        .fillMaxWidth()
        .shadow(
            elevation = if (glass.isDark) 18.dp else 14.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.48f else 0.08f),
            spotColor = (if (reached) glass.warning else glass.energyMid).copy(alpha = 0.18f),
        )
        .clip(shape)
        .semantics { stateDescription = a11yState }
        .then(if (onTapRing != null) Modifier.liquidPressable(onClick = onTapRing, pressedScale = 0.985f) else Modifier)

    Box(modifier = containerMod) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .liquidOpticalRefraction(
                    cornerRadius = 30.dp,
                    bezelWidth = 14.dp,
                    refractionStrength = 2.8f,
                    dispersion = 0.65f,
                    specularStrength = if (glass.isDark) 0.22f else 0.14f,
                )
                .then(
                    if (ambientHaze != null) {
                        Modifier.hazeEffect(state = ambientHaze, style = heroHazeStyle)
                    } else {
                        Modifier
                    },
                )
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            glass.heroFillTop.copy(alpha = if (ambientHaze != null) 0.68f else glass.heroFillTop.alpha),
                            glass.heroFillBottom.copy(alpha = if (ambientHaze != null) 0.78f else glass.heroFillBottom.alpha),
                        ),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = 0.9.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(glass.heroBorderStart, glass.glassBorderMid, glass.heroBorderEnd),
                    ),
                    shape = shape,
                )
                .magicBorderBeam(
                    cornerRadius = 30.dp,
                    beamColor = when {
                        reached -> glass.warning
                        battery.charging -> if (glass.isDark) glass.energyStart else glass.accent
                        else -> glass.accent
                    },
                    strokeWidth = 1.7.dp,
                    durationMillis = if (reached) 2400 else 3600,
                    active = monitoring && (battery.charging || reached),
                ),
        )
        Canvas(modifier = Modifier.matchParentSize()) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val glowColor = when {
                reached -> glass.warning
                battery.charging -> glass.energyMid
                else -> glass.accent
            }
            val haloAlpha = pulseAlphaState?.value ?: if (glass.isDark) 0.11f else 0.08f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = haloAlpha),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.50f, size.height * 0.44f),
                    radius = size.width * 0.56f,
                ),
                center = Offset(size.width * 0.50f, size.height * 0.44f),
                radius = size.width * 0.56f,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, glass.glassSheen, Color.Transparent),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val badgeColor = when {
                    !monitoring -> glass.heroInkSecondary
                    reached -> glass.warning
                    battery.charging -> glass.accent
                    else -> glass.heroInkSecondary
                }
                val badgeLabel = when {
                    !monitoring -> stringResource(R.string.home_monitor_off)
                    reached -> stringResource(R.string.hero_state_reached)
                    battery.charging -> sourceLabel
                    else -> stringResource(R.string.hero_state_unplugged)
                }
                LiquidGlassPill(
                    label = badgeLabel,
                    accent = badgeColor,
                    container = badgeColor.copy(alpha = if (glass.isDark) 0.16f else 0.11f),
                    showDot = monitoring,
                    pulseDot = monitoring && (battery.charging || reached),
                )

                Text(
                    text = monitorStateText,
                    color = if (monitoring) glass.accent else glass.heroInkSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (monitoring) glass.accentContainer else glass.chipFill)
                        .border(
                            width = 0.75.dp,
                            color = if (monitoring) glass.accent.copy(alpha = 0.35f) else glass.divider,
                            shape = CircleShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 4.5.dp),
                )
            }

            val litTickBase = if (glass.isDark) glass.energyStart else glass.energyMid
            val targetTickColor = if (reached) glass.warning else if (glass.isDark) Color.White else glass.heroInk
            val photonCoreColor = if (glass.isDark) Color.White else glass.accent

            Box(
                modifier = Modifier.size(186.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (size.width <= 0f || size.height <= 0f) return@Canvas
                    val wavePhase = wavePhaseState?.value ?: 0f
                    val orbitAngle = orbitAngleState?.value ?: 0f

                    val tickOuterR = size.minDimension / 2f - 2.dp.toPx()
                    val activeTicks = (animatedProgress * DIAL_TICK_COUNT).roundToInt()
                    val targetTick = (animatedTarget * DIAL_TICK_COUNT).roundToInt() % DIAL_TICK_COUNT
                    val majorLen = 7.5.dp.toPx()
                    val minorLen = 4.2.dp.toPx()
                    val targetStroke = 2.4.dp.toPx()
                    val majorStroke = 1.6.dp.toPx()
                    val minorStroke = 1.0.dp.toPx()

                    for (i in 0 until DIAL_TICK_COUNT) {
                        val isMajor = i % 5 == 0
                        val tickLen = if (isMajor) majorLen else minorLen
                        val cosA = DIAL_TICK_COS[i]
                        val sinA = DIAL_TICK_SIN[i]
                        val start = Offset(center.x + (tickOuterR - tickLen) * cosA, center.y + (tickOuterR - tickLen) * sinA)
                        val end = Offset(center.x + tickOuterR * cosA, center.y + tickOuterR * sinA)
                        val isTargetTick = i == targetTick
                        val isLit = i <= activeTicks && battery.level > 0
                        val tickColor = when {
                            isTargetTick -> targetTickColor
                            isLit && reached -> glass.warning.copy(alpha = if (isMajor) 0.95f else 0.72f)
                            isLit -> litTickBase.copy(alpha = if (isMajor) 0.95f else 0.68f)
                            else -> glass.ringTrack.copy(alpha = if (isMajor) 0.65f else 0.34f)
                        }
                        drawLine(
                            color = tickColor,
                            start = start,
                            end = end,
                            strokeWidth = when {
                                isTargetTick -> targetStroke
                                isMajor -> majorStroke
                                else -> minorStroke
                            },
                            cap = StrokeCap.Round,
                        )
                    }

                    val strokePx = 8.5.dp.toPx()
                    val inset = 17.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = Offset(inset, inset)
                    val innerRadius = (arcSize.width / 2f) - strokePx * 0.85f

                    if (innerRadius > 10f) {
                        circlePath.reset()
                        circlePath.addOval(Rect(center = center, radius = innerRadius))
                        drawCircle(
                            color = if (glass.isDark) Color(0x55090C12) else Color(0x66FFFFFF),
                            radius = innerRadius,
                            center = center,
                        )
                        clipPath(circlePath) {
                            val topY = center.y + innerRadius - (innerRadius * 2f * animatedProgress)
                            val waveAmp = if (battery.charging) 4.4.dp.toPx() else 1.6.dp.toPx()
                            val fluidColor = when {
                                reached -> glass.warning
                                battery.charging -> glass.energyMid
                                else -> glass.accent
                            }
                            fluidPath.reset()
                            fluidPath.moveTo(center.x - innerRadius, center.y + innerRadius)
                            val steps = 32
                            for (i in 0..steps) {
                                val frac = i.toFloat() / steps
                                val x = center.x - innerRadius + frac * innerRadius * 2f
                                val y = topY + sin((frac * 2.0 * PI) + wavePhase.toDouble()).toFloat() * waveAmp
                                fluidPath.lineTo(x, y)
                            }
                            fluidPath.lineTo(center.x + innerRadius, center.y + innerRadius)
                            fluidPath.close()
                            drawPath(
                                path = fluidPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        fluidColor.copy(alpha = if (glass.isDark) 0.28f else 0.20f),
                                        fluidColor.copy(alpha = if (glass.isDark) 0.08f else 0.05f),
                                    ),
                                    startY = topY,
                                    endY = center.y + innerRadius,
                                ),
                            )
                        }
                        drawCircle(
                            color = glass.divider,
                            radius = innerRadius,
                            center = center,
                            style = Stroke(width = 0.8.dp.toPx()),
                        )
                    }

                    drawArc(
                        color = glass.ringTrack,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    val sweep = (360f * animatedProgress).coerceAtLeast(if (battery.level > 0) 6f else 0f)
                    drawArc(
                        brush = arcBrush,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    if (battery.charging && sweep > 12f) {
                        val beadFrac = (orbitAngle % 360f) / 360f
                        val beadAngleRad = ((-90.0 + sweep * beadFrac) * PI / 180.0)
                        val r = arcSize.width / 2f
                        val beadCenter = Offset(
                            x = center.x + (r * cos(beadAngleRad)).toFloat(),
                            y = center.y + (r * sin(beadAngleRad)).toFloat(),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(photonCoreColor.copy(alpha = 0.95f), Color.Transparent),
                                center = beadCenter,
                                radius = 9.dp.toPx(),
                            ),
                            radius = 9.dp.toPx(),
                            center = beadCenter,
                        )
                    }

                    val targetAngleRad = ((-90.0 + 360.0 * animatedTarget) * PI / 180.0)
                    val radius = arcSize.width / 2f
                    val markerCenter = Offset(
                        x = center.x + (radius * cos(targetAngleRad)).toFloat(),
                        y = center.y + (radius * sin(targetAngleRad)).toFloat(),
                    )
                    drawCircle(
                        color = if (glass.isDark) Color(0xFF0E1015) else Color.White,
                        radius = 6.8.dp.toPx(),
                        center = markerCenter,
                    )
                    drawCircle(
                        color = if (reached) glass.warning else glass.accent,
                        radius = 4.2.dp.toPx(),
                        center = markerCenter,
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!monitoring) {
                        Icon(
                            imageVector = Icons.Rounded.PauseCircleOutline,
                            contentDescription = null,
                            tint = glass.heroInkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    } else if (battery.charging) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = if (reached) glass.warning else glass.accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    NumberTickerText(
                        value = battery.level,
                        suffix = "%",
                        color = glass.heroInk,
                        fontSize = 44.sp,
                        letterSpacing = (-1.6).sp,
                    )
                    Text(
                        text = stringResource(R.string.hero_target_tag, threshold),
                        color = activeAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }

            Text(
                text = when {
                    !monitoring -> stringResource(R.string.hero_desc_paused)
                    reached -> stringResource(R.string.hero_desc_alerting, reminderIntervalMinutes)
                    battery.charging -> stringResource(
                        R.string.hero_desc_remaining,
                        (threshold - battery.level).coerceAtLeast(0),
                    )
                    else -> stringResource(R.string.hero_desc_standby, threshold)
                },
                color = glass.heroInkSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
            )

            val tempText = battery.temperatureC?.let { TelemetryFormatters.formatTemperature(it) } ?: "—"
            val stripShape = RoundedCornerShape(18.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(stripShape)
                    .background(if (glass.isDark) Color(0x16FFFFFF) else Color(0x99FFFFFF))
                    .border(0.75.dp, glass.divider, stripShape)
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroTelemetryCell(
                    label = stringResource(R.string.hero_label_target),
                    value = "$threshold%",
                    accent = activeAccent,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(0.8.dp)
                        .height(26.dp)
                        .background(glass.divider),
                )
                HeroTelemetryCell(
                    label = stringResource(R.string.hero_label_repeat),
                    value = stringResource(R.string.interval_short, reminderIntervalMinutes),
                    accent = glass.heroInk,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(0.8.dp)
                        .height(26.dp)
                        .background(glass.divider),
                )
                HeroTelemetryCell(
                    label = compactSourceLabel,
                    value = tempText,
                    accent = glass.heroInk,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeroTelemetryCell(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
        Text(
            text = label,
            color = glass.heroInkSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
