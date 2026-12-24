package my.fgestudio.chargelink.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Magic UI BorderBeam (native Jetpack Compose GPU sweep-gradient perimeter beam).
 * Draws a razor-thin luminous light comet orbiting smoothly around a rounded card border.
 * Automatically pauses when OS Reduced Motion is enabled or [active] is false.
 */
fun Modifier.magicBorderBeam(
    cornerRadius: Dp = 24.dp,
    beamColor: Color,
    trailColor: Color = beamColor.copy(alpha = 0.25f),
    strokeWidth: Dp = 1.6.dp,
    durationMillis: Int = 4200,
    active: Boolean = true,
): Modifier = composed {
    val reducedMotion = rememberReducedMotion()
    if (!active || reducedMotion) return@composed this

    val transition = rememberInfiniteTransition(label = "magic_border_beam")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "beam_angle",
    )

    this.drawWithContent {
        drawContent()
        if (size.width <= 0f || size.height <= 0f) return@drawWithContent
        val strokePx = strokeWidth.toPx()
        val halfStroke = strokePx / 2f
        val radiusPx = cornerRadius.toPx()
        val outlinePath = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = halfStroke,
                    top = halfStroke,
                    right = size.width - halfStroke,
                    bottom = size.height - halfStroke,
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                ),
            )
        }
        val rad = (angle * PI / 180.0)
        val r = maxOf(size.width, size.height)
        val cometStart = Offset(
            x = center.x + (cos(rad) * r * 0.55).toFloat(),
            y = center.y + (sin(rad) * r * 0.55).toFloat(),
        )
        val cometEnd = Offset(
            x = center.x + (cos(rad - 1.15) * r * 0.55).toFloat(),
            y = center.y + (sin(rad - 1.15) * r * 0.55).toFloat(),
        )
        val linearBeam = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.88f),
                beamColor,
                trailColor,
                Color.Transparent,
            ),
            start = cometStart,
            end = cometEnd,
        )
        drawPath(
            path = outlinePath,
            brush = linearBeam,
            style = Stroke(width = strokePx),
        )
        // Secondary subtle opposing micro-glint
        val oppStart = Offset(
            x = center.x + (cos(rad + PI) * r * 0.55).toFloat(),
            y = center.y + (sin(rad + PI) * r * 0.55).toFloat(),
        )
        val oppEnd = Offset(
            x = center.x + (cos(rad + PI - 0.75) * r * 0.55).toFloat(),
            y = center.y + (sin(rad + PI - 0.75) * r * 0.55).toFloat(),
        )
        drawPath(
            path = outlinePath,
            brush = Brush.linearGradient(
                colors = listOf(
                    beamColor.copy(alpha = 0.45f),
                    Color.Transparent,
                ),
                start = oppStart,
                end = oppEnd,
            ),
            style = Stroke(width = strokePx * 0.8f),
        )
    }
}

/**
 * Magic UI NumberTicker + Motion odometer-style per-digit rolling counter.
 * Each digit rolls independently up or down with tabular numerals (`tnum`) and zero layout jitter.
 */
@Composable
fun NumberTickerText(
    value: Int,
    suffix: String = "%",
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.ExtraBold,
    letterSpacing: TextUnit = (-1.4).sp,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val digits = value.toString()

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
    ) {
        digits.forEachIndexed { idx, ch ->
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(1)).togetherWith(fadeOut(tween(1)))
                    } else {
                        val up = targetState >= initialState
                        val dir = if (up) 1 else -1
                        (fadeIn(tween(170, easing = CraftMotion.EaseOutExpo)) +
                            slideInVertically(tween(210, easing = CraftMotion.EaseOutExpo)) { dir * it / 2 })
                            .togetherWith(
                                fadeOut(tween(120)) +
                                    slideOutVertically(tween(160, easing = CraftMotion.EaseOutQuart)) { -dir * it / 2 },
                            )
                    }
                },
                label = "number_ticker_digit_$idx",
            ) { digitChar ->
                Text(
                    text = digitChar.toString(),
                    color = color,
                    fontSize = fontSize,
                    fontWeight = fontWeight,
                    letterSpacing = letterSpacing,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
        if (suffix.isNotEmpty()) {
            Text(
                text = suffix,
                color = color.copy(alpha = 0.72f),
                fontSize = (fontSize.value * 0.54f).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 2.dp, bottom = (fontSize.value * 0.12f).dp),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Live radar-ripple beacon (replaces dead static dots on active monitoring/charging badges).
 */
@Composable
fun PulsingBeacon(
    color: Color,
    active: Boolean = true,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val pulseProgress = if (active && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "pulsing_beacon")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = CraftMotion.EaseOutQuart),
                repeatMode = RepeatMode.Restart,
            ),
            label = "beacon_ripple",
        ).value
    } else {
        0f
    }

    Box(
        modifier = modifier.size(size * 2f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val coreR = (size / 2f).toPx()
            if (active && !reducedMotion) {
                val rippleR = coreR + (center.x - coreR) * pulseProgress
                val rippleAlpha = (1f - pulseProgress).coerceIn(0f, 1f) * 0.55f
                drawCircle(
                    color = color.copy(alpha = rippleAlpha),
                    radius = rippleR,
                    center = center,
                )
            }
            drawCircle(
                color = color,
                radius = coreR,
                center = center,
            )
        }
    }
}

