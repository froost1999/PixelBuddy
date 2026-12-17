package com.king.buddy.core.idle

import kotlin.random.Random

enum class IdleAnim(val durationMs: Long) {
    YAWN(2600), STRETCH(3000), TAIL(3200), DOZE(9000), LOOK_AROUND(3000), BLEP(2200), WAVE(2400)
}

data class IdlePlay(val anim: IdleAnim, val startMs: Long) {
    fun progress(nowMs: Long): Float = ((nowMs - startMs).toFloat() / anim.durationMs).coerceIn(0f, 1f)
    fun done(nowMs: Long) = nowMs - startMs >= anim.durationMs
}

/**
 * Picks little idle behaviours (yawns, stretches, tail-chasing, dozing off mid-sentence)
 * when the buddy is in a calm mood and nobody has touched it for a while.
 */
class IdleDirector(private val random: Random = Random.Default) {
    var current: IdlePlay? = null; private set
    private var lastEndMs = 0L
    private var nextGapMs = -1L

    fun update(nowMs: Long, lastTouchMs: Long, calm: Boolean, everySec: Int, hasTail: Boolean): IdlePlay? {
        val playing = current
        if (playing != null) {
            if (!calm || lastTouchMs > playing.startMs || playing.done(nowMs)) {
                current = null
                lastEndMs = nowMs
                nextGapMs = -1
            }
            return current
        }
        if (!calm) return null
        if (nextGapMs < 0) nextGapMs = (everySec * 1000L * (0.7 + random.nextDouble() * 0.6)).toLong()
        val since = nowMs - maxOf(lastTouchMs, lastEndMs)
        if (since < nextGapMs) return null
        val choices = IdleAnim.entries.filter { hasTail || it != IdleAnim.TAIL }
        current = IdlePlay(choices[random.nextInt(choices.size)], nowMs)
        return current
    }

    fun cancel(nowMs: Long) {
        if (current != null) {
            current = null
            lastEndMs = nowMs
            nextGapMs = -1
        }
    }
}
