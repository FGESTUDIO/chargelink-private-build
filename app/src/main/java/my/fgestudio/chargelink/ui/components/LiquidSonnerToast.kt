package my.fgestudio.chargelink.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import kotlin.math.roundToInt

/**
 * Native Jetpack Compose Sonner-style tactile floating toast (inspired by emilkowalski/sonner):
 * - Floats above scroll content so notifications NEVER cause vertical layout shift
 * - Enters from scale(0.94) + translateY with CraftMotion.EaseOutExpo (never scale(0))
 * - Supports physical swipe-up-to-dismiss with rubber-band downward resistance and haptic confirm
 * - Displays an auto-dismiss countdown hairline scaled strictly in graphicsLayer (zero recomposition)
 */
@Composable
fun LiquidSonnerToast(
    message: String?,
    messageId: Int,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    autoDismissMs: Long = 4_500L,
) {
    val glass = LocalGlassPalette.current
    val contentHaze = LocalContentHazeState.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    val dismissThresholdPx = with(density) { 36.dp.toPx() }

    var lastText by remember { mutableStateOf("") }
    var lastIsError by remember { mutableStateOf(false) }
    if (message != null) {
        lastText = message
        lastIsError = isError
    }

    var dragging by remember { mutableStateOf(false) }
    var rawDragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = if (dragging) rawDragOffsetY else 0f,
        animationSpec = CraftMotion.tactileSpring(reducedMotion),
        label = "sonner_drag_y",
    )

    // Single race-free LaunchedEffect handles new messageId resets, drag pause/resume, and auto-dismiss
    val progress = remember { Animatable(1f) }
    var activeMessageId by remember { mutableIntStateOf(-1) }
    LaunchedEffect(messageId, message, isError, dragging) {
        if (messageId != activeMessageId) {
            activeMessageId = messageId
            rawDragOffsetY = 0f
            dragging = false
            progress.snapTo(1f)
        }
        if (message == null || isError) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (dragging) return@LaunchedEffect
        val remainingMs = (autoDismissMs * progress.value).toLong().coerceAtLeast(250L)
        progress.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = remainingMs.toInt(), easing = LinearEasing),
        )
        delay(60L)
        onDismiss()
    }

    val toastHazeStyle = remember(glass.isDark) {
        HazeStyle(
            backgroundColor = glass.backdrop,
            tints = emptyList(),
            blurRadius = 20.dp,
            noiseFactor = if (glass.isDark) 0.04f else 0.015f,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn(CraftMotion.enterSpec(reducedMotion)) +
                slideInVertically(CraftMotion.enterSpec(reducedMotion)) { -it / 2 } +
                scaleIn(
                    animationSpec = CraftMotion.enterSpec(reducedMotion),
                    initialScale = 0.94f,
                    transformOrigin = TransformOrigin(0.5f, 0f),
                ),
            exit = fadeOut(CraftMotion.exitSpec(reducedMotion)) +
                slideOutVertically(CraftMotion.exitSpec(reducedMotion)) { -it / 2 } +
                scaleOut(
                    animationSpec = CraftMotion.exitSpec(reducedMotion),
                    targetScale = 0.96f,
                    transformOrigin = TransformOrigin(0.5f, 0f),
                ),
        ) {
            val shape = RoundedCornerShape(18.dp)
            val accent = if (lastIsError) glass.danger else glass.accent
            val surfaceBrush = remember(glass.isDark, lastIsError) {
                if (glass.isDark) {
                    Brush.verticalGradient(
                        listOf(
                            if (lastIsError) Color(0xF228131A) else Color(0xF2121927),
                            if (lastIsError) Color(0xF61B0D12) else Color(0xF60C111C),
                        ),
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            if (lastIsError) Color(0xFAFFF5F5) else Color(0xFAFFFFFF),
                            if (lastIsError) Color(0xF7FEEAEA) else Color(0xF7F3F7FC),
                        ),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .offset { IntOffset(0, animatedOffsetY.roundToInt()) }
                    .shadow(
                        elevation = if (glass.isDark) 18.dp else 14.dp,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.45f else 0.14f),
                        spotColor = accent.copy(alpha = 0.18f),
                    )
                    .clip(shape)
                    .then(
                        if (contentHaze != null) {
                            Modifier.hazeEffect(state = contentHaze, style = toastHazeStyle)
                        } else {
                            Modifier
                        },
                    )
                    .background(surfaceBrush)
                    .border(
                        width = 0.9.dp,
                        color = accent.copy(alpha = if (glass.isDark) 0.45f else 0.35f),
                        shape = shape,
                    )
                    .pointerInput(messageId) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = true },
                            onDragEnd = {
                                val shouldDismiss = rawDragOffsetY <= -dismissThresholdPx
                                dragging = false
                                rawDragOffsetY = 0f
                                if (shouldDismiss) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDismiss()
                                }
                            },
                            onDragCancel = {
                                dragging = false
                                rawDragOffsetY = 0f
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val next = rawDragOffsetY + if (dragAmount > 0f && rawDragOffsetY >= 0f) {
                                    dragAmount * 0.22f
                                } else {
                                    dragAmount
                                }
                                rawDragOffsetY = next.coerceIn(-dismissThresholdPx * 2.6f, 22f)
                            },
                        )
                    },
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (lastIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = lastText,
                            color = glass.ink,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 18.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismiss()
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.common_cancel),
                                tint = glass.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    // GPU-layer scaled auto-dismiss hairline (zero recomposition per frame)
                    if (!lastIsError) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .graphicsLayer {
                                    scaleX = progress.value.coerceIn(0f, 1f)
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .background(accent.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
        }
    }
}
