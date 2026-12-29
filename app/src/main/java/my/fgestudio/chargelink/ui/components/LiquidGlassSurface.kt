package my.fgestudio.chargelink.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

/**
 * Ambient light-field HazeState sampled by scrollable glass cards (never self-sampling).
 */
val LocalAmbientHazeState = compositionLocalOf<HazeState?> { null }

/**
 * Foreground scrolling content HazeState sampled by floating chrome (top bar, toast, bottom dock).
 */
val LocalContentHazeState = compositionLocalOf<HazeState?> { null }

/**
 * Tactile spring-scale interaction modifier giving controls physical weight and crisp haptic detent.
 */
@Composable
fun Modifier.liquidPressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    pressedScale: Float = CraftMotion.PRESS_SCALE,
    haptic: Boolean = true,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reducedMotion) pressedScale else 1f,
        animationSpec = CraftMotion.tactileSpring(reducedMotion),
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
 * Architectural atmospheric backdrop with real Haze source registration.
 * Uses restrained, state-responsive hardware skylight (neutral titanium mist when idle,
 * soft emerald when charging, warm solar amber when threshold reached).
 */
@Composable
fun LiquidGlassBackground(
    charging: Boolean = false,
    reached: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassPalette.current
    val ambientHaze = rememberHazeState()
    val contentHaze = rememberHazeState()

    val stateLightColor by animateColorAsState(
        targetValue = when {
            reached -> Color(0xFFFF9F0A)
            charging -> glass.orbPrimary
            else -> glass.orbSecondary
        },
        animationSpec = tween(900),
        label = "skylight_state_color",
    )

    CompositionLocalProvider(
        LocalAmbientHazeState provides ambientHaze,
        LocalContentHazeState provides contentHaze,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(glass.backdrop),
        ) {
            // Layer 0: Calm architectural skylight + cached static DotPattern recorded by ambientHaze
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = ambientHaze),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas

                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(glass.backdropSecondary, glass.backdrop),
                        ),
                    )

                    val x1 = w * 0.24f
                    val y1 = h * 0.09f
                    val topAlpha = when {
                        reached -> if (glass.isDark) 0.28f else 0.22f
                        charging -> if (glass.isDark) 0.26f else 0.19f
                        else -> if (glass.isDark) 0.24f else 0.24f
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(stateLightColor.copy(alpha = topAlpha), Color.Transparent),
                            center = Offset(x1, y1),
                            radius = w * 0.96f,
                        ),
                        center = Offset(x1, y1),
                        radius = w * 0.96f,
                    )

                    val x2 = w * 0.82f
                    val y2 = h * 0.82f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glass.orbAccent.copy(alpha = if (glass.isDark) 0.34f else 0.44f),
                                Color.Transparent,
                            ),
                            center = Offset(x2, y2),
                            radius = w * 0.88f,
                        ),
                        center = Offset(x2, y2),
                        radius = w * 0.88f,
                    )
                }

                // Static architectural DotPattern cached once per (size, isDark) — zero redraw on stateLightColor animation
                val baseDotColor = if (glass.isDark) Color.White else glass.ink
                val maxDotAlpha = if (glass.isDark) 0.085f else 0.075f
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            val step = 22.dp.toPx()
                            val dotR = 1.05.dp.toPx()
                            val cx = w * 0.5f
                            val cy = h * 0.24f
                            val maxDist = (w * 0.85f).coerceAtLeast(1f)
                            val xs = ArrayList<Float>(480)
                            val ys = ArrayList<Float>(480)
                            val alphas = ArrayList<Float>(480)
                            if (w > 0f && h > 0f && step > 0f) {
                                var y = step * 0.5f
                                while (y < h * 0.72f) {
                                    var x = step * 0.5f
                                    while (x < w) {
                                        val dx = x - cx
                                        val dy = (y - cy) * 0.85f
                                        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                                        val falloff = (1f - (dist / maxDist)).coerceIn(0f, 1f)
                                        if (falloff > 0.08f) {
                                            xs.add(x)
                                            ys.add(y)
                                            alphas.add(maxDotAlpha * falloff * falloff)
                                        }
                                        x += step
                                    }
                                    y += step
                                }
                            }
                            onDrawBehind {
                                for (i in xs.indices) {
                                    drawCircle(
                                        color = baseDotColor.copy(alpha = alphas[i]),
                                        radius = dotR,
                                        center = Offset(xs[i], ys[i]),
                                    )
                                }
                            }
                        },
                )
            }
            content()
        }
    }
}

/**
 * Optical Liquid Glass container powered by Chris Banes's Haze real-time GPU backdrop blur,
 * micro-grain frost, and crisp 0.8dp silver specular bevel.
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
    val ambientHaze = LocalAmbientHazeState.current
    val shape = RoundedCornerShape(cornerRadius)

    val hazeStyle = remember(glass.isDark, strong) {
        HazeStyle(
            backgroundColor = glass.backdrop,
            tints = emptyList(),
            blurRadius = if (strong) 22.dp else 16.dp,
            noiseFactor = if (glass.isDark) 0.045f else 0.02f,
        )
    }

    val useLighterOverlay = ambientHaze != null
    val fillBrush = remember(glass, strong, useLighterOverlay) {
        val top = if (strong) glass.glassStrongTop else glass.glassFillTop
        val bottom = if (strong) glass.glassStrongBottom else glass.glassFillBottom
        val scale = if (useLighterOverlay) (if (glass.isDark) 0.82f else 0.72f) else 1f
        val minAlpha = if (glass.isDark) 0.48f else 0.45f
        Brush.verticalGradient(
            colors = listOf(
                top.copy(alpha = (top.alpha * scale).coerceIn(minAlpha, 0.95f)),
                bottom.copy(alpha = (bottom.alpha * scale).coerceIn(minAlpha, 0.95f)),
            ),
        )
    }
    val rimBrush = remember(glass) {
        Brush.linearGradient(
            colors = listOf(
                glass.glassBorderStart,
                glass.glassBorderMid,
                glass.glassBorderEnd,
            ),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (glass.isDark) 6.dp else 8.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.28f else 0.05f),
                spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.22f else 0.04f),
            )
            .clip(shape)
            .then(
                if (ambientHaze != null) {
                    Modifier.hazeEffect(state = ambientHaze, style = hazeStyle)
                } else {
                    Modifier
                },
            )
            .background(fillBrush)
            .border(width = 0.8.dp, brush = rimBrush, shape = shape),
    ) {
        // Subtle top specular hairline catchlight
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.9.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            glass.glassSheen,
                            glass.glassSheen.copy(alpha = 0.25f),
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
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.25).sp,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = glass.inkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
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
    pulseDot: Boolean = false,
    icon: ImageVector? = null,
) {
    val glass = LocalGlassPalette.current
    Surface(
        modifier = modifier,
        color = container,
        shape = CircleShape,
        border = BorderStroke(
            width = 0.75.dp,
            color = accent.copy(alpha = if (glass.isDark) 0.34f else 0.22f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (showDot) {
                PulsingBeacon(
                    color = accent,
                    active = pulseDot,
                    size = 5.5.dp,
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
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
