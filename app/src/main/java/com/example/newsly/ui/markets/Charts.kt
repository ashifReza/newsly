package com.example.newsly.ui.markets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.newsly.data.markets.PricePoint
import com.example.newsly.ui.theme.Newsly
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Up / down colours: status good and critical, always shown with ▲/▼ and a figure, never colour alone. */
object MarketColors {
    val upLine = Color(0xFF0CA30C)
    val downLine = Color(0xFFD03B3B)

    @Composable
    fun upText() = if (Newsly.colors.isDark) Color(0xFF0CA30C) else Color(0xFF006300)

    @Composable
    fun downText() = if (Newsly.colors.isDark) Color(0xFFE5605F) else Color(0xFFB42F2F)
}

/** A tiny single-series line for list rows: 2px, no axes, coloured by the day's direction. */
@Composable
fun Sparkline(points: List<PricePoint>, up: Boolean, modifier: Modifier = Modifier, baseline: Double? = null) {
    val line = if (up) MarketColors.upLine else MarketColors.downLine
    val grid = Newsly.colors.line
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val values = points.map { it.value }
        // Scaled to the line itself; a previous close far outside it would flatten the line.
        val min = values.min()
        val max = values.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = (size.height - 2f - ((v - min) / span * (size.height - 4f))).toFloat()
        baseline?.takeIf { it in min..max }?.let {
            // Previous close as a faint hairline, so above/below reads at a glance.
            drawLine(grid, Offset(0f, y(it)), Offset(size.width, y(it)), strokeWidth = 1f)
        }
        val path = Path()
        points.forEachIndexed { i, p ->
            val x = i / (points.size - 1f) * size.width
            if (i == 0) path.moveTo(x, y(p.value)) else path.lineTo(x, y(p.value))
        }
        drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * The detail chart: one series, 2px line over a 10% wash, three hairline gridlines with
 * clean labels, an end dot ringed in the surface colour, and a touch crosshair with a
 * tooltip (value and time) while the finger is down.
 */
@Composable
fun PriceChart(
    points: List<PricePoint>,
    up: Boolean,
    zone: ZoneId,
    intraday: Boolean,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
) {
    val c = Newsly.colors
    val line = if (up) MarketColors.upLine else MarketColors.downLine
    var touchX by remember { mutableStateOf<Float?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelSmall
    val timeFormat = remember(intraday) {
        DateTimeFormatter.ofPattern(if (intraday) "EEE h:mm a" else "d MMM yyyy", Locale.getDefault())
    }
    if (points.size < 2) {
        Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
            Text("No chart data", style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        return
    }
    val values = points.map { it.value }
    val min = values.min()
    val max = values.max()
    val ticks = remember(min, max) { niceTicks(min, max) }
    val lo = minOf(min, ticks.first())
    val hi = maxOf(max, ticks.last())
    val span = (hi - lo).takeIf { it > 0 } ?: 1.0
    val axisWidth = with(density) { 52.dp.toPx() }
    val first = points.first()
    val last = points.last()

    Box(
        modifier
            .onSizeChanged { boxSize = it }
            .semantics {
                contentDescription = "Price chart from ${format(first.value)} to ${format(last.value)}, low ${format(min)}, high ${format(max)}"
            }
            .pointerInput(points) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    touchX = down.position.x
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        touchX = change.position.x
                        change.consume()
                    }
                    touchX = null
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val plotW = size.width - axisWidth
            val top = 8.dp.toPx()
            val bottom = size.height - 8.dp.toPx()
            fun x(i: Int) = i / (points.size - 1f) * plotW
            fun y(v: Double) = (bottom - (v - lo) / span * (bottom - top)).toFloat()

            ticks.forEach { t -> drawLine(c.line, Offset(0f, y(t)), Offset(plotW, y(t)), strokeWidth = 1f) }

            val path = Path()
            points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(i), y(p.value)) else path.lineTo(x(i), y(p.value)) }
            val fill = Path().apply {
                addPath(path)
                lineTo(x(points.lastIndex), bottom)
                lineTo(0f, bottom)
                close()
            }
            drawPath(fill, line.copy(alpha = 0.10f))
            drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            val end = Offset(x(points.lastIndex), y(last.value))
            drawCircle(c.surface, radius = 6.dp.toPx(), center = end)
            drawCircle(line, radius = 4.dp.toPx(), center = end)

            touchX?.let { tx ->
                val i = ((tx / plotW) * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
                val px = x(i)
                drawLine(c.muted, Offset(px, top), Offset(px, bottom), strokeWidth = 1.dp.toPx())
                drawCircle(c.surface, radius = 7.dp.toPx(), center = Offset(px, y(points[i].value)))
                drawCircle(line, radius = 5.dp.toPx(), center = Offset(px, y(points[i].value)))
            }
        }
        // Y-axis labels on the right, in muted text.
        ticks.forEach { t ->
            val yPx = with(density) {
                val top = 8.dp.toPx()
                val bottom = boxSize.height - 8.dp.toPx()
                (bottom - (t - lo) / span * (bottom - top)).toFloat()
            }
            Text(
                format(t),
                style = labelStyle,
                color = c.muted,
                maxLines = 1,
                modifier = Modifier.offset { IntOffset((boxSize.width - axisWidth + 6.dp.toPx()).roundToInt(), (yPx - 8.dp.toPx()).roundToInt()) },
            )
        }
        touchX?.let { tx ->
            val plotW = boxSize.width - axisWidth
            val i = ((tx / plotW) * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
            val p = points[i]
            val boxW = with(density) { 150.dp.toPx() }
            val left = (i / (points.size - 1f) * plotW - boxW / 2).coerceIn(0f, (boxSize.width - boxW).coerceAtLeast(0f))
            Column(
                Modifier
                    .offset { IntOffset(left.roundToInt(), 0) }
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.strong)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(format(p.value), style = MaterialTheme.typography.titleSmall, color = c.onStrong)
                Text(p.time.atZone(zone).format(timeFormat), style = labelStyle, color = c.onStrong.copy(alpha = 0.8f))
            }
        }
    }
}

/** Three round-numbered gridlines covering [min]..[max]. */
private fun niceTicks(min: Double, max: Double): List<Double> {
    val range = (max - min).takeIf { it > 0 } ?: (kotlin.math.abs(max) * 0.01).coerceAtLeast(1e-6)
    val rough = range / 2
    val mag = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(rough)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= rough }
    val start = kotlin.math.floor(min / step) * step
    return (0..3).map { start + it * step }.filter { it <= max + step * 0.5 }.take(3).ifEmpty { listOf(min, max) }
}

@Composable
fun ChartHeight() = Modifier.fillMaxWidth().height(220.dp)
