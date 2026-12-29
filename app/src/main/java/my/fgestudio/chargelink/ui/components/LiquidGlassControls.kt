package my.fgestudio.chargelink.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import kotlin.math.roundToInt

/**
 * Tactile iOS 26-inspired Liquid Glass Toggle Switch with spring thumb gel-elongation
 * and crisp haptic detent — uses lambda IntOffset to avoid recomposition on thumb slide.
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
                    .offset { IntOffset((maxTravel.toPx() * thumbProgress).roundToInt(), 0) }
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
    val currentValue by rememberUpdatedState(value)
    val currentOnPreview by rememberUpdatedState(onValuePreview)
    val currentOnCommit by rememberUpdatedState(onValueCommit)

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
    val fillBrush = remember(glass, isRtl) {
        val gradColors = if (isRtl) {
            listOf(glass.energyStart, glass.energyMid, glass.energyEnd)
        } else {
            listOf(glass.energyEnd, glass.energyMid, glass.energyStart)
        }
        Brush.horizontalGradient(gradColors)
    }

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
                            dragStartValue = currentValue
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
                drawRoundRect(
                    brush = fillBrush,
                    topLeft = Offset(fillLeft, 0f),
                    size = Size(fillW, size.height),
                    cornerRadius = radius,
                )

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
            Box(
                modifier = Modifier
                    .offset {
                        val usablePx = (trackWidthPx - thumbHalfPx * 2f).coerceAtLeast(0f)
                        IntOffset((usablePx * smoothFraction).roundToInt(), 0)
                    }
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
 * Interactive sliding Liquid Glass segmented control with spring-gliding active lens
 * and TalkBack tab accessibility semantics.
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
            val offsetDp by animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 440f),
                label = "segment_offset",
            )
            val activeShape = RoundedCornerShape(11.dp)
            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetDp.roundToPx(), 0) }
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
                            .semantics {
                                role = Role.Tab
                                this.selected = isSelected
                            }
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
