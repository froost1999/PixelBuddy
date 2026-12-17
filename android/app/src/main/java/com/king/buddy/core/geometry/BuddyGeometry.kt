package com.king.buddy.core.geometry

import kotlin.math.abs
import kotlin.math.min

/**
 * Where the bunny sits inside its canvas, with "baby schema" proportions: one big round
 * head-body (the mochi), big eyes set wide apart and BELOW the middle (a high forehead),
 * a tiny nose and mouth close under them, chubby cheeks, stubby paws and feet, and two
 * long ears on top. Shared by the drawing code and the touch zones.
 */
data class Geo(val cx: Float, val top: Float, val bw: Float, val bh: Float, val ground: Float) {
    val left get() = cx - bw / 2
    val right get() = cx + bw / 2
    val bottom get() = top + bh
    val eyeY get() = top + bh * 0.56f
    val eyeDx get() = bw * 0.205f
    val eyeR get() = bw * 0.09f
    val noseY get() = eyeY + bh * 0.045f
    val mouthY get() = eyeY + bh * 0.085f
    val blushY get() = eyeY + bh * 0.10f
    val blushDx get() = bw * 0.315f
    val pawY get() = top + bh * 0.80f
    /** Where each ear joins the head (side = -1 left, +1 right). */
    fun earX(side: Float) = cx + side * bw * 0.17f
    val earY get() = top + bh * 0.13f
    val earLen get() = bh * 0.62f
    val earW get() = bw * 0.25f
    val tail get() = Pair(right - bw * 0.03f, bottom - bh * 0.2f)

    /** The same bunny moved sideways (it hops around its room). */
    fun shifted(dx: Float) = if (dx == 0f) this else copy(cx = cx + dx)
}

enum class PetZone(val trigger: String) {
    HEAD("pet_head"), EARS("pet_ears"), CHEEK("pet_cheek"), BELLY("pet_belly"), NOSE("pet_nose"), TAIL("pet_tail"),
}

object BuddyGeometry {
    fun layout(width: Float, height: Float, scale: Float = 1f): Geo {
        val bw = min(width, height) * 0.6f * scale
        val bh = bw * 0.88f
        val ground = height * 0.93f
        return Geo(width / 2f, ground - bh, bw, bh, ground)
    }

    /** Which part of the bunny is at (x, y), or null if you tapped next to it. */
    fun zoneAt(g: Geo, x: Float, y: Float): PetZone? {
        val (tx, ty) = g.tail
        val tr = g.bw * 0.11f
        if ((x - tx) * (x - tx) + (y - ty) * (y - ty) <= tr * tr && x > g.right - g.bw * 0.08f) return PetZone.TAIL
        for (side in floatArrayOf(-1f, 1f)) {
            val ex = g.earX(side)
            if (y in (g.top - g.earLen * 0.85f)..(g.top + g.bh * 0.06f) && abs(x - ex) <= g.earW * 0.9f) return PetZone.EARS
        }
        val margin = g.bw * 0.06f
        if (x < g.left - margin || x > g.right + margin || y < g.top - margin || y > g.bottom + margin) return null
        for (side in floatArrayOf(-1f, 1f)) {
            val dx = x - (g.cx + side * g.blushDx)
            val dy = y - g.blushY
            val r = g.bw * 0.1f
            if (dx * dx + dy * dy <= r * r) return PetZone.CHEEK
        }
        val nr = g.bw * 0.075f
        if ((x - g.cx) * (x - g.cx) + (y - g.noseY) * (y - g.noseY) <= nr * nr) return PetZone.NOSE
        if (y >= g.top + g.bh * 0.80f) return PetZone.BELLY
        return PetZone.HEAD
    }
}
