package com.king.buddy.core.idle

import com.king.buddy.core.geometry.PetZone
import kotlin.random.Random

/**
 * How the bunny answers your finger, the way a real rabbit would:
 *  - forehead and cheeks are its favourite spots: eyes close, ears relax back (BLISS), and it
 *    marks you with its chin (CHIN). Keep going and it melts into a FLOP, total trust.
 *  - ears: it flattens them happily, then gives them a shake.
 *  - nose boop: a sniff, or a tiny sneeze.
 *  - belly: most rabbits don't like that, so it gives a grumpy THUMP (unless it adores you).
 *  - tail: a flick, or a startled little jump.
 * Stroking (dragging across its head and back) counts as continuous petting.
 */
class TouchBrain(private val random: Random = Random.Default) {
    private val recent = ArrayDeque<Long>()
    private var strokeMs = 0L

    /** Pets on the favourite spots within [WINDOW_MS] needed for a flop. */
    private fun cozy(nowMs: Long): Int {
        recent.addLast(nowMs)
        while (recent.isNotEmpty() && nowMs - recent.first() > WINDOW_MS) recent.removeFirst()
        return recent.size
    }

    fun tap(zone: PetZone, nowMs: Long, happiness: Float): IdleAnim = when (zone) {
        PetZone.HEAD, PetZone.CHEEK -> {
            if (cozy(nowMs) >= FLOP_PETS && happiness >= 40f) {
                recent.clear()
                IdleAnim.FLOP
            } else if (zone == PetZone.HEAD) IdleAnim.BLISS else IdleAnim.CHIN
        }
        PetZone.EARS -> IdleAnim.EARS_DOWN
        PetZone.NOSE -> if (random.nextFloat() < 0.65f) IdleAnim.SNEEZE else IdleAnim.SNIFF
        PetZone.BELLY -> if (happiness >= 85f && random.nextFloat() < 0.3f) IdleAnim.WIGGLE else IdleAnim.THUMP
        PetZone.TAIL -> if (random.nextFloat() < 0.3f) IdleAnim.STARTLE else IdleAnim.TAIL_FLICK
    }

    /** One more slice of stroking. Returns FLOP once it has been stroked long enough, else BLISS. */
    fun stroke(dtMs: Long): IdleAnim {
        strokeMs += dtMs.coerceIn(0, 200)
        if (strokeMs >= FLOP_STROKE_MS) {
            strokeMs = 0
            return IdleAnim.FLOP
        }
        return IdleAnim.BLISS
    }

    fun strokeEnded() {
        strokeMs = (strokeMs - 1500).coerceAtLeast(0) // a short pause doesn't lose all the relaxing
    }

    companion object {
        const val WINDOW_MS = 12_000L
        const val FLOP_PETS = 5
        const val FLOP_STROKE_MS = 4_000L

        /** The reaction (speech and face) that goes with each touched spot. */
        fun trigger(zone: PetZone, act: IdleAnim): String = if (act == IdleAnim.FLOP) "flop" else zone.trigger
    }
}

/**
 * Hopping around its room: where to go next. Positions are fractions of the free space,
 * -1 (far left) .. +1 (far right). Rabbits move in short hops, so each trip is 1 to 4 hops.
 */
object Wander {
    fun next(current: Float, random: Random): Float {
        repeat(6) {
            val target = random.nextFloat() * 2f - 1f
            if (kotlin.math.abs(target - current) >= 0.35f) return target.coerceIn(-1f, 1f)
        }
        return if (current > 0f) -0.6f else 0.6f
    }

    /** How many hops a trip of [distance] (in -1..1 units) takes. */
    fun hops(distance: Float): Int = (kotlin.math.abs(distance) / 0.45f).toInt().coerceIn(1, 4)
}
