package com.king.buddy.core.sense

import kotlin.math.sqrt

/** On/off with a gap between the two thresholds, so a flickering lamp doesn't flip it. */
class Hysteresis(private val enterBelow: Float, private val exitAbove: Float) {
    var on = false; private set
    fun update(v: Float): Boolean {
        on = if (on) v < exitAbove else v < enterBelow
        return on
    }
}

class LowPass(private val alpha: Float) {
    private var v: Float? = null
    fun update(x: Float): Float {
        val n = v?.let { it + alpha * (x - it) } ?: x
        v = n
        return n
    }
}

/** Three hard jolts within ~1 s = a shake. Then a cooldown so one shake fires once. */
class ShakeDetector(
    private val threshold: Float = 13f,
    private val peaks: Int = 3,
    private val windowMs: Long = 1000,
    private val cooldownMs: Long = 2500,
) {
    private val hits = ArrayDeque<Long>()
    private var lastFire = -cooldownMs
    private var above = false

    fun update(x: Float, y: Float, z: Float, nowMs: Long): Boolean {
        val g = sqrt(x * x + y * y + z * z) - 9.81f
        val isAbove = g > threshold
        if (isAbove && !above) hits.addLast(nowMs)
        above = isAbove
        while (hits.isNotEmpty() && hits.first() < nowMs - windowMs) hits.removeFirst()
        if (hits.size >= peaks && nowMs - lastFire >= cooldownMs) {
            lastFire = nowMs
            hits.clear()
            return true
        }
        return false
    }
}

/** Screen facing the table for a moment = face down. */
class FaceDownDetector(private val holdMs: Long = 1200) {
    private var since: Long? = null
    var faceDown = false; private set

    fun update(z: Float, nowMs: Long): Boolean {
        if (z < -8f) {
            val s = since ?: nowMs.also { since = it }
            faceDown = nowMs - s >= holdMs
        } else {
            since = null
            faceDown = false
        }
        return faceDown
    }
}

object Tilt {
    /** Device accelerometer (x, y) to screen axes for a display rotation of 0/90/180/270. */
    fun toScreen(x: Float, y: Float, rotationDegrees: Int): Pair<Float, Float> = when (rotationDegrees) {
        90 -> -y to x
        180 -> -x to -y
        270 -> y to -x
        else -> x to y
    }

    /** Eyes slide toward the lower side of the screen, -1..1. */
    fun gazeX(screenX: Float): Float = (-screenX / 6f).coerceIn(-1f, 1f)
}
