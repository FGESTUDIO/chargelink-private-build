package my.fgestudio.chargelink.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
 * Tactile spring-scale interaction modifier that gives glass controls crisp physical weight.
 */
@Composable
fun Modifier.liquidPressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    haptic: Boolean = true,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.58f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "liquid_press_scale",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = {
                if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        )
}

/**
 * Slowly drifting organic liquid light caustics backdrop that gives frosted glass panels
 * genuine depth and subtle motion without distracting from content.
 */
@Composable
fun LiquidGlassBackground(
    charging: Boolean = false,
    reached: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassPalette.current
    val drift = rememberInfiniteTransition(label = "caustic_drift")
    val phase by drift.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "caustic_phase",
    )

    val primaryColor by animateColorAsState(
        targetValue = when {
            reached -> Color(0xFFF59E0B)
            charging -> glass.orbPrimary
            else -> glass.orbPrimary.copy(alpha = 0.75f)
        },
        animationSpec = tween(700),
        label = "orb_primary_color",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(glass.backdrop),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val x1 = w * (0.18f + 0.08f * cos(phase.toDouble()).toFloat())
            val y1 = h * (0.12f + 0.05f * sin(phase.toDouble()).toFloat())
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = if (glass.isDark) 0.22f else 0.16f),
                        Color.Transparent,
                    ),
                    center = Offset(x1, y1),
                    radius = w * 0.88f,
                ),
                center = Offset(x1, y1),
                radius = w * 0.88f,
            )

            val x2 = w * (0.86f + 0.06f * sin(phase.toDouble() * 0.8).toFloat())
            val y2 = h * (0.30f + 0.06f * cos(phase.toDouble() * 0.8).toFloat())
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glass.orbSecondary.copy(alpha = if (glass.isDark) 0.17f else 0.11f),
                        Color.Transparent,
                    ),
                    center = Offset(x2, y2),
                    radius = w * 0.78f,
                ),
                center = Offset(x2, y2),
                radius = w * 0.78f,
            )

            val x3 = w * (0.36f + 0.09f * cos(phase.toDouble() * 0.6 + 1.4).toFloat())
            val y3 = h * (0.86f + 0.04f * sin(phase.toDouble() * 0.6 + 1.4).toFloat())
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glass.orbAccent.copy(alpha = if (glass.isDark) 0.15f else 0.13f),
                        Color.Transparent,
                    ),
                    center = Offset(x3, y3),
                    radius = w * 0.84f,
                ),
                center = Offset(x3, y3),
                radius = w * 0.84f,
            )
        }
        content()
    }
}

/**
 * Multi-layer Liquid Glass container with diagonal refractive bevel rim, soft inner catchlight,
 * and specular top-edge sheen.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    strong: Boolean = false,
    contentPadding: Dp = 18.dp,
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
        start = Offset(0f, 0f),
        end = Offset(900f, 700f),
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (glass.isDark) 12.dp else 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.36f else 0.06f),
                spotColor = glass.orbPrimary.copy(alpha = if (glass.isDark) 0.10f else 0.08f),
            )
            .clip(shape)
            .background(fillBrush)
            .border(width = 1.dp, brush = rimBrush, shape = shape),
    ) {
        // Subtle refractive inner lens gloss across upper-left corner
        Canvas(modifier = Modifier.matchParentSize()) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glass.glassSheen.copy(alpha = if (glass.isDark) 0.12f else 0.35f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.18f, 0f),
                    radius = size.width * 0.65f,
                ),
            )
        }
        // Crisp top specular catchlight
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            glass.glassSheen,
                            glass.glassSheen.copy(alpha = 0.2f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.25).sp,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = glass.inkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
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
            width = 0.75.dp,
            color = accent.copy(alpha = if (glass.isDark) 0.36f else 0.24f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(accent, CircleShape),
                )
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = label,
                color = accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Floating Liquid Glass bottom navigation dock with a spring-gliding refractive glass lens
 * that physically slides between tabs with subtle haptic feedback.
 */
