package my.fgestudio.chargelink.ui.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SweepGradient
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
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

/**
 * Magic UI BorderBeam (zero-allocation GPU sweep-gradient perimeter beam).
 * Pre-allocates the native SweepGradient, Paint, and Matrix inside drawWithCache and reads
 * the animated rotation angle strictly in the draw phase (zero recompositions & zero per-frame allocations).
 * Automatically pauses when OS Reduced Motion is enabled or [active] is false.
 */
@Composable
fun Modifier.magicBorderBeam(
    cornerRadius: Dp = 24.dp,
    beamColor: Color,
    trailColor: Color = beamColor.copy(alpha = 0.25f),
    strokeWidth: Dp = 1.6.dp,
    durationMillis: Int = 4200,
    active: Boolean = true,
): Modifier {
    val glass = LocalGlassPalette.current
    val reducedMotion = rememberReducedMotion()
    if (!active || reducedMotion) return this

    val transition = rememberInfiniteTransition(label = "magic_border_beam")
    val angleState: State<Float> = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "beam_angle",
    )

    val tipColor = if (glass.isDark) Color.White.copy(alpha = 0.90f) else beamColor

    return this.drawWithCache {
        val strokePx = strokeWidth.toPx()
        val halfStroke = strokePx / 2f
        val radiusPx = cornerRadius.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f

        val colors = intArrayOf(
            Color.Transparent.toArgb(),
            Color.Transparent.toArgb(),
            trailColor.toArgb(),
            beamColor.toArgb(),
            tipColor.toArgb(),
            Color.Transparent.toArgb(),
            Color.Transparent.toArgb(),
            beamColor.copy(alpha = 0.42f).toArgb(),
            Color.Transparent.toArgb(),
        )
        val stops = floatArrayOf(
            0.00f,
            0.18f,
            0.30f,
            0.40f,
            0.44f,
            0.47f,
            0.84f,
            0.93f,
            1.00f,
        )
        val shader = SweepGradient(cx, cy, colors, stops)
        val matrix = Matrix()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokePx
            this.shader = shader
        }

        onDrawWithContent {
            drawContent()
            if (size.width <= strokePx || size.height <= strokePx) return@onDrawWithContent
            matrix.setRotate(angleState.value, cx, cy)
            shader.setLocalMatrix(matrix)
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRoundRect(
                    halfStroke,
                    halfStroke,
                    size.width - halfStroke,
                    size.height - halfStroke,
                    radiusPx,
                    radiusPx,
                    paint,
                )
            }
        }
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
 * Live radar-ripple beacon with deferred draw-phase state reads (zero per-frame recomposition).
 * Displays a crisp static dot when [active] is false or Reduced Motion is enabled.
 */
