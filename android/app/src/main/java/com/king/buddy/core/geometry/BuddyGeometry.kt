package com.king.buddy.core.geometry

import kotlin.math.abs
import kotlin.math.min

/**
 * Where the buddy sits inside its canvas, with "baby schema" proportions: one big round
 * head-body, big eyes set wide apart and BELOW the middle (a high forehead), a tiny mouth
 * close under them, chubby cheeks, and short stubby paws and feet.
 * Shared by the drawing code and the touch zones.
 */
data class Geo(val cx: Float, val top: Float, val bw: Float, val bh: Float, val ground: Float) {
    val left get() = cx - bw / 2
    val right get() = cx + bw / 2
    val bottom get() = top + bh
    val eyeY get() = top + bh * 0.56f
    val eyeDx get() = bw * 0.215f
    val eyeR get() = bw * 0.082f
    val mouthY get() = eyeY + bh * 0.075f
    val blushY get() = eyeY + bh * 0.115f
    val blushDx get() = bw * 0.32f
    val pawY get() = top + bh * 0.74f
}

enum class PetZone(val trigger: String) { HEAD("pet_head"), EARS("pet_ears"), CHEEK("pet_cheek"), BELLY("pet_belly") }

object BuddyGeometry {
    fun layout(width: Float, height: Float, scale: Float = 1f): Geo {
        val bw = min(width, height * 1.12f) * 0.64f * scale
        val bh = bw * 0.84f
        val ground = height * 0.9f
        return Geo(width / 2f, ground - bh, bw, bh, ground)
    }

    /** Which part of the buddy is at (x, y), or null if you tapped next to it. */
    fun zoneAt(g: Geo, x: Float, y: Float): PetZone? {
        for (side in floatArrayOf(-1f, 1f)) {
            val ex = g.cx + side * g.bw * 0.30f
            if (y in (g.top - g.bh * 0.18f)..(g.top + g.bh * 0.10f) && abs(x - ex) <= g.bw * 0.18f) return PetZone.EARS
        }
        val margin = g.bw * 0.06f
        if (x < g.left - margin || x > g.right + margin || y < g.top - margin || y > g.bottom + margin) return null
        for (side in floatArrayOf(-1f, 1f)) {
            val dx = x - (g.cx + side * g.blushDx)
            val dy = y - g.blushY
            val r = g.bw * 0.1f
            if (dx * dx + dy * dy <= r * r) return PetZone.CHEEK
        }
        if (y >= g.top + g.bh * 0.80f) return PetZone.BELLY
        return PetZone.HEAD
    }
}
