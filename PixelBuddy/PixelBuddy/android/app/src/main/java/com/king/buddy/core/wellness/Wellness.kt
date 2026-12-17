package com.king.buddy.core.wellness

data class WellnessConfig(
    val eyes: Boolean = true,
    val water: Boolean = true,
    val posture: Boolean = false,
    val eyesMin: Int = 20,
    val waterMin: Int = 60,
    val postureMin: Int = 45,
)

data class WellnessState(
    val eyesSec: Long = 0,
    val waterSec: Long = 0,
    val postureSec: Long = 0,
    val restSec: Long = 0,
    val lastMs: Long = 0,
)

/**
 * Counts time you're actually at the PC. After 20 active minutes the buddy suggests the
 * 20-20-20 eye break; 5 idle minutes count as an eye break already taken.
 */
object Wellness {
    private const val MAX_STEP_S = 60L
    private const val REST_RESETS_EYES_S = 300L

    fun tick(s: WellnessState, cfg: WellnessConfig, nowMs: Long, active: Boolean): Pair<WellnessState, String?> {
        if (s.lastMs == 0L || nowMs <= s.lastMs) return s.copy(lastMs = maxOf(s.lastMs, nowMs)) to null
        val whole = (nowMs - s.lastMs) / 1000
        if (whole == 0L) return s to null // called more than once a second: keep the remainder
        val dt = whole.coerceAtMost(MAX_STEP_S)
        val last = if (whole > MAX_STEP_S) nowMs else s.lastMs + whole * 1000
        if (!active) {
            val rest = s.restSec + dt
            val eyes = if (rest >= REST_RESETS_EYES_S) 0 else s.eyesSec
            val posture = if (rest >= REST_RESETS_EYES_S) 0 else s.postureSec
            return s.copy(restSec = rest, eyesSec = eyes, postureSec = posture, lastMs = last) to null
        }
        var n = s.copy(
            eyesSec = s.eyesSec + dt, waterSec = s.waterSec + dt, postureSec = s.postureSec + dt,
            restSec = 0, lastMs = last,
        )
        // At most one nudge per tick; the others wait for the next tick.
        val nudge = when {
            cfg.eyes && n.eyesSec >= cfg.eyesMin * 60L -> "eyes".also { n = n.copy(eyesSec = 0) }
            cfg.posture && n.postureSec >= cfg.postureMin * 60L -> "posture".also { n = n.copy(postureSec = 0) }
            cfg.water && n.waterSec >= cfg.waterMin * 60L -> "water".also { n = n.copy(waterSec = 0) }
            else -> null
        }
        return n to nudge
    }
}
