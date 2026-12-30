package com.example.badmintonbuddy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

enum class ChartMarker { CIRCLE, SQUARE }

/** One line on a [TrendLineChart]. Null values are gaps: the line breaks there. */
data class ChartSeries(
    val label: String,
    val values: List<Float?>,
    val dashed: Boolean = false,
    val marker: ChartMarker = ChartMarker.CIRCLE
)

/** Evenly spaced axis ticks covering [min]..[max]. */
internal data class AxisScale(val low: Float, val high: Float, val step: Float) {
    val ticks: List<Float> get() {
        val count = ((high - low) / step + 0.5f).toInt()
        return (0..count).map { low + it * step }
    }

    fun label(value: Float): String =
        if (step >= 1f) value.toInt().toString() else ProgressStats.oneDecimal(value)

    companion object {
        fun of(min: Float, max: Float): AxisScale {
            val span = (max - min).coerceAtLeast(0.5f)
            val raw = span / 3f
            val magnitude = 10f.pow(floor(log10(raw)))
            val step = listOf(1f, 2f, 5f, 10f).map { it * magnitude }.first { it >= raw }
            val low = (floor(min / step) * step).coerceAtLeast(0f)
            var high = ceil(max / step) * step
            if (high <= low) high = low + step
            return AxisScale(low, high, step)
        }
    }
}

/**
 * Line chart with dot markers for weekly trends. Colours come from the theme, but series also differ
 * by line style (solid/dashed) and marker shape, so colour is never the only cue. TalkBack reads
 * [summary] instead of the drawing. Height and labels follow the text-size setting.
 */
@Composable
fun TrendLineChart(
    xLabels: List<String>,
    series: List<ChartSeries>,
    unit: String,
    summary: String,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val seriesColors = listOf(colors.primary, colors.onSurface)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val fontScale = LocalDensity.current.fontScale
    val values = series.flatMap { it.values }.filterNotNull()
    val scale = AxisScale.of(values.minOrNull() ?: 0f, values.maxOrNull() ?: 1f)

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height((170f * fontScale.coerceAtLeast(1f)).dp)
                .semantics { contentDescription = summary }
        ) {
            val tickLabels = scale.ticks.map { measurer.measure(scale.label(it), labelStyle) }
            val unitLabel = measurer.measure(unit, labelStyle)
            val sample = measurer.measure("30 Nov", labelStyle)
            val left = max(tickLabels.maxOf { it.size.width }, unitLabel.size.width) + 8.dp.toPx()
            val top = unitLabel.size.height + 6.dp.toPx()
            val bottom = size.height - sample.size.height - 6.dp.toPx()
            val right = size.width - sample.size.width / 2f
            val plotHeight = bottom - top
            fun y(v: Float) = bottom - (v - scale.low) / (scale.high - scale.low) * plotHeight
            val n = xLabels.size
            fun x(i: Int) = if (n <= 1) (left + right) / 2f else left + i * (right - left) / (n - 1)

            // Axis title (unit) and horizontal grid with value labels.
            drawText(unitLabel, topLeft = Offset(0f, 0f))
            scale.ticks.forEachIndexed { i, tick ->
                val ty = y(tick)
                drawLine(colors.outline.copy(alpha = 0.5f), Offset(left, ty), Offset(right, ty), strokeWidth = 1.dp.toPx())
                val label = tickLabels[i]
                drawText(label, topLeft = Offset(left - 6.dp.toPx() - label.size.width, ty - label.size.height / 2f))
            }
            drawLine(colors.outline, Offset(left, top), Offset(left, bottom), strokeWidth = 1.5.dp.toPx())
            drawLine(colors.outline, Offset(left, bottom), Offset(right, bottom), strokeWidth = 1.5.dp.toPx())

            // Week labels, thinned so they never overlap.
            val stride = ceil(n / max(1f, (right - left) / (sample.size.width * 1.4f))).toInt().coerceAtLeast(1)
            xLabels.forEachIndexed { i, text ->
                if ((n - 1 - i) % stride != 0) return@forEachIndexed // always label the current week
                val label = measurer.measure(text, labelStyle)
                val lx = (x(i) - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
                drawText(label, topLeft = Offset(lx, bottom + 4.dp.toPx()))
            }

            series.forEachIndexed { s, line ->
                val color = seriesColors[s % seriesColors.size]
                val effect = if (line.dashed) PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())) else null
                line.values.zipWithNext().forEachIndexed { i, (a, b) ->
                    if (a != null && b != null) {
                        drawLine(color, Offset(x(i), y(a)), Offset(x(i + 1), y(b)), strokeWidth = 2.5.dp.toPx(), pathEffect = effect)
                    }
                }
                line.values.forEachIndexed { i, v -> if (v != null) drawMarker(line.marker, color, Offset(x(i), y(v))) }
            }
        }
        ChartLegend(series, seriesColors)
    }
}

