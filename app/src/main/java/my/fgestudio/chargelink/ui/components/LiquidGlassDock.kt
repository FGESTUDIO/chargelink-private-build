package my.fgestudio.chargelink.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import kotlin.math.roundToInt

/**
 * Floating Liquid Glass bottom navigation dock powered by:
 * 1) Real-time Chris Banes Haze GPU backdrop blur sampling live scrolling content underneath,
 * 2) Android 13+ AGSL SDF optical refraction & interactive touch glow shader,
 * 3) Both tap AND smooth horizontal finger-drag scrubbing with elastic gel lens stretch + haptics.
 */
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
    val currentSelectedTab by rememberUpdatedState(selectedTab)
    val currentOnSelect by rememberUpdatedState(onSelect)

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

                // Elastic gliding Liquid Glass lens pill (lambda IntOffset avoids recomposition during glide)
                Box(
                    modifier = Modifier
                        .offset { IntOffset((tabWidth.toPx() * smoothLensFloat).roundToInt(), 0) }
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
