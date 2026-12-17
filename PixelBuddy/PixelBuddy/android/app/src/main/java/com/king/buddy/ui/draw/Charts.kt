package com.king.buddy.ui.draw

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.min

/**
 * The diary's chart marks, drawn with plain DrawScope calls (previewable on the desktop).
 * Specs: bars at most 24dp thick with a 4dp rounded data end and a square base, 2dp lines,
 * 8dp markers with a 2dp surface ring, a 2dp surface gap between stacked segments,
 * hairline solid gridlines, dashed 1.5dp reference lines. Labels are drawn by the caller
 * as normal text, outside the plot.
 */
object ChartInk {
    val Accent = Color(0xFFD6336C)     // single-series charts (validated: band, chroma, 3:1 on white)
    val Muted = Color(0xFFECDDE4)      // the other days, when one day is the point
    val Grid = Color(0xFFE7E7E7)
    val Axis = Color(0xFFC2C2C2)
    val Secondary = Color(0xFF666666)
    val Surface = Color(0xFFFFFFFF)
    val Other = Color(0xFF8A8A8A)
    /** Fixed slot per category (coding, browsing, writing, meeting, gaming, music, other), validated in this order. */
    val Categories = listOf(
        Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600),
        Color(0xFFEE7FAC), Color(0xFF008A17), Other,
    )
}

private fun column(x: Float, top: Float, w: Float, bottom: Float, r: Float) = Path().apply {
    val rr = min(r, min(w / 2, (bottom - top).coerceAtLeast(0f)))
    moveTo(x, bottom)
    lineTo(x, top + rr)
    quadraticBezierTo(x, top, x + rr, top)
    lineTo(x + w - rr, top)
    quadraticBezierTo(x + w, top, x + w, top + rr)
    lineTo(x + w, bottom)
    close()
}

fun barWidth(slot: Float, dp: Float): Float = min(24f * dp, slot * 0.62f)

/** Hairline gridlines at each tick above [min], and the baseline (only for axes that start at zero). */
fun DrawScope.drawGrid(ticks: List<Float>, axisMax: Float, dp: Float, min: Float = 0f) {
    if (axisMax <= min) return
    val h = size.height
    for (t in ticks) {
        if (t <= min || t > axisMax) continue
        val y = h - (t - min) / (axisMax - min) * h
        drawLine(ChartInk.Grid, Offset(0f, y), Offset(size.width, y), 1f)
    }
    if (min == 0f) drawLine(ChartInk.Axis, Offset(0f, h - 0.5f), Offset(size.width, h - 0.5f), 1f)
}

/** One series of columns. [color] picks per index (the selected day can be the accent, others muted). */
fun DrawScope.drawColumns(values: List<Float>, axisMax: Float, dp: Float, color: (Int) -> Color) {
    if (values.isEmpty() || axisMax <= 0f) return
    val slot = size.width / values.size
    val w = barWidth(slot, dp)
    values.forEachIndexed { i, v ->
        if (v <= 0f) return@forEachIndexed
        val x = i * slot + (slot - w) / 2
        val top = size.height - (v / axisMax).coerceAtMost(1f) * size.height
        drawPath(column(x, top, w, size.height, 4f * dp), color(i))
    }
}

/** Stacked columns: [stacks][x][series], segments bottom-up in series order, 2dp surface gaps. */
fun DrawScope.drawStackedColumns(stacks: List<List<Float>>, axisMax: Float, dp: Float, colors: List<Color>, faded: (Int) -> Boolean = { false }) {
    if (stacks.isEmpty() || axisMax <= 0f) return
    val slot = size.width / stacks.size
    val w = barWidth(slot, dp)
    val gap = 2f * dp
    stacks.forEachIndexed { i, segs ->
        val x = i * slot + (slot - w) / 2
        var base = size.height
        val last = segs.indexOfLast { it > 0f }
        segs.forEachIndexed { s, v ->
            if (v <= 0f) return@forEachIndexed
            val hgt = v / axisMax * size.height
            val top = base - hgt
            val c = colors[s % colors.size].let { if (faded(i)) it.copy(alpha = 0.35f) else it }
            val segBottom = if (base < size.height) base - gap else base
            if (segBottom - top > 0.5f) {
                if (s == last) drawPath(column(x, top, w, segBottom, 4f * dp), c)
                else drawRect(c, Offset(x, top), Size(w, segBottom - top))
            }
            base = top
        }
    }
}

/**
 * A 2dp line through the values (gaps where null) and ringed dots on [marked]. [area] adds a
 * 10% wash underneath: right for amounts, wrong for ratings, which don't grow from zero.
 */
fun DrawScope.drawLineSeries(values: List<Float?>, min: Float, max: Float, dp: Float, color: Color, marked: Set<Int>, area: Boolean = true) {
    if (values.isEmpty() || max <= min) return
    val slot = size.width / values.size
    fun pt(i: Int, v: Float) = Offset(i * slot + slot / 2, size.height - (v - min) / (max - min) * size.height)
    var run = mutableListOf<Offset>()
    val runs = mutableListOf<List<Offset>>()
    values.forEachIndexed { i, v ->
        if (v == null) { if (run.isNotEmpty()) runs += run; run = mutableListOf() } else run += pt(i, v)
    }
    if (run.isNotEmpty()) runs += run
    for (r in runs) {
        if (r.size >= 2) {
            if (area) drawPath(Path().apply {
                moveTo(r.first().x, size.height)
                r.forEach { lineTo(it.x, it.y) }
                lineTo(r.last().x, size.height)
                close()
            }, color.copy(alpha = 0.10f))
            val line = Path().apply { r.forEachIndexed { k, p -> if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
            drawPath(line, color, style = Stroke(width = 2f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
    values.forEachIndexed { i, v ->
        if (v == null) return@forEachIndexed
        val lone = (values.getOrNull(i - 1) == null) && (values.getOrNull(i + 1) == null)
        if (i in marked || lone) {
            val p = pt(i, v)
            drawCircle(ChartInk.Surface, 6f * dp, p)
            drawCircle(color, 4f * dp, p)
        }
    }
}

/** Dashed reference line (average, goal) across the plot, in the secondary ink. */
fun DrawScope.drawReference(value: Float, axisMax: Float, dp: Float) {
    if (axisMax <= 0f || value <= 0f) return
    val y = size.height - (value / axisMax).coerceAtMost(1f) * size.height
    drawLine(ChartInk.Secondary, Offset(0f, y), Offset(size.width, y), 1.5f * dp,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * dp, 4f * dp), 0f))
}
