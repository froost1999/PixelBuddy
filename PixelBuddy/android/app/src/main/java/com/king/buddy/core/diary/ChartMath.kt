package com.king.buddy.core.diary

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** Axis maths for the diary charts: clean tick values and which bar a tap hit. */
object ChartMath {
    /** A round step so that [max] fits in about [count] steps: 1, 2, 2.5, 5 x 10^n. */
    fun niceStep(max: Float, count: Int = 3): Float {
        if (max <= 0f) return 1f
        val raw = max / count
        val mag = 10.0.pow(floor(log10(raw.toDouble()))).toFloat()
        val norm = raw / mag
        val nice = when {
            norm <= 1f -> 1f
            norm <= 2f -> 2f
            norm <= 2.5f -> 2.5f
            norm <= 5f -> 5f
            else -> 10f
        }
        return nice * mag
    }

    /** Minutes read better in 15/30/60/120-minute steps than in 25s. */
    fun minuteStep(maxMin: Float): Float = when {
        maxMin <= 60f -> 15f
        maxMin <= 180f -> 60f
        maxMin <= 480f -> 120f
        else -> 240f
    }

    /** Top of the axis: the first tick at or above the data (never zero). */
    fun axisMax(maxValue: Float, step: Float): Float = max(step, ceil(maxValue / step) * step)

    fun ticks(axisMax: Float, step: Float): List<Float> {
        val n = (axisMax / step).toInt()
        return (0..n).map { it * step }
    }

    /** Index of the column under x, for a plot [width] wide with [n] equal slots. */
    fun slotAt(x: Float, width: Float, n: Int): Int? {
        if (n <= 0 || width <= 0f || x < 0f || x > width) return null
        return (x / (width / n)).toInt().coerceIn(0, n - 1)
    }
}
