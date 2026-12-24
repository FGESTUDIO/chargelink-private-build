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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import dev.chrisbanes.haze.rememberHazeState
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.ChargeSource
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
 * Completely eliminates purple/cyan AI-template neon blobs in favor of restrained,
 * state-responsive hardware skylight (neutral titanium mist when idle, soft emerald
 * when charging, warm solar amber when threshold reached).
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
 * micro-grain frost, and crisp 0.75dp silver specular bevel.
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
            // Leave Haze tints empty so our translucent gradient overlay controls frosted glass clarity without double-tinting.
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

/**
 * Tactile iOS 26-inspired Liquid Glass Toggle Switch with spring thumb gel-elongation
 * and crisp haptic detent — replaces generic stock Material Switch.
 */
@Composable
fun LiquidToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val glass = LocalGlassPalette.current
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val trackColor by animateColorAsState(
        targetValue = if (checked) glass.accent else glass.toggleOffTrack,
        animationSpec = tween(220),
        label = "liquid_toggle_track",
    )
    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "liquid_toggle_progress",
    )
    val thumbStretch by animateDpAsState(
        targetValue = if (pressed && enabled) 30.dp else 24.dp,
        animationSpec = spring(dampingRatio = 0.60f, stiffness = 500f),
        label = "liquid_toggle_stretch",
    )

    val trackWidth = 52.dp
    val trackHeight = 30.dp
    val padding = 3.dp
    val maxTravel = trackWidth - padding * 2 - thumbStretch

    Box(
        modifier = modifier
            .height(44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = { next ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(next)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = trackWidth, height = trackHeight)
                .clip(CircleShape)
                .background(trackColor)
                .border(
                    width = 0.75.dp,
                    color = if (checked) {
                        Color.White.copy(alpha = 0.25f)
                    } else {
                        glass.divider
                    },
                    shape = CircleShape,
                )
                .padding(padding),
        ) {
            Box(
                modifier = Modifier
                    .offset(x = maxTravel * thumbProgress)
                    .size(width = thumbStretch, height = 24.dp)
                    .shadow(
                        elevation = 4.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.26f),
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White, Color(0xFFF1F5F9)),
                        ),
                    )
                    .border(0.6.dp, Color.White, CircleShape),
            )
        }
    }
}

/**
 * Custom tactile Liquid Glass threshold slider (50%–100%) with glowing liquid fill,
 * milestone ticks, and an interactive magnifying glass lens thumb that pops up while dragging.
 */