@Composable
fun LiquidGlassDock(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val haptics = LocalHapticFeedback.current
    val items = listOf(
        Triple(0, stringResource(R.string.nav_home), Icons.Rounded.Home),
        Triple(1, stringResource(R.string.nav_devices), Icons.Rounded.Devices),
        Triple(2, stringResource(R.string.nav_settings), Icons.Rounded.Tune),
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val dockShape = RoundedCornerShape(32.dp)
        Box(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .height(60.dp)
                .shadow(
                    elevation = if (glass.isDark) 24.dp else 18.dp,
                    shape = dockShape,
                    ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.55f else 0.12f),
                    spotColor = glass.orbPrimary.copy(alpha = 0.14f),
                )
                .clip(dockShape)
                .background(Brush.verticalGradient(listOf(glass.dockFillTop, glass.dockFillBottom)))
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(glass.glassBorderStart, glass.dockBorder, glass.glassBorderEnd),
                    ),
                    shape = dockShape,
                )
                .padding(5.dp),
        ) {
            // Top rim catchlight inside the dock
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, glass.glassSheen, Color.Transparent),
                        ),
                    ),
            )

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val tabWidth = maxWidth / items.size
                val clampedIndex = selectedTab.coerceIn(0, items.lastIndex)
                val lensOffset by animateDpAsState(
                    targetValue = tabWidth * clampedIndex,
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 380f,
                    ),
                    label = "dock_lens_offset",
                )

                // Gliding Liquid Glass lens pill
                Box(
                    modifier = Modifier
                        .offset(x = lensOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(listOf(glass.dockLensTop, glass.dockLensBottom)),
                        )
                        .border(
                            width = 0.9.dp,
                            brush = Brush.verticalGradient(
                                listOf(glass.dockLensBorder, glass.dockLensBorder.copy(alpha = 0.35f)),
                            ),
                            shape = CircleShape,
                        ),
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEach { (index, label, icon) ->
                        val selected = clampedIndex == index
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) glass.accent else glass.inkSecondary,
                            animationSpec = tween(200),
                            label = "dock_item_color",
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected) 1.08f else 0.96f,
                            animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f),
                            label = "dock_icon_scale",
                        )
                        val interactionSource = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = {
                                        if (selectedTab != index) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelect(index)
                                        }
                                    },
                                ),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(19.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = label,
                                color = contentColor,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive sliding Liquid Glass segmented control with spring-gliding active lens.
 */
@Composable
fun <T> LiquidSegmentedBar(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val haptics = LocalHapticFeedback.current
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val shape = RoundedCornerShape(15.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(glass.chipFill)
            .border(0.8.dp, glass.divider, shape)
            .padding(3.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val itemWidth = maxWidth / options.size.coerceAtLeast(1)
            val offset by animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 420f),
                label = "segment_offset",
            )
            val activeShape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .offset(x = offset)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(activeShape)
                    .background(
                        Brush.verticalGradient(listOf(glass.dockLensTop, glass.dockLensBottom)),
                    )
                    .border(
                        width = 0.8.dp,
                        color = glass.accent.copy(alpha = if (glass.isDark) 0.45f else 0.30f),
                        shape = activeShape,
                    ),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) glass.accent else glass.inkSecondary,
                        animationSpec = tween(180),
                        label = "segment_text",
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(activeShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = {
                                    if (!isSelected) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(value)
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = textColor,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Adaptive Frosted Crystal Energy Hero card (harmonizes in BOTH Dark & Light Liquid Glass themes)
 * with animated orbital charging gleam, smooth rolling percentage digits, and target jewel marker.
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
    val reached = battery.charging && battery.level >= threshold
    val shape = RoundedCornerShape(28.dp)

    val animatedProgress by animateFloatAsState(
        targetValue = (battery.level / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 120f),
        label = "battery_progress",
    )
    val animatedTarget by animateFloatAsState(
        targetValue = (threshold / 100f).coerceIn(0.5f, 1f),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "target_progress",
    )

    val pulseTransition = rememberInfiniteTransition(label = "energy_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )
    val orbitAngle by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "charging_orbit",
    )

    val sourceLabel = when (battery.chargeSource) {
        ChargeSource.AC -> stringResource(R.string.charge_source_ac)
        ChargeSource.USB -> stringResource(R.string.charge_source_usb)
        ChargeSource.WIRELESS -> stringResource(R.string.charge_source_wireless)
        ChargeSource.NONE -> stringResource(R.string.charge_source_none)
    }

    val containerMod = Modifier
        .fillMaxWidth()
        .shadow(
            elevation = if (glass.isDark) 20.dp else 18.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.42f else 0.08f),
            spotColor = (if (reached) Color(0xFFF59E0B) else glass.energyMid).copy(alpha = 0.22f),
        )
        .clip(shape)
        .background(Brush.linearGradient(colors = listOf(glass.heroFillTop, glass.heroFillBottom)))
        .border(
            width = 1.1.dp,
            brush = Brush.linearGradient(
                colors = listOf(glass.heroBorderStart, glass.glassBorderMid, glass.heroBorderEnd),
            ),
            shape = shape,
        )
        .then(if (onTapRing != null) Modifier.liquidPressable(onClick = onTapRing, pressedScale = 0.985f) else Modifier)

    Box(modifier = containerMod) {
        // Organic ambient glow behind the energy ring
        Canvas(modifier = Modifier.matchParentSize()) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val glowColor = when {
                reached -> Color(0xFFF59E0B)
                battery.charging -> glass.energyMid
                else -> glass.orbSecondary
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = if (battery.charging) pulseAlpha else if (glass.isDark) 0.12f else 0.09f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.24f, size.height * 0.50f),
                    radius = size.width * 0.52f,
                ),
                center = Offset(size.width * 0.24f, size.height * 0.50f),
                radius = size.width * 0.52f,
            )
        }

        // Top refractive highlight
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.2.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, glass.glassSheen, Color.Transparent),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(126.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (size.width <= 0f || size.height <= 0f) return@Canvas
                    val strokePx = 10.5.dp.toPx()
                    val inset = strokePx / 2f + 4.dp.toPx()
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
                        Brush.sweepGradient(listOf(Color(0xFFFDE68A), Color(0xFFF59E0B), glass.energyMid))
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

                    // Subtle orbital light bead gliding along the charged arc while charging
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
                                colors = listOf(Color.White.copy(alpha = 0.85f), Color.Transparent),
                                center = beadCenter,
                                radius = 9.dp.toPx(),
                            ),
                            radius = 9.dp.toPx(),
                            center = beadCenter,
                        )
                    }

                    // Target threshold marker jewel on ring perimeter (smoothly springs as user drags!)
                    val targetAngleRad = ((-90.0 + 360.0 * animatedTarget) * PI / 180.0)
                    val radius = arcSize.width / 2f
                    val markerCenter = Offset(
                        x = center.x + (radius * cos(targetAngleRad)).toFloat(),
                        y = center.y + (radius * sin(targetAngleRad)).toFloat(),
                    )
                    drawCircle(
                        color = if (glass.isDark) Color(0xFF0A0D12) else Color.White,
                        radius = 7.2.dp.toPx(),
                        center = markerCenter,
                    )
                    drawCircle(
                        color = if (reached) Color(0xFFF59E0B) else glass.accent,
                        radius = 4.6.dp.toPx(),
                        center = markerCenter,
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (battery.charging) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = if (reached) Color(0xFFF59E0B) else glass.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    AnimatedContent(
                        targetState = battery.level,
                        transitionSpec = {
                            (fadeIn(tween(180)) + slideInVertically { it / 3 })
                                .togetherWith(fadeOut(tween(140)) + slideOutVertically { -it / 3 })
                        },
                        label = "battery_level_roll",
                    ) { level ->
                        Text(
                            text = "$level%",
                            color = glass.heroInk,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-1.1).sp,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = stringResource(R.string.hero_target_tag, threshold),
                        color = glass.heroInkSecondary,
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
                    reached -> glass.warning
                    battery.charging -> glass.accent
                    else -> glass.heroInkSecondary
                }
                val badgeLabel = when {
                    reached -> stringResource(R.string.hero_state_reached)
                    battery.charging -> sourceLabel
                    else -> stringResource(R.string.hero_state_unplugged)
                }
                LiquidGlassPill(
                    label = badgeLabel,
                    accent = badgeColor,
                    container = badgeColor.copy(alpha = if (glass.isDark) 0.18f else 0.12f),
                    showDot = true,
                )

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
                    color = glass.heroInk,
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
                        color = glass.heroInkSecondary,
                        fontSize = 11.5.sp,
                    )
                }
            }
        }
    }
}