/**
 * Motion-inspired staggered spring entrance for screen sections and Bento cards.
 */
@Composable
fun StaggeredCraftItem(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            progress.snapTo(1f)
        } else {
            delay((index.coerceAtMost(6) * 42L))
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 320,
                    easing = CraftMotion.EaseOutExpo,
                ),
            )
        }
    }

    val p = progress.value
    Box(
        modifier = modifier.graphicsLayer {
            alpha = p
            translationY = (1f - p) * 26f
            val s = 0.965f + (0.035f * p)
            scaleX = s
            scaleY = s
        },
    ) {
        content()
    }
}

/**
 * Magic UI ShimmerButton — glossy tactile primary CTA with subtle diagonal specular light sweep,
 * physical press recoil, and crisp haptics (replaces stock Material 3 Button).
 */
@Composable
fun CraftShimmerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    accent: Color = LocalGlassPalette.current.accent,
) {
    val glass = LocalGlassPalette.current
    val reducedMotion = rememberReducedMotion()
    val shape = RoundedCornerShape(16.dp)

    val shimmerPhase = if (enabled && !loading && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "shimmer_button")
        transition.animateFloat(
            initialValue = -0.6f,
            targetValue = 1.6f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, delayMillis = 1200, easing = CraftMotion.EaseOutQuart),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmer_phase",
        ).value
    } else {
        -1f
    }

    val contentColor = if (glass.isDark) Color(0xFF041C10) else Color.White
    val topBg = accent
    val bottomBg = if (glass.isDark) Color(0xFF1EA847) else Color(0xFF0D823D)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.48f)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topBg, bottomBg)))
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.08f)),
                ),
                shape = shape,
            )
            .drawWithContent {
                drawContent()
                if (shimmerPhase in -0.5f..1.5f) {
                    val beamW = size.width * 0.36f
                    val startX = shimmerPhase * size.width - beamW
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                            start = Offset(startX, 0f),
                            end = Offset(startX + beamW, size.height),
                        ),
                    )
                }
            }
            .liquidPressable(
                onClick = onClick,
                enabled = enabled && !loading,
                pressedScale = 0.972f,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
                Spacer(Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.15).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Tactile shadcn/ui + Liquid Glass secondary/danger button with crisp hairline bevel
 * and spring press feel (replaces flat stock Material OutlinedButton).
 */
@Composable
fun CraftGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    accent: Color = LocalGlassPalette.current.ink,
    tintSurface: Color? = null,
    borderColor: Color? = null,
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(15.dp)
    val bg = tintSurface ?: if (glass.isDark) Color(0x18FFFFFF) else Color(0xCCFFFFFF)
    val rim = borderColor ?: glass.divider

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(bg)
            .border(0.85.dp, rim, shape)
            .liquidPressable(
                onClick = onClick,
                enabled = enabled && !loading,
                pressedScale = 0.972f,
            )
            .padding(horizontal = 14.dp, vertical = 12.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 1.9.dp,
                    color = accent,
                )
                Spacer(Modifier.width(7.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = text,
                color = accent,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Magic UI Bento-style tactile 2-column action tile with elevated circular icon badge.
 */
@Composable
fun BentoActionTile(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = LocalGlassPalette.current.accent,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(18.dp)

    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (glass.isDark) Color(0x1DFFFFFF) else Color(0xE6FFFFFF),
                        if (glass.isDark) Color(0x0EFFFFFF) else Color(0xB8F4F6FA),
                    ),
                ),
            )
            .border(
                width = 0.85.dp,
                color = accent.copy(alpha = if (glass.isDark) 0.28f else 0.22f),
                shape = shape,
            )
            .liquidPressable(
                onClick = onClick,
                enabled = enabled && !loading,
                pressedScale = 0.965f,
            )
            .padding(horizontal = 13.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accent.copy(alpha = if (glass.isDark) 0.18f else 0.12f))
                .border(0.75.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = accent,
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = glass.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = glass.inkSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Magic UI AnimatedBeam visualizer tailored for ChargeLink:
 * Displays This Device on the left and Peer Device(s) on the right connected by a live glowing
 * energy conduit where light pulses flow smoothly across when paired & charging/monitoring.
 */
@Composable
fun DeviceLinkBeamCard(
    localName: String,
    localLevel: Int,
    localCharging: Boolean,
    localReached: Boolean,
    paired: Boolean,
    peerCount: Int,
    peerSummary: String,
    peerIcon: ImageVector = Icons.Rounded.Devices,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val reducedMotion = rememberReducedMotion()
    val beamActive = paired && (localCharging || peerCount > 0)
    val beamColor = when {
        localReached -> glass.warning
        localCharging -> glass.accent
        paired -> glass.accent.copy(alpha = 0.85f)
        else -> glass.inkTertiary
    }

    val packetProgress = if (beamActive && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "device_link_beam")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (localCharging) 1700 else 2800,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "beam_packet",
        ).value
    } else {
        0.5f
    }

    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (glass.isDark) Color(0x20FFFFFF) else Color(0xDEFFFFFF),
                        if (glass.isDark) Color(0x0EFFFFFF) else Color(0xB8F2F5FA),
                    ),
                ),
            )
            .border(0.85.dp, glass.divider, shape)
            .magicBorderBeam(
                cornerRadius = 22.dp,
                beamColor = beamColor,
                strokeWidth = 1.4.dp,
                durationMillis = if (localReached) 2600 else 4400,
                active = localCharging || localReached,
            )
            .liquidPressable(onClick = onClick, pressedScale = 0.985f)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left node: This Device
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.width(82.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(beamColor.copy(alpha = if (glass.isDark) 0.18f else 0.12f))
                        .border(0.9.dp, beamColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (localCharging) Icons.Rounded.Bolt else Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = beamColor,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Text(
                    text = localName,
                    color = glass.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$localLevel%",
                    color = beamColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }

            // Center Animated Beam Conduit
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val yMid = size.height * 0.42f
                    val startX = 6.dp.toPx()
                    val endX = size.width - 6.dp.toPx()
                    val span = (endX - startX).coerceAtLeast(1f)

                    // Base track (dashed when unpaired, solid subtle line when paired)
                    drawLine(
                        color = if (paired) beamColor.copy(alpha = 0.25f) else glass.divider,
                        start = Offset(startX, yMid),
                        end = Offset(endX, yMid),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = if (!paired) PathEffect.dashPathEffect(floatArrayOf(10f, 10f)) else null,
                    )

                    if (beamActive) {
                        val packetX = startX + span * packetProgress
                        val tailLen = span * 0.34f
                        val tailStartX = (packetX - tailLen).coerceAtLeast(startX)
                        drawLine(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    beamColor.copy(alpha = 0.85f),
                                    Color.White,
                                ),
                                startX = tailStartX,
                                endX = packetX.coerceAtLeast(tailStartX + 1f),
                            ),
                            start = Offset(tailStartX, yMid),
                            end = Offset(packetX, yMid),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        // Glowing photon head
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.95f),
                                    beamColor.copy(alpha = 0.55f),
                                    Color.Transparent,
                                ),
                                center = Offset(packetX, yMid),
                                radius = 9.dp.toPx(),
                            ),
                            radius = 9.dp.toPx(),
                            center = Offset(packetX, yMid),
                        )
                    }

                    // Endpoint anchor dots
                    drawCircle(color = beamColor, radius = 3.dp.toPx(), center = Offset(startX, yMid))
                    drawCircle(
                        color = if (paired) beamColor else glass.inkTertiary,
                        radius = 3.dp.toPx(),
                        center = Offset(endX, yMid),
                    )
                }

                // Floating center node badge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .clip(CircleShape)
                        .background(if (glass.isDark) Color(0xFF141820) else Color.White)
                        .border(0.75.dp, beamColor.copy(alpha = 0.35f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PulsingBeacon(
                            color = beamColor,
                            active = beamActive,
                            size = 5.dp,
                        )
                        Text(
                            text = if (paired) {
                                if (localCharging) "SYNC" else "LINK"
                            } else {
                                "OFF"
                            },
                            color = beamColor,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                    }
                }
            }

            // Right node: Peer Devices
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.width(82.dp),
            ) {
                val peerAccent = if (paired && peerCount > 0) glass.accent else glass.inkSecondary
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(peerAccent.copy(alpha = if (glass.isDark) 0.16f else 0.10f))
                        .border(0.9.dp, peerAccent.copy(alpha = 0.38f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = peerIcon,
                        contentDescription = null,
                        tint = peerAccent,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Text(
                    text = peerSummary,
                    color = glass.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (paired) "${peerCount}x" else "—",
                    color = peerAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}
