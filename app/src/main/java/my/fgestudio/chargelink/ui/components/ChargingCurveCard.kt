package my.fgestudio.chargelink.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ChargeCurvePoint
import my.fgestudio.chargelink.ui.format.TelemetryFormatters
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

/**
 * Lightweight native Compose Canvas sparkline illustrating the live battery % curve
 * for the active charging session alongside the user's target cutoff line.
 */
@Composable
fun LiveChargingCurveSparkline(
    points: List<ChargeCurvePoint>,
    threshold: Int,
    modifier: Modifier = Modifier,
) {
    if (points.size < 2) return
    val glass = LocalGlassPalette.current
    val first = points.first()
    val latest = points.last()
    val reached = latest.level >= threshold
    val lineColor = if (reached) glass.warning else glass.accent
    val peakWatts = remember(points) { points.mapNotNull { it.powerWatts }.maxOrNull() }
    val deltaLevel = (latest.level - first.level).coerceAtLeast(0)
    val shape = RoundedCornerShape(14.dp)

    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }
    val description = stringResource(
        R.string.curve_accessibility_desc,
        first.level,
        latest.level,
        threshold,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (glass.isDark) Color(0x14FFFFFF) else Color(0x88FFFFFF))
            .border(0.75.dp, glass.divider, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.curve_title),
                color = glass.ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            val metaText = buildString {
                append("${first.level}% → ${latest.level}%")
                if (deltaLevel > 0) append(" (+$deltaLevel%)")
                if (peakWatts != null && peakWatts >= 1.0f) {
                    append(" · ")
                    append(TelemetryFormatters.formatWatts(peakWatts))
                }
            }
            Text(
                text = metaText,
                color = lineColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
        ) {
            val w = size.width
            val h = size.height
            if (w <= 8f || h <= 8f) return@Canvas

            val padV = 6.dp.toPx()
            val usableH = (h - padV * 2f).coerceAtLeast(1f)
            val minLevel = (points.minOf { it.level }.coerceAtMost(threshold) - 5).coerceIn(0, 90)
            val maxLevel = (points.maxOf { it.level }.coerceAtLeast(threshold) + 3).coerceIn(minLevel + 10, 100)
            val levelSpan = (maxLevel - minLevel).coerceAtLeast(1).toFloat()

            fun yForLevel(lvl: Int): Float {
                val frac = ((lvl - minLevel) / levelSpan).coerceIn(0f, 1f)
                return padV + usableH * (1f - frac)
            }

            // Horizontal dashed target threshold line
            val targetY = yForLevel(threshold)
            drawLine(
                color = glass.warning.copy(alpha = 0.55f),
                start = Offset(0f, targetY),
                end = Offset(w, targetY),
                strokeWidth = 1.1.dp.toPx(),
                pathEffect = dashEffect,
            )

            val t0 = points.first().timestampMs
            val tSpan = (points.last().timestampMs - t0).coerceAtLeast(1L).toFloat()

            linePath.reset()
            fillPath.reset()
            points.forEachIndexed { idx, pt ->
                val x = if (tSpan > 1f) {
                    ((pt.timestampMs - t0) / tSpan).coerceIn(0f, 1f) * w
                } else {
                    (idx.toFloat() / (points.size - 1).coerceAtLeast(1)) * w
                }
                val y = yForLevel(pt.level)
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
                if (idx == points.lastIndex) {
                    fillPath.lineTo(x, h)
                    fillPath.close()
                }
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = if (glass.isDark) 0.28f else 0.20f),
                        Color.Transparent,
                    ),
                ),
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(
                    width = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Luminous dot on the latest telemetry sample
            val lastY = yForLevel(latest.level)
            drawCircle(
                color = lineColor.copy(alpha = 0.28f),
                radius = 6.dp.toPx(),
                center = Offset(w, lastY),
            )
            drawCircle(
                color = lineColor,
                radius = 3.2.dp.toPx(),
                center = Offset(w, lastY),
            )
        }
    }
}
