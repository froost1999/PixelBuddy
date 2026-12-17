package com.king.buddy.core.game

import kotlin.random.Random

/** One falling heart. x/y are 0..1 of the play area; size is a fraction of its width. */
data class FallingHeart(val id: Int, val x: Float, val y: Float, val speed: Float, val size: Float, val golden: Boolean)

/** "Catch the hearts": tap falling hearts before they reach the floor. Pure, frame-driven. */
class HeartGame(private val random: Random = Random.Default, val durationSec: Float = 30f) {
    var hearts: List<FallingHeart> = emptyList(); private set
    var score = 0; private set
    var missed = 0; private set
    var timeLeft = durationSec; private set
    var running = false; private set
    val over get() = !running && timeLeft <= 0f

    private var nextId = 0
    private var spawnIn = 0f

    fun start() {
        hearts = emptyList(); score = 0; missed = 0; timeLeft = durationSec; running = true; spawnIn = 0f
    }

    private fun spawnInterval(): Float {
        val elapsed = durationSec - timeLeft
        return (0.65f - elapsed * 0.01f).coerceAtLeast(0.32f)
    }

    fun update(dtSec: Float) {
        if (!running) return
        val dt = dtSec.coerceIn(0f, 0.1f)
        timeLeft = (timeLeft - dt).coerceAtLeast(0f)
        spawnIn -= dt
        val next = hearts.mapNotNull { h ->
            val y = h.y + h.speed * dt
            if (y > 1.05f) { missed++; null } else h.copy(y = y)
        }.toMutableList()
        if (spawnIn <= 0f && timeLeft > 0f) {
            spawnIn = spawnInterval()
            val golden = random.nextFloat() < 0.08f
            next += FallingHeart(
                id = nextId++, x = 0.1f + random.nextFloat() * 0.8f, y = -0.05f,
                speed = 0.22f + random.nextFloat() * 0.18f + (durationSec - timeLeft) * 0.006f,
                size = if (golden) 0.07f else 0.09f, golden = golden,
            )
        }
        hearts = next
        if (timeLeft <= 0f) { running = false; hearts = emptyList() }
    }

    /** Tap at pixel (px, py) in a w x h area. Returns points won (0 on a miss). */
    fun tap(px: Float, py: Float, w: Float, h: Float): Int {
        if (!running || w <= 0f || h <= 0f) return 0
        val hit = hearts.lastOrNull { heart ->
            val dx = px - heart.x * w
            val dy = py - heart.y * h
            val r = heart.size * w * 1.3f // a little generous for fingers
            dx * dx + dy * dy <= r * r
        } ?: return 0
        hearts = hearts.filter { it.id != hit.id }
        val pts = if (hit.golden) 3 else 1
        score += pts
        return pts
    }
}