@Composable
fun LiquidThresholdSlider(
    value: Int,
    onValuePreview: (Int) -> Unit,
    onValueCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    minValue: Int = 50,
    maxValue: Int = 100,
) {
    val glass = LocalGlassPalette.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentOnPreview by androidx.compose.runtime.rememberUpdatedState(onValuePreview)
    val currentOnCommit by androidx.compose.runtime.rememberUpdatedState(onValueCommit)

    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var dragStartValue by remember { mutableIntStateOf(value) }
    var dragFraction by remember { mutableFloatStateOf((value - minValue).toFloat() / (maxValue - minValue)) }
    var lastHapticValue by remember { mutableIntStateOf(value) }

    val activeFraction = if (dragging) {
        dragFraction.coerceIn(0f, 1f)
    } else {
        ((value - minValue).toFloat() / (maxValue - minValue)).coerceIn(0f, 1f)
    }
    val smoothFraction by animateFloatAsState(
        targetValue = activeFraction,
        animationSpec = if (dragging) {
            spring(dampingRatio = 0.9f, stiffness = 1200f)
        } else {
            spring(dampingRatio = 0.76f, stiffness = 420f)
        },
        label = "slider_fraction",
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.20f else 1.0f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 420f),
        label = "slider_thumb_scale",
    )

    fun fractionToInt(frac: Float): Int =
        (minValue + (frac.coerceIn(0f, 1f) * (maxValue - minValue)).roundToInt())
            .coerceIn(minValue, maxValue)

    fun rawXToFraction(rawX: Float, thumbHalfPx: Float): Float {
        val logicalX = if (isRtl) trackWidthPx - rawX else rawX
        val usable = (trackWidthPx - thumbHalfPx * 2f).coerceAtLeast(1f)
        return ((logicalX - thumbHalfPx) / usable).coerceIn(0f, 1f)
    }

    fun emitPreview(frac: Float) {
        val clamped = frac.coerceIn(0f, 1f)
        dragFraction = clamped
        val next = fractionToInt(clamped)
        if (next != lastHapticValue) {
            if (next % 5 == 0) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            lastHapticValue = next
            currentOnPreview(next)
        }
    }

    val thumbWidthDp = 34.dp
    val thumbHeightDp = 24.dp
    val thumbHalfPx = with(density) { (thumbWidthDp / 2).toPx() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value.toFloat(),
                        range = minValue.toFloat()..maxValue.toFloat(),
                        steps = (maxValue - minValue - 1).coerceAtLeast(0),
                    )
                    setProgress { target ->
                        val next = target.roundToInt().coerceIn(minValue, maxValue)
                        currentOnPreview(next)
                        currentOnCommit(next)
                        true
                    }
                }
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(minValue, maxValue, isRtl) {
                    detectTapGestures { offset ->
                        val next = fractionToInt(rawXToFraction(offset.x, thumbHalfPx))
                        lastHapticValue = next
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnPreview(next)
                        currentOnCommit(next)
                    }
                }
                .pointerInput(minValue, maxValue, isRtl) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragStartValue = value
                            dragging = true
                            emitPreview(rawXToFraction(offset.x, thumbHalfPx))
                        },
                        onDragEnd = {
                            dragging = false
                            currentOnCommit(fractionToInt(dragFraction))
                        },
                        onDragCancel = {
                            dragging = false
                            currentOnPreview(dragStartValue)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            emitPreview(rawXToFraction(change.position.x, thumbHalfPx))
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Recessed glass capsule track + glowing energy fill + aligned milestone notches
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp),
            ) {
                if (size.width < 12f || size.height <= 0f) return@Canvas
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = glass.sliderTrack,
                    size = size,
                    cornerRadius = radius,
                )

                val usable = (size.width - thumbHalfPx * 2f).coerceAtLeast(1f)
                val centerLogicalX = thumbHalfPx + usable * smoothFraction
                val fillW = centerLogicalX.coerceIn(size.height, size.width)
                val fillLeft = if (isRtl) size.width - fillW else 0f
                val gradColors = if (isRtl) {
                    listOf(glass.energyStart, glass.energyMid, glass.energyEnd)
                } else {
                    listOf(glass.energyEnd, glass.energyMid, glass.energyStart)
                }
                drawRoundRect(
                    brush = Brush.horizontalGradient(gradColors),
                    topLeft = Offset(fillLeft, 0f),
                    size = Size(fillW, size.height),
                    cornerRadius = radius,
                )

                // Subtle 80/85/90/95% milestone detents aligned exactly with thumb centers
                listOf(80, 85, 90, 95).forEach { mark ->
                    val frac = (mark - minValue).toFloat() / (maxValue - minValue)
                    val markLogicalX = thumbHalfPx + usable * frac
                    val drawX = if (isRtl) size.width - markLogicalX else markLogicalX
                    drawCircle(
                        color = if (markLogicalX <= fillW) {
                            Color.White.copy(alpha = 0.55f)
                        } else {
                            glass.inkTertiary.copy(alpha = 0.45f)
                        },
                        radius = 1.8.dp.toPx(),
                        center = Offset(drawX, size.height / 2f),
                    )
                }
            }

            // Magnifying Liquid Glass capsule thumb
            val usablePx = (trackWidthPx - thumbHalfPx * 2f).coerceAtLeast(0f)
            val thumbOffsetX = (usablePx * smoothFraction).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetX, 0) }
                    .size(width = thumbWidthDp, height = thumbHeightDp)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .shadow(
                        elevation = if (dragging) 10.dp else 5.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.45f else 0.14f),
                    )
                    .clip(CircleShape)
                    .background(
                        if (dragging) {
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (glass.isDark) 0.88f else 0.96f),
                                    Color.White.copy(alpha = if (glass.isDark) 0.52f else 0.78f),
                                ),
                            )
                        } else {
                            Brush.verticalGradient(listOf(Color.White, Color(0xFFEDF2F7)))
                        },
                    )
                    .border(
                        width = if (dragging) 1.2.dp else 0.8.dp,
                        color = if (dragging) glass.accent.copy(alpha = 0.85f) else Color.White,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 12.dp, height = 3.dp)
                        .background(
                            color = glass.accent.copy(alpha = if (dragging) 0.9f else 0.45f),
                            shape = CircleShape,
                        ),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("50%", color = glass.inkSecondary, fontSize = 11.sp, style = TextStyle(fontFeatureSettings = "tnum"))
            Text("75%", color = glass.inkSecondary, fontSize = 11.sp, style = TextStyle(fontFeatureSettings = "tnum"))
            Text("100%", color = glass.inkSecondary, fontSize = 11.sp, style = TextStyle(fontFeatureSettings = "tnum"))
        }
    }
}

