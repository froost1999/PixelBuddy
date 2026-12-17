package com.king.buddy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.core.diary.ChartMath
import com.king.buddy.ui.draw.ChartInk
import com.king.buddy.ui.draw.drawColumns
import com.king.buddy.ui.draw.drawGrid
import com.king.buddy.ui.draw.drawLineSeries
import com.king.buddy.ui.draw.drawReference
import com.king.buddy.ui.draw.drawStackedColumns
import kotlin.math.roundToInt

/*
 * The diary's chart pieces. Marks come from ui/draw/Charts.kt; this file adds the axes,
 * labels, tap-to-inspect readouts, legends and meters around them. Text always uses the
 * text inks; colour only ever sits on marks and swatches.
 */

private val AxisText = ChartInk.Secondary
private val YAxisWidth = 34.dp

/** A card with a title, an optional one-line readout (what you tapped), and the chart. */
@Composable
fun ChartCard(title: String, readout: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        if (readout != null) Text(readout, fontSize = 13.sp, color = Ink.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        content()
    }
}

/** Big number with a label and a quiet comparison line underneath. */
@Composable
fun StatTile(label: String, value: String, note: String?, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.9f), shadowElevation = 1.dp) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 12.sp, color = Ink.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1)
            Text(note ?: " ", fontSize = 11.sp, color = AxisText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Two tiles per row. */
@Composable
fun TileGrid(tiles: List<Triple<String, String, String?>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (l, v, n) -> StatTile(l, v, n, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Tick labels down the left edge, centred on their gridlines. */
@Composable
private fun YLabels(ticks: List<Pair<Float, String>>, min: Float, max: Float, height: Dp) {
    Layout(
        content = { ticks.forEach { Text(it.second, fontSize = 11.sp, color = AxisText, maxLines = 1) } },
        modifier = Modifier.width(YAxisWidth).height(height),
    ) { measurables, c ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val pad = 6.dp.roundToPx()
        layout(c.maxWidth, c.maxHeight) {
            ticks.zip(placeables).forEach { (t, p) ->
                val frac = (t.first - min) / (max - min)
                if (!frac.isFinite()) return@forEach // empty or flat axis: no label rather than a crash
                val y = (c.maxHeight * (1f - frac)).roundToInt() - p.height / 2
                p.placeRelative((c.maxWidth - p.width - pad).coerceAtLeast(0), y.coerceIn(0, (c.maxHeight - p.height).coerceAtLeast(0)))
            }
        }
    }
}

/** Labels under chosen slots, centred on them but kept inside the plot. */
@Composable
private fun XLabels(n: Int, labels: List<Pair<Int, String>>, modifier: Modifier) {
    Layout(
        content = { labels.forEach { Text(it.second, fontSize = 11.sp, color = AxisText, maxLines = 1) } },
        modifier = modifier,
    ) { measurables, c ->
        val w = c.maxWidth
        val placeables = measurables.map { it.measure(Constraints()) }
        layout(w, placeables.maxOfOrNull { it.height } ?: 0) {
            labels.zip(placeables).forEach { (l, p) ->
                val cx = ((l.first + 0.5f) / n * w).roundToInt()
                p.placeRelative((cx - p.width / 2).coerceIn(0, (w - p.width).coerceAtLeast(0)), 0)
            }
        }
    }
}

/** The plot area: y labels on the left, the canvas, x labels below. Tap picks a slot (tap again to clear). */
@Composable
private fun Plot(
    n: Int,
    yTicks: List<Pair<Float, String>>,
    min: Float,
    max: Float,
    xLabels: List<Pair<Int, String>>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    height: Dp,
    marks: DrawScope.(dp: Float) -> Unit,
) {
    val sel by rememberUpdatedState(selected)
    val pick by rememberUpdatedState(onSelect)
    Column {
        Row {
            YLabels(yTicks, min, max, height)
            Canvas(
                Modifier
                    .weight(1f)
                    .height(height)
                    .semantics { contentDescription = description }
                    .pointerInput(n) {
                        detectTapGestures { o ->
                            val i = ChartMath.slotAt(o.x, size.width.toFloat(), n)
                            pick(if (i == sel) null else i)
                        }
                    },
            ) { marks(this, density) }
        }
        Row {
            Spacer(Modifier.width(YAxisWidth))
            XLabels(n, xLabels, Modifier.weight(1f).padding(top = 4.dp))
        }
    }
}

/** Ticks for a zero-based axis: (value, label). */
private fun zeroTicks(axisMax: Float, step: Float, format: (Float) -> String): List<Pair<Float, String>> =
    ChartMath.ticks(axisMax, step).map { it to format(it) }

/**
 * One series of columns. With nothing tapped all columns wear the accent; tapping one keeps
 * it in the accent and mutes the rest. An optional dashed reference line (e.g. the average).
 */
@Composable
fun ColumnsChart(
    values: List<Float>,
    step: Float,
    format: (Float) -> String,
    xLabels: List<Pair<Int, String>>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    reference: Float? = null,
    height: Dp = 140.dp,
) {
    val top = ChartMath.axisMax(maxOf(values.maxOrNull() ?: 0f, reference ?: 0f), step)
    Plot(values.size, zeroTicks(top, step, format), 0f, top, xLabels, selected, onSelect, description, height) { dp ->
        drawGrid(ChartMath.ticks(top, step), top, dp)
        drawColumns(values, top, dp) { i -> if (selected == null || i == selected) ChartInk.Accent else ChartInk.Muted }
        if (reference != null) drawReference(reference, top, dp)
    }
}

/** Stacked columns ([stacks][slot][series]), series colours fixed by the caller. */
@Composable
fun StackedChart(
    stacks: List<List<Float>>,
    colors: List<Color>,
    step: Float,
    format: (Float) -> String,
    xLabels: List<Pair<Int, String>>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    height: Dp = 160.dp,
) {
    val top = ChartMath.axisMax(stacks.maxOfOrNull { it.sum() } ?: 0f, step)
    Plot(stacks.size, zeroTicks(top, step, format), 0f, top, xLabels, selected, onSelect, description, height) { dp ->
        drawGrid(ChartMath.ticks(top, step), top, dp)
        drawStackedColumns(stacks, top, dp, colors) { i -> selected != null && i != selected }
    }
}

/** A line for values that don't start at zero (ratings): no area wash, padded so dots aren't clipped. */
@Composable
fun LineChart(
    values: List<Float?>,
    min: Float,
    max: Float,
    yTicks: List<Pair<Float, String>>,
    xLabels: List<Pair<Int, String>>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    height: Dp = 130.dp,
) {
    val marked = buildSet {
        selected?.let { add(it) }
        values.indexOfLast { it != null }.takeIf { it >= 0 }?.let { add(it) }
    }
    Plot(values.size, yTicks, min, max, xLabels, selected, onSelect, description, height) { dp ->
        drawGrid(yTicks.map { it.first }, max, dp, min = min)
        drawLineSeries(values, min, max, dp, ChartInk.Accent, marked, area = false)
    }
}

/** Swatch + name legend, wrapped four to a row. */
@Composable
fun Legend(items: List<Pair<String, Color>>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                row.forEach { (name, c) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(c, CircleShape))
                        Spacer(Modifier.width(4.dp))
                        Text(name, fontSize = 12.sp, color = Ink)
                    }
                }
            }
        }
    }
}