private fun DrawScope.drawMarker(marker: ChartMarker, color: Color, center: Offset) {
    val r = 4.5.dp.toPx()
    when (marker) {
        ChartMarker.CIRCLE -> drawCircle(color, r, center)
        ChartMarker.SQUARE -> {
            drawRect(color, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun ChartLegend(series: List<ChartSeries>, colors: List<Color>) {
    if (series.size < 2) return
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        series.forEachIndexed { s, line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val color = colors[s % colors.size]
                Canvas(Modifier.size(width = 28.dp, height = 12.dp)) {
                    val effect = if (line.dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())) else null
                    drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), pathEffect = effect)
                    drawMarker(line.marker, color, center)
                }
                Text(line.label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/**
 * Horizontal bars for the six corners. The weakest corner's bar is drawn in the theme's error colour
 * *and* hatched, with "(weakest)" written next to it, so it stands out without relying on colour.
 */
@Composable
fun CornerBarChart(
    corners: List<CornerStat>,
    weakest: CourtDirection?,
    summary: String,
    modifier: Modifier = Modifier,
    basis: CornerBasis = CornerBasis.SPEED
) {
    val byReaction = basis == CornerBasis.REACTION
    fun valueOf(corner: CornerStat) = if (byReaction) corner.reaction?.medianMs?.toFloat() else corner.averageMs
    val colors = MaterialTheme.colorScheme
    val naming = cornerNaming()
    val maxValue = corners.mapNotNull(::valueOf).maxOrNull() ?: 1f
    Column(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        corners.forEach { corner ->
            val isWeakest = corner.direction == weakest
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    // Here rather than after the value, where it would shorten the bar it is about.
                    naming.name(corner.direction) + if (isWeakest) " (weakest)" else "",
                    Modifier.width(104.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (isWeakest) FontWeight.Bold else FontWeight.Normal
                )
                val value = valueOf(corner)
                if (value == null) {
                    Text("No data", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                } else {
                    Canvas(Modifier.weight(1f).height(16.dp)) {
                        val width = size.width * (value / maxValue).coerceIn(0.02f, 1f)
                        val color = if (isWeakest) colors.error else colors.primary
                        drawRect(color, size = Size(width, size.height))
                        if (isWeakest) {
                            // Diagonal hatching: a non-colour cue for the highlighted bar.
                            val gap = 6.dp.toPx()
                            var start = -size.height
                            while (start < width) {
                                val x0 = start.coerceAtLeast(0f)
                                val x1 = (start + size.height).coerceAtMost(width)
                                drawLine(
                                    colors.surface,
                                    Offset(x0, size.height - (x0 - start)),
                                    Offset(x1, size.height - (x1 - start)),
                                    strokeWidth = 1.5.dp.toPx()
                                )
                                start += gap
                            }
                            drawRect(colors.onSurface, size = Size(width, size.height), style = Stroke(1.5.dp.toPx()))
                        }
                    }
                    Text(
                        if (byReaction) formatReaction(value.toInt()) else "${ProgressStats.oneDecimal(value)} m/s",
                        Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (isWeakest) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
        Text(
            if (byReaction) "Reaction time (ms, est.) per corner. Shorter is quicker." else "Average speed (m/s) per corner",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant
        )
    }
}

/** "Show as table" toggle with the chart's numbers as plain text rows. */
@Composable
fun ChartTable(header: List<String>, rows: List<List<String>>, toggleKey: String) {
    var shown by rememberSaveable(toggleKey) { mutableStateOf(false) }
    Column {
        TextButton(onClick = { shown = !shown }) { Text(if (shown) "Hide table" else "Show as table") }
        if (shown) {
            TableRow(header, bold = true)
            HorizontalDivider()
            rows.forEach { TableRow(it, bold = false) }
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, bold: Boolean) {
    // Each row is read as one item by TalkBack.
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).semantics(mergeDescendants = true) { }) {
        cells.forEach { cell ->
            Text(
                cell,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}