@Composable
fun PulsingBeacon(
    color: Color,
    active: Boolean = true,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val animateRipple = active && !reducedMotion
    val pulseState: State<Float>? = if (animateRipple) {
        val transition = rememberInfiniteTransition(label = "pulsing_beacon")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = CraftMotion.EaseOutQuart),
                repeatMode = RepeatMode.Restart,
            ),
            label = "beacon_ripple",
        )
    } else {
        null
    }

    Box(
        modifier = modifier.size(size * 2f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val coreR = (size / 2f).toPx()
            val p = pulseState?.value
            if (p != null) {
                val rippleR = coreR + (center.x - coreR) * p
                val rippleAlpha = (1f - p).coerceIn(0f, 1f) * 0.55f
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
 * Pass [animate] = false for already-visited tabs so tab bouncing stays instantaneous.
 */
@Composable
fun StaggeredCraftItem(
    index: Int,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val skipAnimation = !animate || reducedMotion
    val progress = remember { Animatable(if (skipAnimation) 1f else 0f) }

    LaunchedEffect(skipAnimation) {
        if (skipAnimation) {
            progress.snapTo(1f)
        } else if (progress.value < 1f) {
            delay((index.coerceAtMost(6) * 42L))
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 300,
                    easing = CraftMotion.EaseOutExpo,
                ),
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            alpha = p
            translationY = (1f - p) * 24f
            val s = 0.968f + (0.032f * p)
            scaleX = s
            scaleY = s
        },
    ) {
        content()
    }
}

/**
 * Magic UI ShimmerButton — glossy tactile primary CTA with optional diagonal specular light sweep,
 * deferred draw-phase shimmer read (zero recomposition per frame), WCAG AA contrast in both themes,
 * and crisp haptic press recoil (replaces stock Material 3 Button).
 */
@Composable
fun CraftShimmerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    shimmer: Boolean = true,
    accent: Color = LocalGlassPalette.current.accent,
) {
    val glass = LocalGlassPalette.current
    val reducedMotion = rememberReducedMotion()
    val shape = RoundedCornerShape(16.dp)

    val shimmerState: State<Float>? = if (shimmer && enabled && !loading && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "shimmer_button")
        transition.animateFloat(
            initialValue = -0.6f,
            targetValue = 1.6f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, delayMillis = 1600, easing = CraftMotion.EaseOutQuart),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmer_phase",
        )
    } else {
        null
    }

    val contentColor = if (glass.isDark) Color(0xFF041C10) else Color.White
    val topBg = accent
    val bottomBg = remember(accent, glass.isDark) {
        val factor = if (glass.isDark) 0.78f else 0.76f
        Color(
            red = (accent.red * factor).coerceIn(0f, 1f),
            green = (accent.green * factor).coerceIn(0f, 1f),
            blue = (accent.blue * factor).coerceIn(0f, 1f),
            alpha = accent.alpha,
        )
    }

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
                val phase = shimmerState?.value ?: return@drawWithContent
                if (phase in -0.5f..1.5f) {
                    val beamW = size.width * 0.36f
                    val startX = phase * size.width - beamW
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.26f),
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
            .padding(horizontal = 16.dp, vertical = 13.5.dp),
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
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.15).sp,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Tactile shadcn/ui + Liquid Glass secondary/danger button with crisp hairline bevel
 * and spring press feel (replaces flat stock Material OutlinedButton / TextButton).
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
    val bg = tintSurface ?: if (glass.isDark) Color(0x99171C27) else Color(0xDBFFFFFF)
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
            .padding(horizontal = 14.dp, vertical = 12.dp),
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
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Magic UI Bento-style tactile 2-column action tile with elevated icon badge and 2-line wrap support.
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
                        if (glass.isDark) Color(0xA6171D29) else Color(0xECFFFFFF),
                        if (glass.isDark) Color(0xBF10151F) else Color(0xC9F3F6FA),
                    ),
                ),
            )
            .border(
                width = 0.85.dp,
                color = accent.copy(alpha = if (glass.isDark) 0.30f else 0.24f),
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
                lineHeight = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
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
 * energy conduit. Animates photon pulses ONLY while charging/reached to stay serene and battery-efficient
 * while unplugged, and defers all animation reads into Canvas (zero recomposition per frame).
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
    val animateBeam = paired && (localCharging || localReached)
    val beamColor = when {
        localReached -> glass.warning
        localCharging -> glass.accent
        paired -> glass.accent
        else -> glass.inkSecondary
    }
    val badgeTextColor = when {
        localReached -> glass.warning
        paired -> glass.accent
        else -> glass.inkSecondary
    }

    val packetState: State<Float>? = if (animateBeam && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "device_link_beam")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (localReached) 1500 else 1900,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "beam_packet",
        )
    } else {
        null
    }

    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (glass.isDark) glass.glassFillTop else Color(0xE6FFFFFF),
                        if (glass.isDark) glass.glassFillBottom else Color(0xC7F2F5FA),
                    ),
                ),
            )
            .border(0.85.dp, glass.divider, shape)
            .magicBorderBeam(
                cornerRadius = 22.dp,
                beamColor = beamColor,
                strokeWidth = 1.4.dp,
                durationMillis = if (localReached) 2600 else 4400,
                active = animateBeam,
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

            // Center Animated Beam Conduit (state read strictly inside Canvas draw phase)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp),
                contentAlignment = Alignment.Center,
            ) {
                val photonCore = if (glass.isDark) Color.White else beamColor
                val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 10f)) }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val yMid = size.height * 0.40f
                    val startX = 6.dp.toPx()
                    val endX = size.width - 6.dp.toPx()
                    val span = (endX - startX).coerceAtLeast(1f)

                    drawLine(
                        color = if (paired) beamColor.copy(alpha = 0.30f) else glass.divider,
                        start = Offset(startX, yMid),
                        end = Offset(endX, yMid),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = if (!paired) dashEffect else null,
                    )

                    val progress = packetState?.value
                    if (progress != null) {
                        val packetX = startX + span * progress
                        val tailLen = span * 0.34f
                        val tailStartX = (packetX - tailLen).coerceAtLeast(startX)
                        drawLine(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    beamColor.copy(alpha = 0.85f),
                                    photonCore,
                                ),
                                startX = tailStartX,
                                endX = packetX.coerceAtLeast(tailStartX + 1f),
                            ),
                            start = Offset(tailStartX, yMid),
                            end = Offset(packetX, yMid),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    photonCore.copy(alpha = 0.95f),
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

                    drawCircle(color = beamColor, radius = 3.dp.toPx(), center = Offset(startX, yMid))
                    drawCircle(
                        color = if (paired) beamColor else glass.inkSecondary,
                        radius = 3.dp.toPx(),
                        center = Offset(endX, yMid),
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .clip(CircleShape)
                        .background(if (glass.isDark) Color(0xFF141820) else Color.White)
                        .border(0.75.dp, badgeTextColor.copy(alpha = 0.38f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 2.5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PulsingBeacon(
                            color = badgeTextColor,
                            active = animateBeam,
                            size = 5.dp,
                        )
                        Text(
                            text = if (paired) {
                                if (localCharging) "SYNC" else "LINK"
                            } else {
                                "OFF"
                            },
                            color = badgeTextColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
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