/** One row of a ranked list. [color] null = the single accent. */
data class Ranked(val label: String, val value: Int, val color: Color? = null)

/** Ranked horizontal meters: name and value as text, the bar underneath, longest first. */
@Composable
fun RankedBars(rows: List<Ranked>, format: (Int) -> String, swatches: Boolean = false) {
    val maxV = rows.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { r ->
            val c = r.color ?: ChartInk.Accent
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (swatches) {
                        Box(Modifier.size(10.dp).background(c, CircleShape))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(r.label, fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(format(r.value), fontSize = 13.sp, color = Ink.copy(alpha = 0.8f))
                }
                Spacer(Modifier.height(3.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).background(ChartInk.Grid.copy(alpha = 0.6f), RoundedCornerShape(4.dp))) {
                    Box(
                        Modifier
                            .fillMaxWidth((r.value.toFloat() / maxV).coerceIn(0.02f, 1f))
                            .height(8.dp)
                            .background(c, RoundedCornerShape(topStart = 0.dp, bottomStart = 0.dp, topEnd = 4.dp, bottomEnd = 4.dp)),
                    )
                }
            }
        }
    }
}

/** The same numbers as plain rows, for reading exact values (and screen readers). */
@Composable
fun NumbersTable(headers: List<String>, rows: List<List<String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            headers.forEachIndexed { i, h ->
                Text(h, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(if (i == 0) 1.4f else 1f), maxLines = 1)
            }
        }
        rows.forEach { r ->
            Row {
                r.forEachIndexed { i, v ->
                    Text(v, fontSize = 12.sp, color = Ink.copy(alpha = 0.85f), modifier = Modifier.weight(if (i == 0) 1.4f else 1f), maxLines = 1)
                }
            }
        }
    }
}
