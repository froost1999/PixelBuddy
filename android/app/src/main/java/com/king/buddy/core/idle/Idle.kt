package com.king.buddy.core.idle

import kotlin.random.Random

/**
 * Everything the bunny can do with its body, each with how long it takes. The first group
 * plays on its own when nobody is touching it; the second answers your touch. They're
 * modelled on real rabbit body language:
 *  - GROOM / EAR_WASH: rabbits wash their face with their front paws and pull an ear down to clean it.
 *  - PERISCOPE: standing up on the hind legs to look around when curious.
 *  - LOAF: paws and feet tucked in, a round "bunny loaf", when relaxed or sleepy.
 *  - FLOP: the dramatic fall onto one side that only a safe, happy rabbit does.
 *  - BINKY: the joyful jump with a twist in mid-air. ZOOMIES: happy dashing back and forth.
 *  - THUMP: a back-foot stomp when annoyed. NUDGE: a nose bump for attention.
 *  - SNEEZE, SNIFF, EAR_SHAKE, CHIN (marking you with its chin), BLISS (eyes closed, ears
 *    relaxed back, leaning into the pets), MUNCH (eating with fast chewing and a busy nose).
 */
enum class IdleAnim(val durationMs: Long, val touch: Boolean = false) {
    YAWN(2600), STRETCH(3000), WIGGLE(2600), DOZE(9000), LOOK_AROUND(3000), BLEP(2200), WAVE(2400),
    GROOM(4400), EAR_WASH(4200), PERISCOPE(3600), LOAF(16000), FLOP(9000), BINKY(1300), ZOOMIES(3400),
    SNIFF(2400), NUDGE(2600), EAR_SHAKE(1100),
    // answers to touch
    BLISS(2600, true), CHIN(2200, true), SNEEZE(1600, true), MUNCH(3600, true), EARS_DOWN(2200, true),
    THUMP(1400, true), STARTLE(900, true), TAIL_FLICK(1200, true),
}

data class IdlePlay(val anim: IdleAnim, val startMs: Long, val snack: String? = null) {
    fun progress(nowMs: Long): Float = ((nowMs - startMs).toFloat() / anim.durationMs).coerceIn(0f, 1f)
    fun done(nowMs: Long) = nowMs - startMs >= anim.durationMs
}

/** How the bunny feels right now, for choosing what it does next. */
data class IdleMood(
    val sleepy: Boolean = false,     // tired, night time, or a sleepy personality's nap
    val happy: Boolean = false,      // lots of love: binkies and zoomies
    val untouchedMs: Long = 0,       // a long time without you: it comes and nudges
)

/**
 * Picks the next little behaviour when the bunny is in a calm mood and nobody has touched
 * it for a while. Never the same thing twice in a row, and weighted by how it feels.
 */
class IdleDirector(private val random: Random = Random.Default) {
    var current: IdlePlay? = null; private set
    private var lastEndMs = 0L
    private var nextGapMs = -1L
    private var last: IdleAnim? = null

    fun update(nowMs: Long, lastTouchMs: Long, calm: Boolean, everySec: Int, mood: IdleMood = IdleMood()): IdlePlay? {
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
        val anim = pick(mood)
        last = anim
        current = IdlePlay(anim, nowMs)
        return current
    }

    fun pick(mood: IdleMood): IdleAnim {
        val w = weights(mood).filterKeys { it != last }
        val total = w.values.sum()
        var r = random.nextInt(total)
        for ((a, n) in w) {
            if (r < n) return a
            r -= n
        }
        return w.keys.first()
    }

    fun cancel(nowMs: Long) {
        if (current != null) {
            current = null
            lastEndMs = nowMs
            nextGapMs = -1
        }
    }

    companion object {
        fun weights(mood: IdleMood): Map<IdleAnim, Int> {
            val w = linkedMapOf(
                IdleAnim.GROOM to 4, IdleAnim.EAR_WASH to 3, IdleAnim.SNIFF to 3, IdleAnim.LOOK_AROUND to 2,
                IdleAnim.PERISCOPE to 3, IdleAnim.STRETCH to 2, IdleAnim.YAWN to 1, IdleAnim.EAR_SHAKE to 2,
                IdleAnim.BLEP to 1, IdleAnim.WAVE to 1, IdleAnim.WIGGLE to 1, IdleAnim.LOAF to 1, IdleAnim.DOZE to 1,
            )
            if (mood.sleepy) {
                w[IdleAnim.LOAF] = 6; w[IdleAnim.DOZE] = 4; w[IdleAnim.YAWN] = 4; w[IdleAnim.FLOP] = 1
                w.remove(IdleAnim.PERISCOPE); w.remove(IdleAnim.WAVE)
            } else if (mood.happy) {
                w[IdleAnim.BINKY] = 4; w[IdleAnim.ZOOMIES] = 2; w[IdleAnim.FLOP] = 2; w[IdleAnim.WIGGLE] = 2
            }
            if (mood.untouchedMs >= 10 * 60_000L) w[IdleAnim.NUDGE] = 5
            return w
        }
    }
}