/**
 * Floating Liquid Glass bottom navigation dock powered by:
 * 1) Real-time Chris Banes Haze GPU backdrop blur sampling live scrolling content underneath,
 * 2) Android 13+ AGSL SDF optical refraction & interactive touch glow shader,
 * 3) Both tap AND smooth horizontal finger-drag scrubbing with elastic gel lens stretch + haptics.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun LiquidGlassDock(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val contentHaze = LocalContentHazeState.current
    val haptics = LocalHapticFeedback.current
    val items = listOf(
        Triple(0, stringResource(R.string.nav_home), Icons.Rounded.Home),
        Triple(1, stringResource(R.string.nav_devices), Icons.Rounded.Devices),
        Triple(2, stringResource(R.string.nav_settings), Icons.Rounded.Tune),
    )

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dockHazeStyle = remember(glass.isDark) {
        HazeStyle(
            backgroundColor = glass.backdrop,
            tints = emptyList(),
            blurRadius = 22.dp,
            noiseFactor = if (glass.isDark) 0.045f else 0.02f,
        )
    }
    val clampedSelected = selectedTab.coerceIn(0, items.lastIndex)
    val currentSelectedTab by androidx.compose.runtime.rememberUpdatedState(selectedTab)
    val currentOnSelect by androidx.compose.runtime.rememberUpdatedState(onSelect)

    var dockWidthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var dragIndexFloat by remember { mutableFloatStateOf(clampedSelected.toFloat()) }
    var lastDetentTab by remember { mutableIntStateOf(clampedSelected) }
    var touchOffset by remember { mutableStateOf(Offset.Unspecified) }

    val activeLensFloat = if (dragging) {
        dragIndexFloat.coerceIn(0f, items.lastIndex.toFloat())
    } else {
        clampedSelected.toFloat()
    }
    val smoothLensFloat by animateFloatAsState(
        targetValue = activeLensFloat,
        animationSpec = if (dragging) {
            spring(dampingRatio = 0.85f, stiffness = 900f)
        } else {
            spring(dampingRatio = 0.68f, stiffness = 360f)
        },
        label = "dock_lens_float",
    )
    val lensScaleX by animateFloatAsState(
        targetValue = if (dragging) 1.07f else 1.0f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "dock_lens_stretch_x",
    )
    val lensScaleY by animateFloatAsState(
        targetValue = if (dragging) 0.94f else 1.0f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "dock_lens_stretch_y",
    )
    val touchGlowStrength by animateFloatAsState(
        targetValue = if (dragging) 0.85f else 0f,
        animationSpec = tween(180),
        label = "dock_touch_glow",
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
                .widthIn(max = 372.dp)
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .shadow(
                    elevation = if (glass.isDark) 22.dp else 16.dp,
                    shape = dockShape,
                    ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.55f else 0.12f),
                    spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.35f else 0.08f),
                )
                .clip(dockShape)
                .onSizeChanged { dockWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(items.size, isRtl) {
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            dragging = true
                            touchOffset = start
                            val logicalX = if (isRtl) dockWidthPx - start.x else start.x
                            val tabSpan = dockWidthPx / items.size
                            val idxFloat = ((logicalX / tabSpan) - 0.5f).coerceIn(0f, items.lastIndex.toFloat())
                            dragIndexFloat = idxFloat
                            lastDetentTab = idxFloat.roundToInt().coerceIn(0, items.lastIndex)
                        },
                        onDragEnd = {
                            dragging = false
                            val target = dragIndexFloat.roundToInt().coerceIn(0, items.lastIndex)
                            if (target != currentSelectedTab) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelect(target)
                            }
                        },
                        onDragCancel = {
                            dragging = false
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            touchOffset = change.position
                            val logicalX = if (isRtl) dockWidthPx - change.position.x else change.position.x
                            val tabSpan = dockWidthPx / items.size
                            val idxFloat = ((logicalX / tabSpan) - 0.5f).coerceIn(0f, items.lastIndex.toFloat())
                            dragIndexFloat = idxFloat
                            val nearest = idxFloat.roundToInt().coerceIn(0, items.lastIndex)
                            if (nearest != lastDetentTab) {
                                lastDetentTab = nearest
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelect(nearest)
                            }
                        },
                    )
                },
        ) {
            // Dedicated optical glass substrate: AGSL RenderEffect wraps Haze backdrop blur so real scrolling content
            // refracts smoothly, while border and foreground text/icons sit outside to remain razor-sharp.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .liquidOpticalRefraction(
                        cornerRadius = 32.dp,
                        bezelWidth = 14.dp,
                        refractionStrength = 3.6f,
                        dispersion = 0.85f,
                        specularStrength = if (glass.isDark) 0.24f else 0.16f,
                        touchPosition = { touchOffset },
                        touchStrength = { touchGlowStrength },
                    )
                    .then(
                        if (contentHaze != null) {
                            Modifier.hazeEffect(state = contentHaze, style = dockHazeStyle)
                        } else {
                            Modifier
                        },
                    )
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                glass.dockFillTop.copy(alpha = if (contentHaze != null) 0.66f else glass.dockFillTop.alpha),
                                glass.dockFillBottom.copy(alpha = if (contentHaze != null) 0.74f else glass.dockFillBottom.alpha),
                            ),
                        ),
                    ),
            )

            // Unrefracted crisp hairline rim outside AGSL RenderEffect
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(
                        width = 0.9.dp,
                        brush = Brush.linearGradient(
                            listOf(glass.glassBorderStart, glass.dockBorder, glass.glassBorderEnd),
                        ),
                        shape = dockShape,
                    ),
            )

            // Crisp specular top catchlight
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.9.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, glass.glassSheen, Color.Transparent),
                        ),
                    ),
            )

            val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
            val dockHeight = (60f * (1f + (fontScale - 1f) * 0.45f)).dp
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dockHeight)
                    .padding(5.dp),
            ) {
                val tabWidth = maxWidth / items.size

                // Elastic gliding Liquid Glass lens pill
                Box(
                    modifier = Modifier
                        .offset(x = tabWidth * smoothLensFloat)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = lensScaleX
                            scaleY = lensScaleY
                        }
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(listOf(glass.dockLensTop, glass.dockLensBottom)),
                        )
                        .border(
                            width = 0.85.dp,
                            brush = Brush.verticalGradient(
                                listOf(glass.dockLensBorder, glass.dockLensBorder.copy(alpha = 0.30f)),
                            ),
                            shape = CircleShape,
                        ),
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val visualActive = smoothLensFloat.roundToInt().coerceIn(0, items.lastIndex)
                    items.forEach { (index, label, icon) ->
                        val isSelected = visualActive == index
                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) glass.accent else glass.inkSecondary,
                            animationSpec = tween(160),
                            label = "dock_item_color",
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.09f else 0.95f,
                            animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
                            label = "dock_icon_scale",
                        )
                        val interactionSource = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .semantics {
                                    role = Role.Tab
                                    selected = isSelected
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = {
                                        if (selectedTab != index) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelect(index)
                                        }
                                    },
                                )
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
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
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(shape)
            .background(glass.chipFill)
            .border(0.75.dp, glass.divider, shape)
            .padding(3.dp),
    ) {
        val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
        val barHeight = (34f * (1f + (fontScale - 1f) * 0.55f)).dp
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight),
        ) {
            val itemWidth = maxWidth / options.size.coerceAtLeast(1)
            val offset by animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 440f),
                label = "segment_offset",
            )
            val activeShape = RoundedCornerShape(11.dp)
            Box(
                modifier = Modifier
                    .offset(x = offset)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = if (glass.isDark) 2.dp else 3.dp,
                        shape = activeShape,
                        ambientColor = Color.Black.copy(alpha = 0.14f),
                    )
                    .clip(activeShape)
                    .background(
                        Brush.verticalGradient(listOf(glass.dockLensTop, glass.dockLensBottom)),
                    )
                    .border(
                        width = 0.75.dp,
                        color = glass.accent.copy(alpha = if (glass.isDark) 0.40f else 0.28f),
                        shape = activeShape,
                    ),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) glass.accent else glass.inkSecondary,
                        animationSpec = tween(160),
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
                            )
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = textColor,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }
    }
}

/**
 * v2.2.0 Flagship Precision Watch-Bezel Hardware Instrument Hero:
 * - Magic UI BorderBeam luminous perimeter light comet
 * - Centered 186dp dial with 60 micro-engraved radial ticks + crystal liquid wave core
 * - Magic UI NumberTicker per-digit rolling odometer percentage (46sp, zero jitter)
 * - 3-column shadcn/Bento telemetry strip (Target / Reminder / Temp or Remaining)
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

    val circlePath = remember { Path() }
    val fluidPath = remember { Path() }

    val containerMod = Modifier
        .fillMaxWidth()
        .shadow(
            elevation = if (glass.isDark) 18.dp else 14.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.48f else 0.08f),
            spotColor = (if (reached) glass.warning else glass.energyMid).copy(alpha = 0.18f),
        )
        .clip(shape)
        .then(if (onTapRing != null) Modifier.liquidPressable(onClick = onTapRing, pressedScale = 0.985f) else Modifier)

    Box(modifier = containerMod) {
        // Dedicated optical glass substrate layer: AGSL wraps Haze blur so real backdrop refracts while typography & border stay sharp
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
        // Unrefracted crisp hairline border + Magic UI BorderBeam active only while charging or reached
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
        // Atmospheric center halo directly behind the watch-bezel dial (reads pulseAlphaState in draw phase only)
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

        // Specular upper bezel catchlight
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
            // Top Instrument Status Bar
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
                    text = if (monitoring) {
                        stringResource(R.string.home_monitor_on)
                    } else {
                        stringResource(R.string.home_monitor_off)
                    },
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

            // Centerpiece 186dp Watch-Bezel Precision Dial (zero-recomposition draw phase)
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
                    val tickCount = 60
                    val activeTicks = (animatedProgress * tickCount).roundToInt()
                    val targetTick = (animatedTarget * tickCount).roundToInt()

                    // 60 micro-engraved precision watch-bezel ticks
                    for (i in 0 until tickCount) {
                        val isMajor = i % 5 == 0
                        val tickLen = if (isMajor) 7.5.dp.toPx() else 4.2.dp.toPx()
                        val angleRad = ((-90.0 + i * (360.0 / tickCount)) * PI / 180.0)
                        val cosA = cos(angleRad).toFloat()
                        val sinA = sin(angleRad).toFloat()
                        val start = Offset(center.x + (tickOuterR - tickLen) * cosA, center.y + (tickOuterR - tickLen) * sinA)
                        val end = Offset(center.x + tickOuterR * cosA, center.y + tickOuterR * sinA)
                        val isTargetTick = i == targetTick % tickCount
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
                                isTargetTick -> 2.4.dp.toPx()
                                isMajor -> 1.6.dp.toPx()
                                else -> 1.0.dp.toPx()
                            },
                            cap = StrokeCap.Round,
                        )
                    }

                    val strokePx = 8.5.dp.toPx()
                    val inset = 17.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = Offset(inset, inset)
                    val innerRadius = (arcSize.width / 2f) - strokePx * 0.85f

                    // Translucent liquid crystal fluid core clipped to inner dial circle (cached Path reuse)
                    if (innerRadius > 10f) {
                        circlePath.reset()
                        circlePath.addOval(
                            androidx.compose.ui.geometry.Rect(
                                center = center,
                                radius = innerRadius,
                            ),
                        )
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

                    // Recessed inner ring track
                    drawArc(
                        color = glass.ringTrack,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    // Active energy sweep arc
                    val sweep = (360f * animatedProgress).coerceAtLeast(if (battery.level > 0) 6f else 0f)
                    val arcBrush = if (reached) {
                        Brush.sweepGradient(listOf(Color(0xFFFFD580), glass.warning, glass.energyMid))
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

                    // Orbiting charge photon bead while plugged in (high contrast in both Dark & Light modes)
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

                    // Precision target threshold jewel marker on perimeter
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

                // Giant Centered NumberTicker Odometer Core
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

            // Live State Subtitle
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

            // 3-Column Bento Telemetry Strip (360dp-safe compact labels)
            val tempText = battery.temperatureC?.let {
                String.format(Locale.US, "%.1f°C", it)
            } ?: "—"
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
